package zorvanx.panelled;

import java.util.Map;

/**
 * Convierte texto en la matriz de puntos que recibirá el panel, usando
 * los mismos glifos de {@link Fuente} que codifica {@link Protocolo}.
 * Sin dependencias de Android: se puede probar en la JVM.
 *
 * Formato de cada glifo (ver herramientas/generar_fuente.py): filas de
 * arriba abajo; cada fila ocupa ancho/8 bytes y el bit x%8 del byte
 * x/8 es el píxel de la columna x (el bit menos significativo es el
 * píxel de la izquierda, porque pypixelcolor invierte los bits).
 * Cada carácter ocupa su celda completa (8 puntos de ancho con alto 16,
 * 16 con alto 32; la estrella ocupa el doble), sin separación extra:
 * es lo que va en el paquete.
 */
final class MatrizTexto {

    /** Matriz de un texto completo: pixeles[fila][columna]. */
    static final class Resultado {
        final boolean[][] pixeles;
        final int ancho;        // puntos de ancho del texto entero
        final int alto;         // 16 o 32
        final int sustituidos;  // caracteres sin glifo, salen como «?»

        Resultado(boolean[][] pixeles, int ancho, int alto, int sustituidos) {
            this.pixeles = pixeles;
            this.ancho = ancho;
            this.alto = alto;
            this.sustituidos = sustituidos;
        }
    }

    private MatrizTexto() {}

    /**
     * Compone el texto en orden de lectura. Ojo: con desplazamiento a la
     * derecha Protocolo invierte el orden en el paquete para que el panel
     * lo lea bien; la vista previa debe mostrarlo como se lee, sin invertir.
     * Un carácter desconocido se sustituye por «?» igual que al enviar
     * (un emoji cuenta como 2, porque son 2 unidades UTF-16).
     */
    static Resultado componer(String texto, int alto) {
        int altoReal = (alto >= 32) ? 32 : 16;
        Map<Character, Fuente.Glifo> fuente =
                (altoReal >= 32) ? Fuente.ALTO_32 : Fuente.ALTO_16;
        if (texto == null) {
            texto = "";
        }
        Fuente.Glifo[] glifos = new Fuente.Glifo[texto.length()];
        int ancho = 0;
        int sustituidos = 0;
        for (int i = 0; i < texto.length(); i++) {
            Fuente.Glifo glifo = fuente.get(texto.charAt(i));
            if (glifo == null) {
                glifo = fuente.get('?');
                sustituidos++;
            }
            glifos[i] = glifo;
            ancho += glifo.ancho;
        }
        boolean[][] pixeles = new boolean[altoReal][ancho];
        int x0 = 0;
        for (Fuente.Glifo glifo : glifos) {
            int bytesPorFila = glifo.ancho / 8;
            for (int y = 0; y < altoReal; y++) {
                for (int x = 0; x < glifo.ancho; x++) {
                    int b = glifo.datos[y * bytesPorFila + x / 8];
                    if (((b >> (x % 8)) & 1) != 0) {
                        pixeles[y][x0 + x] = true;
                    }
                }
            }
            x0 += glifo.ancho;
        }
        return new Resultado(pixeles, ancho, altoReal, sustituidos);
    }

    /** Columna donde empieza el texto para que quede centrado en el panel. */
    static int xCentrado(Resultado resultado, int anchoPanel) {
        return (anchoPanel - resultado.ancho) / 2;
    }

    /**
     * Recorta la ventana que se ve en un panel de anchoPanel × altoPanel
     * con el texto empezando en la columna xInicioTexto (puede ser
     * negativa o mayor que el panel: así se anima el desplazamiento).
     * Verticalmente el texto va centrado, así un panel de alto 20 con
     * glifos de 16 se ve con 2 filas libres arriba y abajo.
     */
    static boolean[][] ventana(Resultado resultado, int anchoPanel,
                               int altoPanel, int xInicioTexto) {
        boolean[][] vista = new boolean[altoPanel][anchoPanel];
        int y0 = (altoPanel - resultado.alto) / 2;
        for (int y = 0; y < resultado.alto; y++) {
            int fila = y + y0;
            if (fila < 0 || fila >= altoPanel) {
                continue;
            }
            for (int x = 0; x < resultado.ancho; x++) {
                int columna = x + xInicioTexto;
                if (columna >= 0 && columna < anchoPanel
                        && resultado.pixeles[y][x]) {
                    vista[fila][columna] = true;
                }
            }
        }
        return vista;
    }
}
