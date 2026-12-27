package zorvanx.panelled;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Rejilla de dibujo del tamaño del panel: píxeles 0xRRGGBB, 0 = apagado.
 * Lógica pura sin Android: pintar, borrar, rellenar (flood fill),
 * deshacer y guardarse como texto en preferencias.
 */
final class Dibujo {

    private int ancho;
    private int alto;
    private int[] pixeles;
    private final Deque<int[]> historia = new ArrayDeque<>();
    private static final int MAX_HISTORIA = 30;

    Dibujo(int ancho, int alto) {
        this.ancho = Math.max(1, ancho);
        this.alto = Math.max(1, alto);
        this.pixeles = new int[this.ancho * this.alto];
    }

    int ancho() { return ancho; }
    int alto() { return alto; }

    /** Cambia el tamaño conservando lo que quepa (esquina superior izquierda). */
    void redimensionar(int nuevoAncho, int nuevoAlto) {
        nuevoAncho = Math.max(1, nuevoAncho);
        nuevoAlto = Math.max(1, nuevoAlto);
        if (nuevoAncho == ancho && nuevoAlto == alto) {
            return;
        }
        int[] nuevos = new int[nuevoAncho * nuevoAlto];
        for (int y = 0; y < Math.min(alto, nuevoAlto); y++) {
            for (int x = 0; x < Math.min(ancho, nuevoAncho); x++) {
                nuevos[y * nuevoAncho + x] = pixeles[y * ancho + x];
            }
        }
        ancho = nuevoAncho;
        alto = nuevoAlto;
        pixeles = nuevos;
        historia.clear();
    }

    int colorEn(int x, int y) {
        if (x < 0 || y < 0 || x >= ancho || y >= alto) {
            return 0;
        }
        return pixeles[y * ancho + x];
    }

    /** Copia de los píxeles (0xRRGGBB por punto, fila a fila). */
    int[] pixeles() {
        return pixeles.clone();
    }

    /** Guarda el estado actual para poder deshacer. Llamar al empezar un trazo. */
    void guardarEnHistoria() {
        historia.push(pixeles.clone());
        while (historia.size() > MAX_HISTORIA) {
            historia.removeLast();
        }
    }

    boolean deshacer() {
        if (historia.isEmpty()) {
            return false;
        }
        pixeles = historia.pop();
        return true;
    }

    boolean hayHistoria() {
        return !historia.isEmpty();
    }

    void pintar(int x, int y, int rgb) {
        if (x < 0 || y < 0 || x >= ancho || y >= alto) {
            return;
        }
        pixeles[y * ancho + x] = rgb & 0xFFFFFF;
    }

    /** Línea entre dos puntos (para que el dedo no deje huecos). */
    void trazo(int x0, int y0, int x1, int y1, int rgb) {
        int pasos = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        if (pasos == 0) {
            pintar(x0, y0, rgb);
            return;
        }
        for (int i = 0; i <= pasos; i++) {
            pintar(Math.round(x0 + (float) (x1 - x0) * i / pasos),
                    Math.round(y0 + (float) (y1 - y0) * i / pasos), rgb);
        }
    }

    /** Rellena la zona del mismo color que toca el punto (flood fill). */
    void rellenar(int x, int y, int rgb) {
        rgb &= 0xFFFFFF;
        if (x < 0 || y < 0 || x >= ancho || y >= alto) {
            return;
        }
        int objetivo = pixeles[y * ancho + x];
        if (objetivo == rgb) {
            return;
        }
        Deque<Integer> pila = new ArrayDeque<>();
        pila.push(y * ancho + x);
        while (!pila.isEmpty()) {
            int pos = pila.pop();
            if (pixeles[pos] != objetivo) {
                continue;
            }
            pixeles[pos] = rgb;
            int px = pos % ancho;
            int py = pos / ancho;
            if (px > 0) pila.push(pos - 1);
            if (px < ancho - 1) pila.push(pos + 1);
            if (py > 0) pila.push(pos - ancho);
            if (py < alto - 1) pila.push(pos + ancho);
        }
    }

    void limpiar() {
        guardarEnHistoria();
        pixeles = new int[ancho * alto];
    }

    boolean vacio() {
        for (int p : pixeles) {
            if (p != 0) {
                return false;
            }
        }
        return true;
    }

    /** Serializa: "anchoxalto:rrggbb,rrggbb,..." solo para preferencias. */
    String aTexto() {
        StringBuilder sb = new StringBuilder();
        sb.append(ancho).append('x').append(alto).append(':');
        for (int i = 0; i < pixeles.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(String.format("%06x", pixeles[i]));
        }
        return sb.toString();
    }

    static Dibujo desdeTexto(String guardado, int anchoDefecto, int altoDefecto) {
        Dibujo d = new Dibujo(anchoDefecto, altoDefecto);
        if (guardado == null) {
            return d;
        }
        try {
            int corte = guardado.indexOf(':');
            String[] dims = guardado.substring(0, corte).split("x");
            int a = Integer.parseInt(dims[0]);
            int h = Integer.parseInt(dims[1]);
            if (a < 1 || a > 512 || h < 1 || h > 128) {
                return d;
            }
            String[] partes = guardado.substring(corte + 1).split(",");
            if (partes.length != a * h) {
                return d;
            }
            Dibujo cargado = new Dibujo(a, h);
            for (int i = 0; i < partes.length; i++) {
                cargado.pixeles[i] = Integer.parseInt(partes[i], 16) & 0xFFFFFF;
            }
            return cargado;
        } catch (Exception corrupto) {
            return d;
        }
    }
}
