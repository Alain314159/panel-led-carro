package zorvanx.panelled;

import java.util.ArrayList;
import java.util.List;

/**
 * Arnés de escenarios: panel simulado contra la lógica de conexión v1.1
 * (Modo.ACTUAL) y contra la estrategia de reintentos (Modo.PROPUESTA).
 * Sin JUnit: aserciones propias y salida legible. Código de salida != 0
 * si algo falla.
 */
public final class SimuladorTest {

    private static int pasados = 0;
    private static int fallados = 0;
    private static boolean trazaCompleta = false;

    private static final class Escenario {
        final Planificador reloj = new Planificador();
        final List<String> registro = new ArrayList<>();
        final PanelSimulado panel;
        final MaquinaConexion app;

        Escenario(MaquinaConexion.Modo modo, PanelSimulado.Guion... guiones) {
            panel = new PanelSimulado(reloj,
                    PanelSimulado.guiones(guiones), registro);
            app = new MaquinaConexion(reloj, panel, modo, registro);
        }

        Escenario correr() {
            reloj.avanzarHastaIdle(300000);
            return this;
        }
    }

    private static PanelSimulado.Guion feliz() {
        return new PanelSimulado.Guion();
    }

    private static PanelSimulado.Guion error133AlCrear() {
        PanelSimulado.Guion g = new PanelSimulado.Guion();
        g.estadoEnlace = 133;
        return g;
    }

    private static void comprobar(String nombre, Escenario e,
                                  boolean condicion, String detalle) {
        String primeraLinea = e.app.estado.split("\n")[0];
        if (condicion) {
            pasados++;
            System.out.printf("OK    %-52s t=%6d ms  connectGatt=%d  \"%s\"%n",
                    nombre, e.reloj.ahora(), e.panel.connectGattCalls,
                    primeraLinea);
        } else {
            fallados++;
            System.out.printf("FALLO %-52s t=%6d ms  connectGatt=%d  \"%s\"  <- %s%n",
                    nombre, e.reloj.ahora(), e.panel.connectGattCalls,
                    primeraLinea, detalle);
        }
        if (trazaCompleta || !condicion) {
            for (String linea : e.registro) {
                System.out.println("      " + linea);
            }
        }
    }

    public static void main(String[] args) {
        trazaCompleta = args.length > 0 && args[0].equals("--traza");
        System.out.println("== Simulador PanelLED-Carro: lógica v1.1 (ACTUAL) ==");

        // 1. Conexión OK completa
        {
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL, feliz());
            e.app.conectar();
            e.correr();
            comprobar("1. Conexión OK completa", e,
                    e.app.conectado && e.app.tamanoTrozo == 244
                            && e.app.estado.contains("64×16")
                            && e.panel.connectGattCalls == 1,
                    "conectado=" + e.app.conectado + " trozo=" + e.app.tamanoTrozo);
        }

        // 2. 133 al crear el enlace: hoy NO se recupera sola
        {
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL,
                    error133AlCrear(), feliz());
            e.app.conectar();
            e.correr();
            comprobar("2. 133 al crear enlace -> muerta, espera al usuario", e,
                    !e.app.conectado && !e.app.conexionEnCurso
                            && e.panel.connectGattCalls == 1
                            && e.panel.closeCalls == 1
                            && e.app.estado.contains("código 133")
                            && e.app.estado.contains("crear el enlace"),
                    "connectGatt=" + e.panel.connectGattCalls);
        }

        // 3. 133 tras el enlace (durante MTU): tampoco se recupera
        {
            PanelSimulado.Guion g = feliz();
            g.desconectarTrasEnlaceMs = 800; // CONNECTED en 300, MTU pedido en 1000
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL, g, feliz());
            e.app.conectar();
            e.correr();
            comprobar("3. 133 tras enlace (paso MTU) -> muerta", e,
                    !e.app.conectado && e.panel.connectGattCalls == 1
                            && e.app.estado.contains("código 133")
                            && e.app.estado.contains("MTU"),
                    "estado=" + e.app.estado);
        }

        // 4. MTU que no llega: se recupera sola a los 2 s, trozo de 20
        {
            PanelSimulado.Guion g = feliz();
            g.mtuResponde = false;
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL, g);
            e.app.conectar();
            e.correr();
            comprobar("4. MTU no llega -> descubre igual, conecta", e,
                    e.app.conectado && e.app.tamanoTrozo == 20,
                    "conectado=" + e.app.conectado);
        }

        // 5. discoverServices devuelve false siempre: 6 llamadas y timeout
        {
            PanelSimulado.Guion g = feliz();
            g.discoverDevuelveFalsoVeces = 99;
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL, g);
            e.app.conectar();
            e.correr();
            comprobar("5. discoverServices=false x6 -> muerta al timeout 20 s", e,
                    !e.app.conectado && !e.app.conexionEnCurso
                            && e.panel.discoverCalls == 6
                            && e.reloj.ahora() >= 20000,
                    "discoverCalls=" + e.panel.discoverCalls
                            + " t=" + e.reloj.ahora());
        }

        // 6. Descubrimiento con error siempre: dice "Reintentando" y muere
        {
            PanelSimulado.Guion g = feliz();
            g.estadoDiscover = 133;
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL, g);
            e.app.conectar();
            e.correr();
            boolean dijoReintentando = e.app.historialEstados.stream()
                    .anyMatch(s -> s.contains("Reintentando"));
            comprobar("6. Descubrimiento error x6 -> muerta al timeout 20 s", e,
                    !e.app.conectado && e.panel.discoverCalls == 6
                            && dijoReintentando && e.reloj.ahora() >= 20000,
                    "discoverCalls=" + e.panel.discoverCalls);
        }

        // 7. Descriptor que no confirma: conecta igual a los 2,5 s
        {
            PanelSimulado.Guion g = feliz();
            g.descriptorResponde = false;
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL, g);
            e.app.conectar();
            e.correr();
            comprobar("7. Descriptor no confirma -> conecta igual", e,
                    e.app.conectado && e.app.estado.contains("64×16"),
                    "conectado=" + e.app.conectado);
        }

        // 8. ACK que no llega: avisa a los 8 s y SIGUE conectado
        {
            PanelSimulado.Guion g = feliz();
            g.ackResponde = false;
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL, g);
            e.app.conectar();
            e.correr();
            long tConectado = e.reloj.ahora();
            e.app.enviarTexto("TAXI LIBRE");
            e.correr();
            comprobar("8. ACK no llega -> avisa y sigue conectado", e,
                    e.app.conectado
                            && e.app.estado.contains("no confirmó")
                            && e.reloj.ahora() - tConectado >= 8000,
                    "conectado=" + e.app.conectado);
        }

        // 9. Desconexión 133 a mitad de escritura: espera 5 s, no reconecta
        {
            PanelSimulado.Guion g = feliz();
            // Escritura 1 = pedirInfo; la 2 es el primer trozo del texto.
            g.desconectarEnEscrituraNumero = 2;
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL, g, feliz());
            e.app.conectar();
            e.correr();
            long tConectado = e.reloj.ahora();
            e.app.enviarTexto("TAXI LIBRE");
            e.correr();
            comprobar("9. 133 a mitad de escritura -> 5 s y muerta", e,
                    !e.app.conectado && e.panel.connectGattCalls == 1
                            && e.app.estado.contains("no confirmó")
                            && e.reloj.ahora() - tConectado >= 5000,
                    "conectado=" + e.app.conectado
                            + " espera=" + (e.reloj.ahora() - tConectado));
        }

        // 10. Timeout total: el enlace nunca responde
        {
            PanelSimulado.Guion g = feliz();
            g.enlaceResponde = false;
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL, g);
            e.app.conectar();
            e.correr();
            boolean dijoQuedoEn = e.app.historialEstados.stream()
                    .anyMatch(s -> s.contains("se quedó en: crear el enlace"));
            comprobar("10. Timeout total 20 s -> disconnect+close, muerta", e,
                    !e.app.conectado && !e.app.conexionEnCurso
                            && dijoQuedoEn && e.panel.disconnectCalls >= 1
                            && e.panel.closeCalls >= 1
                            && e.reloj.ahora() >= 20000,
                    "t=" + e.reloj.ahora());
        }

        // 11. Extra: callback tardío del intento anterior mata el nuevo
        {
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL,
                    feliz(), feliz());
            e.app.conectar();
            // el usuario toca otra vez enseguida: conectar() hace disconnect+close
            // del GATT viejo y crea uno nuevo; el DISCONNECTED encolado del
            // viejo llega 50 ms después y la v1.1 lo procesa igual.
            e.app.conectar();
            e.correr();
            comprobar("11. Callback tardío intento anterior -> cuelga el nuevo", e,
                    !e.app.conectado && !e.app.conexionEnCurso
                            && e.panel.connectGattCalls == 2
                            && e.app.estado.contains("Enlace creado"),
                    "estado=" + e.app.estado);
        }

        // 12. Extra: callback de escritura con error cuenta como escrito
        {
            PanelSimulado.Guion g = feliz();
            g.estadoEscritura = 133;
            Escenario e = new Escenario(MaquinaConexion.Modo.ACTUAL, g);
            e.app.conectar();
            e.correr();
            e.app.enviarTexto("HOLA");
            e.correr();
            comprobar("12. onCharacteristicWrite con error -> cuenta como OK", e,
                    e.app.conectado
                            && e.app.estado.contains("Texto enviado"),
                    "estado=" + e.app.estado);
        }

        System.out.println();
        System.out.println("== Propuesta: reintentos automáticos (PROPUESTA) ==");

        // 13. 133, 133, OK: se recupera sola sin que el usuario toque nada
        {
            Escenario e = new Escenario(MaquinaConexion.Modo.PROPUESTA,
                    error133AlCrear(), error133AlCrear(), feliz());
            e.app.conectar();
            e.correr();
            boolean avisoReintento = e.app.historialEstados.stream()
                    .anyMatch(s -> s.contains("Reintentando solo"));
            comprobar("13. 133, 133, OK -> se recupera sola (3 intentos)", e,
                    e.app.conectado && e.panel.connectGattCalls == 3
                            && avisoReintento && e.app.estado.contains("64×16"),
                    "connectGatt=" + e.panel.connectGattCalls);
        }

        // 14. 133 tras enlace, luego OK
        {
            PanelSimulado.Guion g = feliz();
            g.desconectarTrasEnlaceMs = 800;
            Escenario e = new Escenario(MaquinaConexion.Modo.PROPUESTA,
                    g, feliz());
            e.app.conectar();
            e.correr();
            comprobar("14. 133 tras enlace, luego OK -> se recupera sola", e,
                    e.app.conectado && e.panel.connectGattCalls == 2,
                    "connectGatt=" + e.panel.connectGattCalls);
        }

        // 15. 133 siempre: agota 5 intentos y para (no bucle infinito)
        {
            Escenario e = new Escenario(MaquinaConexion.Modo.PROPUESTA,
                    error133AlCrear());
            e.app.conectar();
            e.correr();
            comprobar("15. 133 siempre -> 5 intentos y para, avisa", e,
                    !e.app.conectado && !e.app.esperandoReintento
                            && e.panel.connectGattCalls == 5
                            && e.app.estado.contains("tras 5 intentos"),
                    "connectGatt=" + e.panel.connectGattCalls
                            + " t=" + e.reloj.ahora());
        }

        // 16. Timeout en el intento 1 (15 s propuesta), OK en el 2
        {
            PanelSimulado.Guion g = feliz();
            g.enlaceResponde = false;
            Escenario e = new Escenario(MaquinaConexion.Modo.PROPUESTA,
                    g, feliz());
            e.app.conectar();
            e.correr();
            comprobar("16. Timeout intento 1, OK intento 2 -> se recupera", e,
                    e.app.conectado && e.panel.connectGattCalls == 2,
                    "connectGatt=" + e.panel.connectGattCalls
                            + " t=" + e.reloj.ahora());
        }

        // 17. Descubrimiento agotado: reintenta sin esperar al timeout
        {
            PanelSimulado.Guion g = feliz();
            g.discoverDevuelveFalsoVeces = 99;
            Escenario e = new Escenario(MaquinaConexion.Modo.PROPUESTA,
                    g, feliz());
            e.app.conectar();
            e.correr();
            comprobar("17. discover=false x6 -> reintenta ya, OK al 2º", e,
                    e.app.conectado && e.panel.connectGattCalls == 2
                            && e.reloj.ahora() < 15000,
                    "t=" + e.reloj.ahora());
        }

        // 18. Dispositivo equivocado (sin FA01): NO reintenta
        {
            PanelSimulado.Guion g = feliz();
            g.servicioPresente = false;
            Escenario e = new Escenario(MaquinaConexion.Modo.PROPUESTA,
                    g, feliz());
            e.app.conectar();
            e.correr();
            comprobar("18. Sin servicio FA01 -> no reintenta (no es el panel)", e,
                    !e.app.conectado && e.panel.connectGattCalls == 1
                            && e.app.estado.contains("no es un panel"),
                    "connectGatt=" + e.panel.connectGattCalls);
        }

        // 19. Callback tardío ignorado por la guarda de generación
        {
            Escenario e = new Escenario(MaquinaConexion.Modo.PROPUESTA,
                    feliz(), feliz());
            e.app.conectar();
            e.app.conectar(); // doble toque, como en el escenario 11
            e.correr();
            comprobar("19. Callback tardío ignorado -> conecta igual", e,
                    e.app.conectado && e.panel.connectGattCalls == 2,
                    "conectado=" + e.app.conectado);
        }

        // 20. Limpieza entre intentos: close de cada GATT fallido
        {
            Escenario e = new Escenario(MaquinaConexion.Modo.PROPUESTA,
                    error133AlCrear(), error133AlCrear(), feliz());
            e.app.conectar();
            e.correr();
            comprobar("20. Limpieza: close() de los 2 GATT fallidos", e,
                    e.app.conectado && e.panel.closeCalls == 2
                            && e.app.intentoActual == 3,
                    "closeCalls=" + e.panel.closeCalls);
        }

        System.out.println();
        System.out.printf("Resultado: %d/%d escenarios en verde%n",
                pasados, pasados + fallados);
        if (fallados > 0) {
            System.exit(1);
        }
    }
}
