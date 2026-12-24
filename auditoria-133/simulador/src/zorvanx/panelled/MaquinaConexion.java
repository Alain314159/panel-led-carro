package zorvanx.panelled;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Extracción comprobable de la máquina de estados de conexión de
 * MainActivity.java v1.1, en Java puro. NO es código de la app: es una
 * copia fiel de su lógica para simularla, con la correspondencia:
 *
 *   conectar()                 MainActivity:523-576
 *   cancelarTemporizadores()   MainActivity:508-521
 *   pedirMtuYDescubrir()       MainActivity:579-599
 *   descubrirServicios()       MainActivity:601-619
 *   completarConexion()        MainActivity:621-630
 *   onConnectionStateChange    MainActivity:634-663
 *   onMtuChanged               MainActivity:666-677
 *   onServicesDiscovered       MainActivity:680-747
 *   onDescriptorWrite          MainActivity:750-753
 *   onCharacteristicWrite      MainActivity:756-762 (ignora el estado)
 *   recibirNotificacion()      MainActivity:782-798 (usa Protocolo real)
 *   pedirInfoDelPanel()        MainActivity:809-839 (espera info 3 s)
 *   escribirPaquete()          MainActivity:844-891 (6 inicios, 350 ms,
 *                              espera de escritura 5 s por trozo)
 *   enviarYEsperarAck()        MainActivity:894-905 (ACK 4 s comando,
 *                              8 s texto en enviarTextoConfirmado)
 *
 * Diferencias inevitables: Handler -> Planificador virtual; hilos con
 * CountDownLatch -> máquina de estados de envío sobre el mismo reloj
 * (los plazos y el orden de eventos son los mismos); UI -> campo estado;
 * BluetoothGatt -> id entero del PanelSimulado. Los postDelayed anónimos
 * de la app (700 ms tras CONNECTED, reintento de descubrir a 900 ms) se
 * modelan como no cancelables, igual que en la app, donde solo los tres
 * temporizadores con nombre se pueden cancelar.
 *
 * Modo.ACTUAL reproduce la v1.1 tal cual, incluidos sus huecos.
 * Modo.PROPUESTA añade SOLO la estrategia de reintentos automáticos ante
 * 133/timeout/descubrimiento agotado + guarda de generación contra
 * callbacks de intentos anteriores. Es el parche propuesto en el informe.
 */
final class MaquinaConexion implements PanelSimulado.Oyente {

    enum Modo { ACTUAL, PROPUESTA }

    // --- Parámetros de la propuesta (ver informe) ---
    static final int MAX_INTENTOS = 5;                 // 1 inicial + 4 reintentos
    static final long[] ESPERAS_MS = {1000, 2000, 4000, 8000};
    static final long TIMEOUT_INTENTO_PROPUESTA_MS = 15000;

    private final Planificador reloj;
    private final PanelSimulado panel;
    private final Modo modo;
    private final List<String> registro;

    // Estado copiado de MainActivity:78-94
    private Integer gatt;                  // id del BluetoothGatt
    private boolean caracteristicaEscritura = false;
    int tamanoTrozo = 20;
    boolean conectado = false;
    boolean conexionEnCurso = false;
    int intentosDescubrir = 0;
    String pasoConexion = "";
    private boolean descubrimientoHecho = false;
    private Planificador.Handle temporizadorConexion;
    private Planificador.Handle temporizadorDescubrir;
    private Planificador.Handle temporizadorNotificaciones;
    int altoDetectado = 16;

    // Solo propuesta
    int intentoActual = 1;
    private Planificador.Handle temporizadorReintento;
    boolean esperandoReintento = false;

    String estado = "";
    final List<String> historialEstados = new ArrayList<>();

    MaquinaConexion(Planificador reloj, PanelSimulado panel, Modo modo,
                    List<String> registro) {
        this.reloj = reloj;
        this.panel = panel;
        this.modo = modo;
        this.registro = registro;
        panel.setOyente(this);
    }

    private void log(String texto) {
        registro.add(String.format("[t=%6d ms] app:   %s", reloj.ahora(), texto));
    }

    private void ponerEstado(String mensaje) {
        estado = mensaje;
        historialEstados.add(mensaje);
        log("estado: \"" + mensaje.replace("\n", " / ") + "\"");
    }

    boolean descubrimientoHecho() {
        return descubrimientoHecho;
    }

    // ---------- Conexión (MainActivity:508-630) ----------

    private void cancelarTemporizadores() {
        reloj.removeCallbacks(temporizadorConexion);
        temporizadorConexion = null;
        reloj.removeCallbacks(temporizadorDescubrir);
        temporizadorDescubrir = null;
        reloj.removeCallbacks(temporizadorNotificaciones);
        temporizadorNotificaciones = null;
    }

    /** Toque manual del usuario en la lista (MainActivity:523). */
    void conectar() {
        if (modo == Modo.PROPUESTA) {
            reloj.removeCallbacks(temporizadorReintento);
            temporizadorReintento = null;
            esperandoReintento = false;
            intentoActual = 1;
        }
        conectarInterno();
    }

    private void conectarInterno() {
        ponerEstado("Conectando con LED_BLE_…");
        cancelarTemporizadores();
        if (gatt != null) {
            panel.disconnect(gatt);
            panel.close(gatt);
            gatt = null;
        }
        conectado = false;
        conexionEnCurso = true;
        descubrimientoHecho = false;
        intentosDescubrir = 0;
        pasoConexion = "crear el enlace Bluetooth";
        caracteristicaEscritura = false;
        tamanoTrozo = 20;
        long timeout = (modo == Modo.PROPUESTA)
                ? TIMEOUT_INTENTO_PROPUESTA_MS : 20000;
        temporizadorConexion = reloj.postDelayed(() -> {
            if (!conectado && conexionEnCurso) {
                if (modo == Modo.PROPUESTA
                        && programarReintento("timeout en: " + pasoConexion)) {
                    return;
                }
                conexionEnCurso = false;
                ponerEstado("La conexión se quedó en: " + pasoConexion + ".\n"
                        + "Apaga el panel, enciéndelo otra vez y reintenta. "
                        + "Si repite, apaga y enciende el Bluetooth del teléfono.");
                if (gatt != null) {
                    panel.disconnect(gatt);
                    panel.close(gatt);
                    gatt = null;
                }
            }
        }, timeout);
        gatt = panel.connectGatt();
    }

    private void pedirMtuYDescubrir(int g) {
        pasoConexion = "negociar el tamaño de paquete (MTU)";
        boolean pedido = panel.requestMtu(g, 247);
        if (!pedido) {
            descubrirServicios(g);
            return;
        }
        temporizadorDescubrir = reloj.postDelayed(() -> {
            if (!descubrimientoHecho && conexionEnCurso) {
                descubrirServicios(g);
            }
        }, 2000);
    }

    private void descubrirServicios(int g) {
        if (descubrimientoHecho || !conexionEnCurso) {
            return;
        }
        pasoConexion = "buscar los servicios del panel";
        intentosDescubrir++;
        boolean iniciado = panel.discoverServices(g);
        ponerEstado("Enlace creado. Buscando los servicios del panel"
                + (intentosDescubrir > 1 ? " (intento " + intentosDescubrir + ")" : "")
                + "…");
        if (!iniciado && intentosDescubrir < 6) {
            reloj.postDelayed(() -> descubrirServicios(g), 900); // anónimo
        } else if (!iniciado && modo == Modo.PROPUESTA) {
            programarReintento("discoverServices devolvió false 6 veces");
        }
        // ACTUAL: si el 6º devuelve false, nadie reintenta; solo queda el
        // temporizador total de 20 s.
    }

    private void completarConexion(int g) {
        if (conectado || !conexionEnCurso) {
            return;
        }
        conectado = true;
        conexionEnCurso = false;
        cancelarTemporizadores();
        ponerEstado("Panel conectado. Detectando su tamaño…");
        pedirInfoDelPanel();
    }

    // ---------- Callbacks GATT (MainActivity:632-798) ----------

    /** Guarda de generación: solo en la propuesta. */
    private boolean esCallbackViejo(int g) {
        return modo == Modo.PROPUESTA && (gatt == null || g != gatt);
    }

    @Override
    public void onConnectionStateChange(int g, int estadoConexion, int nuevoEstado) {
        if (esCallbackViejo(g)) {
            log("callback de gatt#" + g + " IGNORADO (intento anterior)");
            return;
        }
        if (nuevoEstado == 2) { // STATE_CONNECTED
            ponerEstado("Enlace creado. Preparando el panel…");
            reloj.postDelayed(() -> {
                if (conexionEnCurso && !descubrimientoHecho) {
                    pedirMtuYDescubrir(g);
                }
            }, 700); // anónimo, no cancelable, como en la app
        } else if (nuevoEstado == 0) { // STATE_DISCONNECTED
            boolean estabaEnCurso = conexionEnCurso;
            String paso = pasoConexion;
            conectado = false;
            conexionEnCurso = false;
            caracteristicaEscritura = false;
            cancelarTemporizadores();
            if (gatt != null && g == gatt) {
                panel.close(g);
                gatt = null;
            }
            if (modo == Modo.PROPUESTA && estabaEnCurso
                    && programarReintento("código " + estadoConexion
                            + " en el paso: " + paso)) {
                return;
            }
            if (estadoConexion != 0) {
                ponerEstado("El panel cortó la conexión (código " + estadoConexion
                        + (estabaEnCurso ? ", en el paso: " + paso : "") + ").\n"
                        + "Apaga el panel, enciéndelo y reintenta. Si repite, "
                        + "apaga y enciende el Bluetooth del teléfono.");
            } else {
                ponerEstado("Panel desconectado. Enciéndelo y toca «Buscar panel»"
                        + " para reconectar.");
            }
        }
    }

    @Override
    public void onMtuChanged(int g, int mtu, int estadoMtu) {
        if (esCallbackViejo(g)) {
            log("onMtuChanged de gatt#" + g + " IGNORADO");
            return;
        }
        if (estadoMtu == 0 && mtu > 23) {
            tamanoTrozo = Math.min(mtu - 3, 244);
        }
        if (!descubrimientoHecho && conexionEnCurso) {
            reloj.removeCallbacks(temporizadorDescubrir);
            temporizadorDescubrir = null;
            descubrirServicios(g);
        }
    }

    @Override
    public void onServicesDiscovered(int g, int estadoServicios) {
        if (esCallbackViejo(g)) {
            log("onServicesDiscovered de gatt#" + g + " IGNORADO");
            return;
        }
        if (estadoServicios != 0) {
            ponerEstado("No se pudieron leer los servicios del panel (código "
                    + estadoServicios + "). Reintentando…");
            if (intentosDescubrir < 6) {
                reloj.postDelayed(() -> descubrirServicios(g), 900);
            } else if (modo == Modo.PROPUESTA) {
                programarReintento("descubrimiento con error " + estadoServicios
                        + " tras 6 intentos");
            }
            // ACTUAL con intentosDescubrir==6: dice "Reintentando…" pero no
            // programa nada; solo el timeout total de 20 s lo rescata.
            return;
        }
        descubrimientoHecho = true;
        if (!panel.servicioPresente()) {
            conexionEnCurso = false;
            cancelarTemporizadores();
            ponerEstado("Ese dispositivo no es un panel LED de este tipo "
                    + "(no tiene el servicio FA01). Busca el que se llame LED_BLE_…");
            panel.disconnect(g);
            if (modo == Modo.PROPUESTA) {
                // Cerrar y soltar la referencia: si no, el callback de
                // desconexión sobrescribe este mensaje (pasa en la v1.1).
                panel.close(g);
                if (gatt != null && g == gatt) {
                    gatt = null;
                }
            }
            return;
        }
        caracteristicaEscritura = panel.caracteristicasPresentes();
        if (!caracteristicaEscritura) {
            conexionEnCurso = false;
            cancelarTemporizadores();
            ponerEstado("El panel no respondió como se esperaba. Apágalo,"
                    + " enciéndelo y reintenta.");
            panel.disconnect(g);
            if (modo == Modo.PROPUESTA) {
                panel.close(g);
                if (gatt != null && g == gatt) {
                    gatt = null;
                }
            }
            return;
        }
        pasoConexion = "activar las respuestas del panel";
        ponerEstado("Servicios encontrados. Activando las respuestas del panel…");
        if (!panel.descriptorPresente()) {
            completarConexion(g);
            return;
        }
        boolean iniciado = panel.writeDescriptor(g);
        if (!iniciado) {
            completarConexion(g);
            return;
        }
        temporizadorNotificaciones = reloj.postDelayed(
                () -> completarConexion(g), 2500);
    }

    @Override
    public void onDescriptorWrite(int g, int estadoDescriptor) {
        if (esCallbackViejo(g)) {
            log("onDescriptorWrite de gatt#" + g + " IGNORADO");
            return;
        }
        completarConexion(g);
    }

    // ---------- Propuesta: reintentos automáticos ----------

    /**
     * Limpieza completa entre intentos y reconexión sin tocar nada.
     * Devuelve true si el fallo quedó atendido: o se programó otro intento
     * o se agotaron y ya se puso el mensaje final (el llamador no debe
     * sobrescribirlo). El simulador cazó ese sobrescrito en la 1ª versión.
     */
    private boolean programarReintento(String motivo) {
        if (intentoActual >= MAX_INTENTOS) {
            ponerEstado("No se pudo conectar tras " + MAX_INTENTOS
                    + " intentos (" + motivo + ").\n"
                    + "Apaga el panel, enciéndelo y reintenta. Si repite, "
                    + "apaga y enciende el Bluetooth del teléfono.");
            return true;
        }
        long espera = ESPERAS_MS[intentoActual - 1];
        int siguiente = intentoActual + 1;
        // Limpieza: temporizadores, disconnect+close del GATT viejo y
        // referencias a null ANTES de esperar (la guarda de generación
        // descarta cualquier callback tardío de ese GATT).
        cancelarTemporizadores();
        if (gatt != null) {
            panel.disconnect(gatt);
            panel.close(gatt);
            gatt = null;
        }
        conectado = false;
        conexionEnCurso = false;
        descubrimientoHecho = false;
        intentosDescubrir = 0;
        caracteristicaEscritura = false;
        tamanoTrozo = 20;
        esperandoReintento = true;
        ponerEstado("La conexión falló (" + motivo + "). Reintentando solo: "
                + "intento " + siguiente + " de " + MAX_INTENTOS
                + " en " + (espera / 1000) + " s… no toques nada.");
        temporizadorReintento = reloj.postDelayed(() -> {
            esperandoReintento = false;
            intentoActual = siguiente;
            conectarInterno();
        }, espera);
        return true;
    }

    // ---------- Envío (MainActivity:782-905) ----------
    // En la app esto corre en un hilo con CountDownLatch; aquí es una
    // máquina de estados sobre el reloj virtual con los mismos plazos.
    // Ojo fiel al original: una desconexión NO libera la espera de
    // escritura, así que el hilo aguanta los 5 s completos por trozo.

    private static final class Envio {
        List<byte[]> trozos;
        int indice = 0;
        int intentosInicio = 0;
        boolean esperandoEscritura = false;
        boolean terminado = false;
        Planificador.Handle timeout;
        Consumer<Boolean> alEscribir;
    }

    private Envio envioActivo;
    private boolean ackRecibido;
    private byte[] ultimaRespuestaInfo;
    private Consumer<Boolean> esperaAck;
    private Consumer<Boolean> esperaInfo;
    private Planificador.Handle timeoutAck;
    private Planificador.Handle timeoutInfo;

    @Override
    public void onCharacteristicWrite(int g, int estadoEscritura) {
        // MainActivity:756-762 ignora estadoEscritura: cualquier callback
        // cuenta como "escrito", también con error.
        Envio e = envioActivo;
        if (e == null || e.terminado || !e.esperandoEscritura) {
            return;
        }
        e.esperandoEscritura = false;
        reloj.removeCallbacks(e.timeout);
        e.indice++;
        escribirSiguienteTrozo(e);
    }

    @Override
    public void onCharacteristicChanged(int g, byte[] valor) {
        recibirNotificacion(valor);
    }

    private void recibirNotificacion(byte[] valor) {
        if (valor == null) {
            return;
        }
        if (Protocolo.esAck(valor)) {
            ackRecibido = true;
            if (esperaAck != null) {
                Consumer<Boolean> c = esperaAck;
                esperaAck = null;
                reloj.removeCallbacks(timeoutAck);
                c.accept(true);
            }
        } else {
            ultimaRespuestaInfo = valor;
            if (esperaInfo != null) {
                Consumer<Boolean> c = esperaInfo;
                esperaInfo = null;
                reloj.removeCallbacks(timeoutInfo);
                c.accept(true);
            }
        }
    }

    private void escribirPaquete(byte[] paquete, Consumer<Boolean> alTerminar) {
        if (gatt == null || !caracteristicaEscritura) {
            alTerminar.accept(false);
            return;
        }
        Envio e = new Envio();
        e.trozos = Protocolo.trocear(paquete, Math.max(20, tamanoTrozo));
        e.alEscribir = alTerminar;
        envioActivo = e;
        escribirSiguienteTrozo(e);
    }

    private void escribirSiguienteTrozo(Envio e) {
        if (e.terminado) {
            return;
        }
        if (e.indice >= e.trozos.size()) {
            e.terminado = true;
            envioActivo = null;
            e.alEscribir.accept(true);
            return;
        }
        e.intentosInicio = 0;
        intentarIniciarTrozo(e);
    }

    private void intentarIniciarTrozo(Envio e) {
        if (e.terminado) {
            return;
        }
        e.intentosInicio++;
        boolean iniciado = (gatt != null)
                && panel.writeCharacteristic(gatt, e.trozos.get(e.indice));
        if (!iniciado) {
            if (e.intentosInicio < 6) {
                reloj.postDelayed(() -> intentarIniciarTrozo(e), 350);
            } else {
                e.terminado = true;
                envioActivo = null;
                e.alEscribir.accept(false);
            }
            return;
        }
        e.esperandoEscritura = true;
        e.timeout = reloj.postDelayed(() -> {
            if (!e.terminado && e.esperandoEscritura) {
                e.esperandoEscritura = false;
                e.terminado = true;
                envioActivo = null;
                log("espera de escritura vencida (5 s): envío dado por perdido");
                e.alEscribir.accept(false);
            }
        }, 5000);
    }

    private void enviarYEsperarAck(byte[] paquete, int segundosEspera,
                                   Consumer<Boolean> alTerminar) {
        ackRecibido = false;
        escribirPaquete(paquete, escrito -> {
            if (!escrito) {
                alTerminar.accept(false);
                return;
            }
            if (ackRecibido) {
                alTerminar.accept(true);
                return;
            }
            esperaAck = alTerminar;
            timeoutAck = reloj.postDelayed(() -> {
                if (esperaAck != null) {
                    esperaAck = null;
                    alTerminar.accept(false);
                }
            }, segundosEspera * 1000L);
        });
    }

    private void pedirInfoDelPanel() {
        byte[] comando = Protocolo.pedirInfo(12, 0, 0);
        ultimaRespuestaInfo = null;
        escribirPaquete(comando, escrito -> {
            Consumer<Boolean> fin = respondio -> {
                int[] info = respondio
                        ? Protocolo.interpretarInfo(ultimaRespuestaInfo) : null;
                if (info != null) {
                    altoDetectado = (info[1] >= 32) ? 32 : 16;
                    ponerEstado("Panel conectado: " + info[0] + "×" + info[1]
                            + " (tipo " + info[2] + ").\nEscribe tu texto y toca"
                            + " «Enviar texto al panel».");
                } else {
                    altoDetectado = 16;
                    ponerEstado("Panel conectado, pero no dijo su tamaño. "
                            + "Se usará alto 16 (lo normal en estos paneles); si el"
                            + " texto sale mal, cambia el tamaño en la lista de abajo.");
                }
            };
            if (!escrito) {
                fin.accept(false);
                return;
            }
            if (ultimaRespuestaInfo != null) {
                fin.accept(true);
                return;
            }
            esperaInfo = fin;
            timeoutInfo = reloj.postDelayed(() -> {
                if (esperaInfo != null) {
                    esperaInfo = null;
                    fin.accept(false);
                }
            }, 3000);
        });
    }

    /** enviarTextoConfirmado (MainActivity:967+), ACK de 8 s. */
    void enviarTexto(String texto) {
        Protocolo.TextoCodificado codificado = Protocolo.codificarTexto(
                texto, Protocolo.EFECTO_IZQUIERDA, 80, 0xFF0000, altoDetectado, 0);
        ponerEstado("Enviando «" + texto + "»…");
        enviarYEsperarAck(codificado.paquete, 8, confirmado -> {
            if (confirmado) {
                ponerEstado("Texto enviado. Debe estar viéndose en el panel.");
            } else {
                ponerEstado("El panel no confirmó la recepción. Mira si el texto"
                        + " salió; si no, acércalo, revisa la alimentación 5V/2A"
                        + " y reintenta.");
            }
        });
    }
}
