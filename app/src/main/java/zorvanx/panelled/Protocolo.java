package zorvanx.panelled;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * Codificación de paquetes del panel LED tipo iPixel Color.
 *
 * Implementado a partir del proyecto de código abierto pypixelcolor
 * (https://github.com/lucagoc/pypixelcolor, licencia MIT), en concreto:
 *  - commands/send_text/__init__.py  (propiedades y marco de texto)
 *  - commands/send_text/encoding.py  (bloque por carácter)
 *  - commands/set_brightness.py, set_power.py, show_slot.py
 *  - lib/internal_commands.py        (pedir info del dispositivo)
 *  - lib/device_info.py              (tipo de dispositivo -> tamaño)
 *  - lib/transport/ack_manager.py    (ACK: 0x05 .... código en el byte 4)
 *
 * Esta clase no depende de Android para poder probarla en la JVM.
 */
final class Protocolo {

    // Efectos (TextAnimation en pypixelcolor)
    static final int EFECTO_FIJO = 0;
    static final int EFECTO_IZQUIERDA = 1;
    static final int EFECTO_DERECHA = 2;
    static final int EFECTO_PARPADEO = 5;
    static final int EFECTO_RESPIRACION = 6;
    static final int EFECTO_NIEVE = 7;
    static final int EFECTO_LASER = 8;

    private Protocolo() {}

    /** Resultado de codificar un texto: paquete listo y caracteres sustituidos. */
    static final class TextoCodificado {
        final byte[] paquete;
        final List<byte[]> ventanas;
        final int sustituidos;
        TextoCodificado(List<byte[]> ventanas, int sustituidos) {
            this.ventanas = ventanas;
            this.paquete = ventanas.get(0);
            this.sustituidos = sustituidos;
        }
    }

    static TextoCodificado codificarTexto(String texto, int efecto, int velocidad,
                                          int rgb, int alto, int ranura) {
        return codificarTexto(texto, efecto, velocidad, rgb, alto, ranura,
                0, null, -1, false);
    }

    /**
     * Versión extendida (1.2): arcoíris del firmware (0 = apagado, 1..9),
     * color por carácter (null = todos rgb; si no, un 0xRRGGBB por posición
     * del texto original), color de fondo (-1 = sin fondo) y espejo
     * horizontal para parabrisas. Mismo marco y mismo tamaño de paquete.
     */
    static TextoCodificado codificarTexto(String texto, int efecto, int velocidad,
                                          int rgb, int alto, int ranura, int arcoiris,
                                          int[] colores, int fondoRgb, boolean espejo) {
        if (texto == null || texto.isEmpty()) {
            throw new IllegalArgumentException("Texto vacío");
        }
        if (texto.length() > 100) {
            throw new IllegalArgumentException("Texto demasiado largo (máx. 100)");
        }
        if (colores != null && colores.length < texto.length()) {
            throw new IllegalArgumentException("Faltan colores por carácter");
        }
        velocidad = Math.max(0, Math.min(100, velocidad));
        arcoiris = Math.max(0, Math.min(9, arcoiris));
        Map<Character, Fuente.Glifo> fuente = (alto >= 32) ? Fuente.ALTO_32 : Fuente.ALTO_16;
        int altoReal = (alto >= 32) ? 32 : 16;

        // Orden de bloques: a la derecha se invierte (pypixelcolor) y el
        // espejo lo invierte otra vez; el color sigue a su letra.
        int n = texto.length();
        int[] orden = new int[n];
        for (int i = 0; i < n; i++) {
            orden[i] = i;
        }
        if (efecto == EFECTO_DERECHA) {
            invertir(orden);
        }
        if (espejo) {
            invertir(orden);
        }

        ByteArrayOutputStream caracteres = new ByteArrayOutputStream();
        int sustituidos = 0;
        for (int indice : orden) {
            char c = texto.charAt(indice);
            Fuente.Glifo glifo = fuente.get(c);
            if (glifo == null) {
                glifo = fuente.get('?');
                sustituidos++;
            }
            int color = (colores != null) ? colores[indice] : rgb;
            int es32 = (altoReal >= 32) ? 1 : 0;
            int esAncho = (glifo.ancho > (es32 == 1 ? 16 : 8)) ? 1 : 0;
            caracteres.write((es32 << 1) | esAncho);
            caracteres.write((color >> 16) & 0xFF);
            caracteres.write((color >> 8) & 0xFF);
            caracteres.write(color & 0xFF);
            byte[] datosGlifo = espejo ? espejarGlifo(glifo.datos, altoReal) : glifo.datos;
            caracteres.write(datosGlifo, 0, datosGlifo.length);
        }

        ByteArrayOutputStream carga = new ByteArrayOutputStream();
        carga.write(n);
        carga.write(0x00);
        carga.write(0x01);
        carga.write(0x01);
        carga.write(efecto & 0xFF);
        carga.write(velocidad & 0xFF);
        carga.write(arcoiris & 0xFF);
        carga.write((rgb >> 16) & 0xFF);
        carga.write((rgb >> 8) & 0xFF);
        carga.write(rgb & 0xFF);
        if (fondoRgb >= 0) {
            carga.write(0x01);
            carga.write((fondoRgb >> 16) & 0xFF);
            carga.write((fondoRgb >> 8) & 0xFF);
            carga.write(fondoRgb & 0xFF);
        } else {
            carga.write(0x00);
            carga.write(0x00);
            carga.write(0x00);
            carga.write(0x00);
        }
        byte[] cuerpoCaracteres = caracteres.toByteArray();
        carga.write(cuerpoCaracteres, 0, cuerpoCaracteres.length);
        byte[] datos = carga.toByteArray();

        CRC32 crc = new CRC32();
        crc.update(datos);
        long valorCrc = crc.getValue();
        // Ventanas de 4 KB como la app oficial (pypixelcolor usa 12 KB;
        // 4 KB cabe en ambos). Primera opción 00, siguientes 02, mismo
        // tamaño total y CRC en todas. ACK 1 por ventana y 3 al final.
        List<byte[]> ventanas = new ArrayList<>();
        int ventana = 4096;
        for (int pos = 0, numero = 0; pos < datos.length; pos += ventana, numero++) {
            int trozo = Math.min(ventana, datos.length - pos);
            ByteArrayOutputStream marco = new ByteArrayOutputStream();
            int longitudTotal = 2 + 3 + 4 + 4 + 2 + trozo;
            marco.write(longitudTotal & 0xFF);
            marco.write((longitudTotal >> 8) & 0xFF);
            marco.write(0x00);
            marco.write(0x01);
            marco.write(numero == 0 ? 0x00 : 0x02);
            escribirEnteroLE(marco, datos.length);
            escribirEnteroLE(marco, (int) valorCrc);
            marco.write(0x00);
            marco.write(ranura & 0xFF);
            marco.write(datos, pos, trozo);
            ventanas.add(marco.toByteArray());
        }
        return new TextoCodificado(ventanas, sustituidos);
    }

    private static void invertir(int[] orden) {
        for (int i = 0, j = orden.length - 1; i < j; i++, j--) {
            int t = orden[i];
            orden[i] = orden[j];
            orden[j] = t;
        }
    }

    /** Espejo horizontal de un glifo: por fila, bytes al revés y bits al revés. */
    private static byte[] espejarGlifo(byte[] datos, int alto) {
        int porFila = datos.length / alto;
        byte[] salida = new byte[datos.length];
        for (int fila = 0; fila < alto; fila++) {
            for (int i = 0; i < porFila; i++) {
                int b = datos[fila * porFila + (porFila - 1 - i)] & 0xFF;
                salida[fila * porFila + i] = (byte) (Integer.reverse(b) >>> 24);
            }
        }
        return salida;
    }

    /** Paleta arcoíris por letra (rojo, naranja, amarillo, verde, cian, azul, magenta). */
    static int[] coloresArcoiris(int n) {
        int[] paleta = {0xFF0000, 0xFF8000, 0xFFFF00, 0x00FF00,
                0x00FFFF, 0x0066FF, 0xFF00FF};
        int[] colores = new int[n];
        for (int i = 0; i < n; i++) {
            colores[i] = paleta[i % paleta.length];
        }
        return colores;
    }

    /**
     * set_clock_mode: [11, 0, 6, 1, estilo, 24h, fecha, año%100, mes, día, díaSemana]
     * con díaSemana lunes=1 .. domingo=7. La hora no va aquí: la pone
     * pedirInfo/set_time al conectar (el panel la sigue contando solo).
     */
    static byte[] reloj(int estilo, boolean formato24, boolean mostrarFecha,
                        int anio, int mes, int dia, int diaSemana) {
        estilo = Math.max(0, Math.min(8, estilo));
        return new byte[]{11, 0, 6, 1, (byte) estilo,
                (byte) (formato24 ? 1 : 0), (byte) (mostrarFecha ? 1 : 0),
                (byte) (anio % 100), (byte) mes, (byte) dia, (byte) diaSemana};
    }

    /** set_orientation: [5, 0, 6, 0x80, valor] rotación 0=0, 1=90, 2=180, 3=270. NO es espejo. */
    static byte[] orientacion(int valor) {
        valor = Math.max(0, Math.min(3, valor));
        return new byte[]{5, 0, 6, (byte) 0x80, (byte) valor};
    }

    /**
     * send_image: el archivo PNG (gif=false) o GIF (gif=true) viaja tal cual,
     * en ventanas de 12 KB con ACK por ventana. Devuelve las ventanas.
     */
    static List<byte[]> codificarImagen(byte[] archivo, boolean gif, int ranura) {
        if (archivo == null || archivo.length == 0) {
            throw new IllegalArgumentException("Imagen vacía");
        }
        CRC32 crc = new CRC32();
        crc.update(archivo);
        List<byte[]> ventanas = new ArrayList<>();
        int ventana = 12 * 1024;
        for (int pos = 0, numero = 0; pos < archivo.length; pos += ventana, numero++) {
            int trozo = Math.min(ventana, archivo.length - pos);
            ByteArrayOutputStream marco = new ByteArrayOutputStream();
            int longitudTotal = 2 + 3 + 4 + 4 + 2 + trozo;
            marco.write(longitudTotal & 0xFF);
            marco.write((longitudTotal >> 8) & 0xFF);
            marco.write(gif ? 0x03 : 0x02);
            marco.write(0x00);
            marco.write(numero == 0 ? 0x00 : 0x02);
            escribirEnteroLE(marco, archivo.length);
            escribirEnteroLE(marco, (int) crc.getValue());
            marco.write(gif ? 0x02 : 0x00);
            marco.write(ranura & 0xFF);
            marco.write(archivo, pos, trozo);
            ventanas.add(marco.toByteArray());
        }
        return ventanas;
    }

    private static void escribirEnteroLE(ByteArrayOutputStream out, int valor) {
        out.write(valor & 0xFF);
        out.write((valor >> 8) & 0xFF);
        out.write((valor >> 16) & 0xFF);
        out.write((valor >> 24) & 0xFF);
    }

    /** set_brightness: [5, 0, 4, 0x80, nivel] con nivel 0..100. */
    static byte[] brillo(int nivel) {
        nivel = Math.max(0, Math.min(100, nivel));
        return new byte[]{5, 0, 4, (byte) 0x80, (byte) nivel};
    }

    /** set_power: [5, 0, 7, 1, 1=encendido / 0=apagado]. */
    static byte[] encendido(boolean encender) {
        return new byte[]{5, 0, 7, 1, (byte) (encender ? 1 : 0)};
    }

    /** show_slot: [7, 0, 8, 0x80, 1, 0, número]. */
    static byte[] mostrarRanura(int numero) {
        return new byte[]{7, 0, 8, (byte) 0x80, 1, 0, (byte) (numero & 0xFF)};
    }

    /** Pedir info: [8, 0, 1, 0x80, hora, minuto, segundo, idioma]. */
    static byte[] pedirInfo(int hora, int minuto, int segundo) {
        return new byte[]{8, 0, 1, (byte) 0x80,
                (byte) hora, (byte) minuto, (byte) segundo, 0};
    }

    // Tipo de dispositivo -> {ancho, alto} (device_info.py de pypixelcolor)
    private static final int[][] TAMANOS = {
        // tipo, ancho, alto
        {128, 64, 64}, {129, 32, 32}, {130, 32, 16}, {131, 64, 16},
        {132, 96, 16}, {133, 64, 20}, {134, 128, 32}, {135, 144, 16},
        {136, 192, 16}, {137, 48, 24}, {138, 64, 32}, {139, 96, 32},
        {140, 128, 32}, {141, 96, 32}, {142, 160, 32}, {143, 192, 32},
        {144, 256, 32}, {145, 320, 32}, {146, 384, 32}, {147, 448, 32},
    };

    /**
     * Interpreta la respuesta de info: el tipo va en el byte 4.
     * Devuelve {ancho, alto, tipo} o null si no se reconoce.
     */
    static int[] interpretarInfo(byte[] respuesta) {
        if (respuesta == null || respuesta.length < 5) {
            return null;
        }
        int tipo = respuesta[4] & 0xFF;
        for (int[] fila : TAMANOS) {
            if (fila[0] == tipo) {
                return new int[]{fila[1], fila[2], tipo};
            }
        }
        return null;
    }

    /** ¿Es una notificación ACK de ventana? (ack_manager.py) */
    static boolean esAck(byte[] datos) {
        return datos != null && datos.length >= 5 && datos[0] == 0x05
                && (datos[4] == 0 || datos[4] == 1 || datos[4] == 3);
    }


    /** Código ACK: -1 si no es ACK; 0=CRC mal, 1=bloque/OK, 2=rechazado, 3=hecho. */
    static int codigoAck(byte[] datos) {
        if (datos == null || datos.length != 5 || datos[0] != 0x05 || datos[1] != 0) {
            return -1;
        }
        return datos[4] & 0xFF;
    }

    static boolean esRespuestaInfo(byte[] r) {
        return r != null && r.length >= 11 && r[2] == 0x01 && r[3] == (byte) 0x80;
    }

    /** Byte 10 de la info: 1 = panel protegido con contraseña. */
    static boolean tieneContrasena(byte[] r) {
        return esRespuestaInfo(r) && r[10] == 1;
    }

    /** Verificación de contraseña de 6 dígitos como tres parejas decimales. */
    static byte[] verificarContrasena(String seisDigitos) {
        return new byte[]{7, 0, 5, 2,
                (byte) Integer.parseInt(seisDigitos.substring(0, 2)),
                (byte) Integer.parseInt(seisDigitos.substring(2, 4)),
                (byte) Integer.parseInt(seisDigitos.substring(4, 6))};
    }

    /** Salir del modo DIY: sin esto, mostrar ranura tras enviar no hace nada. */
    static byte[] salirModoDiy() {
        return new byte[]{5, 0, 4, 1, 0};
    }

    /** Parte un paquete en trozos para escribir por BLE. */
    static List<byte[]> trocear(byte[] paquete, int tamanoTrozo) {
        List<byte[]> trozos = new ArrayList<>();
        for (int pos = 0; pos < paquete.length; pos += tamanoTrozo) {
            int fin = Math.min(pos + tamanoTrozo, paquete.length);
            byte[] trozo = new byte[fin - pos];
            System.arraycopy(paquete, pos, trozo, 0, trozo.length);
            trozos.add(trozo);
        }
        return trozos;
    }

    static String aHex(byte[] datos) {
        StringBuilder sb = new StringBuilder(datos.length * 2);
        for (byte b : datos) {
            sb.append(String.format("%02x", b & 0xFF));
        }
        return sb.toString();
    }
}
