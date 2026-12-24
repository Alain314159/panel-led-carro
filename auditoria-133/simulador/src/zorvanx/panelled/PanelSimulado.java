package zorvanx.panelled;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Panel LED + pila GATT de Android simulados.
 *
 * Cada llamada a connectGatt() consume el siguiente Guion de la lista
 * (el último se repite). Así se puede guionizar "133, 133, OK" para probar
 * reintentos. Los callbacks se entregan por el Planificador virtual, igual
 * que Android los entrega por el Handler principal que la app pasa a
 * connectGatt(..., principal) en MainActivity.java:569-570.
 *
 * Supuesto explícito: disconnect() entrega onConnectionStateChange(0,
 * DISCONNECTED) unos 50 ms después, aunque close() se llame enseguida
 * (el callback ya puede estar encolado en el Handler). En un teléfono real
 * ese callback tardío puede llegar o no; el simulador lo entrega siempre
 * para comprobar si la app lo tolera.
 */
final class PanelSimulado {

    interface Oyente {
        void onConnectionStateChange(int idGatt, int estado, int nuevoEstado);
        void onMtuChanged(int idGatt, int mtu, int estado);
        void onServicesDiscovered(int idGatt, int estado);
        void onDescriptorWrite(int idGatt, int estado);
        void onCharacteristicWrite(int idGatt, int estado);
        void onCharacteristicChanged(int idGatt, byte[] valor);
    }

    /** Guion de un intento de conexión. Por defecto: todo sale bien. */
    static final class Guion {
        // Enlace
        boolean enlaceResponde = true;
        long demoraEnlaceMs = 300;
        int estadoEnlace = 0;              // 133 = GATT_ERROR al crear el enlace
        long desconectarTrasEnlaceMs = -1; // >=0: corte con 133 tras CONNECTED
        // MTU
        boolean requestMtuDevuelve = true;
        boolean mtuResponde = true;
        long demoraMtuMs = 200;
        int mtu = 247;
        int estadoMtu = 0;
        // Descubrimiento
        int discoverDevuelveFalsoVeces = 0;
        boolean discoverResponde = true;
        long demoraDiscoverMs = 300;
        int estadoDiscover = 0;            // !=0: error en el callback
        boolean servicioPresente = true;   // FA01
        boolean caracteristicasPresentes = true; // FA02 + FA03
        boolean descriptorPresente = true; // CCCD 2902
        // Descriptor de notificaciones
        boolean writeDescriptorInicia = true;
        boolean descriptorResponde = true;
        long demoraDescriptorMs = 200;
        int estadoDescriptor = 0;
        // Escrituras
        int escrituraNoIniciaVeces = 0;
        boolean escrituraResponde = true;
        long demoraEscrituraMs = 50;
        int estadoEscritura = 0;
        int desconectarEnEscrituraNumero = -1; // 1-based, dentro del intento
        // Respuestas del panel
        boolean ackResponde = true;
        long demoraAckMs = 100;
        boolean infoResponde = true;
        int tipoInfo = 131; // 64x16 según Protocolo.TAMANOS
    }

    private final Planificador reloj;
    private final List<Guion> guiones;
    private final List<String> registro;
    private Oyente oyente;

    private int siguienteId = 1;
    private final Set<Integer> cerrados = new HashSet<>();
    private Guion guionActual;
    private int escriturasEnIntento = 0;

    // Contadores para las aserciones
    int connectGattCalls = 0;
    int disconnectCalls = 0;
    int closeCalls = 0;
    int requestMtuCalls = 0;
    int discoverCalls = 0;
    int writeDescriptorCalls = 0;
    int writeCharacteristicCalls = 0;
    int bytesEscritos = 0;

    PanelSimulado(Planificador reloj, List<Guion> guiones, List<String> registro) {
        this.reloj = reloj;
        this.guiones = guiones;
        this.registro = registro;
    }

    void setOyente(Oyente oyente) {
        this.oyente = oyente;
    }

    private void log(String texto) {
        registro.add(String.format("[t=%6d ms] panel: %s", reloj.ahora(), texto));
    }

    /** BluetoothDevice.connectGatt(...). Devuelve el id del objeto GATT. */
    int connectGatt() {
        int id = siguienteId++;
        connectGattCalls++;
        int indice = Math.min(connectGattCalls - 1, guiones.size() - 1);
        guionActual = guiones.get(indice);
        escriturasEnIntento = 0;
        log("connectGatt() -> gatt#" + id + " (intento " + connectGattCalls + ")");
        Guion g = guionActual;
        if (!g.enlaceResponde) {
            log("  (sin respuesta de enlace: silencio)");
            return id;
        }
        reloj.postDelayed(() -> {
            if (g.estadoEnlace != 0) {
                log("callback onConnectionStateChange(" + g.estadoEnlace
                        + ", DISCONNECTED) gatt#" + id);
                oyente.onConnectionStateChange(id, g.estadoEnlace, 0);
            } else {
                log("callback onConnectionStateChange(0, CONNECTED) gatt#" + id);
                oyente.onConnectionStateChange(id, 0, 2);
                if (g.desconectarTrasEnlaceMs >= 0) {
                    reloj.postDelayed(() -> {
                        log("callback onConnectionStateChange(133, DISCONNECTED)"
                                + " tras el enlace, gatt#" + id);
                        oyente.onConnectionStateChange(id, 133, 0);
                    }, g.desconectarTrasEnlaceMs);
                }
            }
        }, g.demoraEnlaceMs);
        return id;
    }

    boolean requestMtu(int id, int mtu) {
        requestMtuCalls++;
        log("requestMtu(" + mtu + ") gatt#" + id
                + " -> " + guionActual.requestMtuDevuelve);
        if (!guionActual.requestMtuDevuelve || cerrados.contains(id)) {
            return false;
        }
        if (guionActual.mtuResponde) {
            Guion g = guionActual;
            reloj.postDelayed(() -> {
                log("callback onMtuChanged(" + g.mtu + ", " + g.estadoMtu + ")");
                oyente.onMtuChanged(id, g.mtu, g.estadoMtu);
            }, g.demoraMtuMs);
        } else {
            log("  (onMtuChanged nunca llega)");
        }
        return true;
    }

    boolean discoverServices(int id) {
        discoverCalls++;
        boolean devuelve = guionActual.discoverDevuelveFalsoVeces <= 0
                && !cerrados.contains(id);
        if (guionActual.discoverDevuelveFalsoVeces > 0) {
            guionActual.discoverDevuelveFalsoVeces--;
        }
        log("discoverServices() gatt#" + id + " -> " + devuelve
                + " (llamada " + discoverCalls + ")");
        if (!devuelve) {
            return false;
        }
        if (guionActual.discoverResponde) {
            Guion g = guionActual;
            reloj.postDelayed(() -> {
                log("callback onServicesDiscovered(" + g.estadoDiscover + ")");
                oyente.onServicesDiscovered(id, g.estadoDiscover);
            }, g.demoraDiscoverMs);
        } else {
            log("  (onServicesDiscovered nunca llega)");
        }
        return true;
    }

    boolean servicioPresente() {
        return guionActual.servicioPresente;
    }

    boolean caracteristicasPresentes() {
        return guionActual.caracteristicasPresentes;
    }

    boolean descriptorPresente() {
        return guionActual.descriptorPresente;
    }

    boolean writeDescriptor(int id) {
        writeDescriptorCalls++;
        log("writeDescriptor(CCCD=ENABLE_NOTIFICATION) gatt#" + id
                + " -> inicia=" + guionActual.writeDescriptorInicia);
        if (!guionActual.writeDescriptorInicia || cerrados.contains(id)) {
            return false;
        }
        if (guionActual.descriptorResponde) {
            Guion g = guionActual;
            reloj.postDelayed(() -> {
                log("callback onDescriptorWrite(" + g.estadoDescriptor + ")");
                oyente.onDescriptorWrite(id, g.estadoDescriptor);
            }, g.demoraDescriptorMs);
        } else {
            log("  (onDescriptorWrite nunca llega)");
        }
        return true;
    }

    boolean writeCharacteristic(int id, byte[] trozo) {
        writeCharacteristicCalls++;
        escriturasEnIntento++;
        int numero = escriturasEnIntento;
        boolean inicia = guionActual.escrituraNoIniciaVeces <= 0
                && !cerrados.contains(id);
        if (guionActual.escrituraNoIniciaVeces > 0) {
            guionActual.escrituraNoIniciaVeces--;
        }
        log("writeCharacteristic(" + trozo.length + " bytes, nº " + numero
                + " del intento) gatt#" + id + " -> inicia=" + inicia);
        if (!inicia) {
            escriturasEnIntento--; // no llegó a escribirse
            return false;
        }
        bytesEscritos += trozo.length;
        Guion g = guionActual;
        byte[] copia = trozo.clone();
        if (g.desconectarEnEscrituraNumero == numero) {
            reloj.postDelayed(() -> {
                log("callback onConnectionStateChange(133, DISCONNECTED)"
                        + " a mitad de escritura, gatt#" + id
                        + " (sin onCharacteristicWrite)");
                oyente.onConnectionStateChange(id, 133, 0);
            }, g.demoraEscrituraMs);
            return true;
        }
        if (!g.escrituraResponde) {
            log("  (onCharacteristicWrite nunca llega)");
            return true;
        }
        reloj.postDelayed(() -> {
            log("callback onCharacteristicWrite(" + g.estadoEscritura + ")");
            oyente.onCharacteristicWrite(id, g.estadoEscritura);
            // Respuesta del panel: info si es pedirInfo, ACK en otro caso.
            boolean esPedirInfo = copia.length == 8
                    && copia[0] == 8 && copia[2] == 1 && copia[3] == (byte) 0x80;
            if (esPedirInfo) {
                if (g.infoResponde) {
                    reloj.postDelayed(() -> {
                        byte[] info = new byte[]{0, 0, 0, 0, (byte) g.tipoInfo};
                        log("notificación INFO tipo " + g.tipoInfo);
                        oyente.onCharacteristicChanged(id, info);
                    }, g.demoraAckMs);
                } else {
                    log("  (el panel no responde a pedirInfo)");
                }
            } else if (g.ackResponde) {
                reloj.postDelayed(() -> {
                    byte[] ack = new byte[]{0x05, 0, 0, 0, 0};
                    log("notificación ACK");
                    oyente.onCharacteristicChanged(id, ack);
                }, g.demoraAckMs);
            } else {
                log("  (ACK nunca llega)");
            }
        }, g.demoraEscrituraMs);
        return true;
    }

    void disconnect(int id) {
        disconnectCalls++;
        log("disconnect() gatt#" + id);
        // Callback encolado: puede llegar tras close() y tras un reintento.
        reloj.postDelayed(() -> {
            log("callback onConnectionStateChange(0, DISCONNECTED)"
                    + " por disconnect(), gatt#" + id);
            oyente.onConnectionStateChange(id, 0, 0);
        }, 50);
    }

    void close(int id) {
        closeCalls++;
        cerrados.add(id);
        log("close() gatt#" + id);
    }

    static List<Guion> guiones(Guion... gs) {
        List<Guion> lista = new ArrayList<>();
        for (Guion g : gs) {
            lista.add(g);
        }
        return lista;
    }
}
