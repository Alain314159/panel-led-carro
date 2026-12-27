package zorvanx.panelled;

/**
 * Convierte una foto (píxeles ARGB) a los puntos del panel: recorte
 * central a la proporción del panel, reducción por promedio de bloque
 * y realce para LED (los tonos medios se apagan mucho en un panel).
 * Lógica pura sin Android para probarla en la JVM; MainActivity solo
 * decodifica el Bitmap y codifica el PNG resultante.
 */
final class ImagenPanel {

    private ImagenPanel() {}

    /**
     * Devuelve anchoPanel*altoPanel píxeles 0xRRGGBB fila a fila.
     * argb: píxeles de origen 0xAARRGGBB, anchoOrigen x altoOrigen.
     */
    static int[] convertir(int[] argb, int anchoOrigen, int altoOrigen,
                           int anchoPanel, int altoPanel) {
        if (argb == null || anchoOrigen < 1 || altoOrigen < 1
                || argb.length < anchoOrigen * altoOrigen) {
            throw new IllegalArgumentException("Imagen de origen inválida");
        }
        // Recorte central a la proporción del panel.
        float proporcionPanel = (float) anchoPanel / altoPanel;
        int anchoRecorte = anchoOrigen;
        int altoRecorte = altoOrigen;
        if ((float) anchoOrigen / altoOrigen > proporcionPanel) {
            anchoRecorte = Math.max(1, Math.round(altoOrigen * proporcionPanel));
        } else {
            altoRecorte = Math.max(1, Math.round(anchoOrigen / proporcionPanel));
        }
        int x0 = (anchoOrigen - anchoRecorte) / 2;
        int y0 = (altoOrigen - altoRecorte) / 2;

        int[] salida = new int[anchoPanel * altoPanel];
        for (int y = 0; y < altoPanel; y++) {
            int sy0 = y0 + y * altoRecorte / altoPanel;
            int sy1 = Math.max(sy0 + 1, y0 + (y + 1) * altoRecorte / altoPanel);
            for (int x = 0; x < anchoPanel; x++) {
                int sx0 = x0 + x * anchoRecorte / anchoPanel;
                int sx1 = Math.max(sx0 + 1, x0 + (x + 1) * anchoRecorte / anchoPanel);
                long sumaR = 0, sumaG = 0, sumaB = 0;
                int cuenta = 0;
                // Muestreo con paso si el bloque es enorme (foto grande).
                int pasoX = Math.max(1, (sx1 - sx0) / 16);
                int pasoY = Math.max(1, (sy1 - sy0) / 16);
                for (int sy = sy0; sy < sy1 && sy < altoOrigen; sy += pasoY) {
                    for (int sx = sx0; sx < sx1 && sx < anchoOrigen; sx += pasoX) {
                        int px = argb[sy * anchoOrigen + sx];
                        int alfa = (px >>> 24) & 0xFF;
                        sumaR += ((px >> 16) & 0xFF) * alfa / 255;
                        sumaG += ((px >> 8) & 0xFF) * alfa / 255;
                        sumaB += (px & 0xFF) * alfa / 255;
                        cuenta++;
                    }
                }
                int r = cuenta == 0 ? 0 : (int) (sumaR / cuenta);
                int g = cuenta == 0 ? 0 : (int) (sumaG / cuenta);
                int b = cuenta == 0 ? 0 : (int) (sumaB / cuenta);
                salida[y * anchoPanel + x] = (realzar(r) << 16)
                        | (realzar(g) << 8) | realzar(b);
            }
        }
        return salida;
    }

    /**
     * Realce para LED: curva suave que levanta medios y apaga casi-negros
     * (en el panel un 30/255 apenas se ve y ensucia el fondo).
     */
    static int realzar(int valor) {
        valor = Math.max(0, Math.min(255, valor));
        if (valor < 14) {
            return 0;
        }
        double v = valor / 255.0;
        double salida = Math.pow(v, 0.72);
        return Math.min(255, (int) Math.round(salida * 255));
    }

    /** ¿El archivo parece un GIF? (cabecera GIF87a/GIF89a) */
    static boolean esGif(byte[] datos) {
        return datos != null && datos.length > 6
                && datos[0] == 'G' && datos[1] == 'I' && datos[2] == 'F'
                && datos[3] == '8' && (datos[4] == '7' || datos[4] == '9')
                && datos[5] == 'a';
    }
}
