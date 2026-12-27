package zorvanx.panelled;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Codificador GIF89a propio, sin dependencias (Android no trae uno):
 * fotogramas RGB completos, paleta global compartida cuantizada a un
 * máximo de colores, compresión LZW y bucle infinito (NETSCAPE2.0).
 * Lógica pura: se puede probar en la JVM contra cualquier decodificador.
 *
 * Cada fotograma es un int[ancho*alto] con píxeles 0xRRGGBB fila a fila
 * (el mismo formato que produce {@link ImagenPanel}). Los retardos van
 * en centésimas de segundo, como en el formato GIF: 10 = 0,10 s.
 */
final class CodificadorGif {

    /** Máximo de colores que admite una paleta GIF. */
    static final int MAX_COLORES = 256;

    /** Resultado con el detalle de la paleta realmente usada. */
    static final class Resultado {
        final byte[] gif;
        /** Colores de la paleta global (sin contar el relleno a potencia de 2). */
        final int coloresPaleta;
        /** true si había más colores que el máximo y hubo que cuantizar. */
        final boolean cuantizado;

        Resultado(byte[] gif, int coloresPaleta, boolean cuantizado) {
            this.gif = gif;
            this.coloresPaleta = coloresPaleta;
            this.cuantizado = cuantizado;
        }
    }

    private CodificadorGif() {}

    /** Codifica con paleta de hasta 256 colores. retardosCs puede ser null (10 cs cada uno). */
    static byte[] codificar(List<int[]> fotogramas, int ancho, int alto,
                            int[] retardosCs) {
        return codificar(fotogramas, ancho, alto, retardosCs, MAX_COLORES);
    }

    /**
     * Codifica con paleta de hasta maxColores (2..256). Bajar a 128, 64 o
     * menos reduce el tamaño a costa de fusionar colores parecidos
     * (cuantización por corte mediano sobre todos los fotogramas, así la
     * paleta es la misma en toda la animación y no parpadea).
     * Si los fotogramas ya usan maxColores o menos, la paleta es exacta
     * y ningún píxel cambia de color.
     */
    static byte[] codificar(List<int[]> fotogramas, int ancho, int alto,
                            int[] retardosCs, int maxColores) {
        return codificarConDetalle(fotogramas, ancho, alto, retardosCs,
                maxColores).gif;
    }

    /** Igual que {@link #codificar(List, int, int, int[], int)} informando de la paleta. */
    static Resultado codificarConDetalle(List<int[]> fotogramas, int ancho,
                                         int alto, int[] retardosCs,
                                         int maxColores) {
        validar(fotogramas, ancho, alto, retardosCs, maxColores);
        Paleta paleta = construirPaleta(fotogramas, maxColores);
        int tamanoPaleta = 2;
        while (tamanoPaleta < paleta.colores.length) {
            tamanoPaleta <<= 1;
        }
        int bitsPaleta = Integer.numberOfTrailingZeros(tamanoPaleta);
        int codigoMinimo = Math.max(2, bitsPaleta);

        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        escribirAscii(salida, "GIF89a");
        escribirCorto(salida, ancho);
        escribirCorto(salida, alto);
        // Tabla global sí, resolución de color 8 bits, sin ordenar, tamaño.
        salida.write(0xF0 | (bitsPaleta - 1));
        salida.write(0); // índice de fondo
        salida.write(0); // proporción de píxel
        for (int i = 0; i < tamanoPaleta; i++) {
            int rgb = i < paleta.colores.length ? paleta.colores[i] : 0;
            salida.write((rgb >> 16) & 0xFF);
            salida.write((rgb >> 8) & 0xFF);
            salida.write(rgb & 0xFF);
        }
        // Bucle infinito: extensión NETSCAPE2.0 con repeticiones = 0.
        salida.write(0x21);
        salida.write(0xFF);
        salida.write(11);
        escribirAscii(salida, "NETSCAPE2.0");
        salida.write(3);
        salida.write(1);
        escribirCorto(salida, 0);
        salida.write(0);

        int[] indices = new int[ancho * alto];
        for (int f = 0; f < fotogramas.size(); f++) {
            int retardo = retardosCs == null ? 10 : retardosCs[f];
            // Control gráfico: no descartar el fotograma (son completos y
            // opacos), sin transparencia, con su retardo.
            salida.write(0x21);
            salida.write(0xF9);
            salida.write(4);
            salida.write(0x04);
            escribirCorto(salida, retardo);
            salida.write(0);
            salida.write(0);
            // Descriptor de imagen: fotograma completo, sin tabla local.
            salida.write(0x2C);
            escribirCorto(salida, 0);
            escribirCorto(salida, 0);
            escribirCorto(salida, ancho);
            escribirCorto(salida, alto);
            salida.write(0);
            salida.write(codigoMinimo);
            int[] fotograma = fotogramas.get(f);
            for (int i = 0; i < indices.length; i++) {
                indices[i] = paleta.indiceDe(fotograma[i] & 0xFFFFFF);
            }
            new Lzw(salida, codigoMinimo).comprimir(indices);
            salida.write(0); // fin de los subbloques de datos
        }
        salida.write(0x3B); // tráiler
        return new Resultado(salida.toByteArray(), paleta.colores.length,
                paleta.cuantizado);
    }

    private static void validar(List<int[]> fotogramas, int ancho, int alto,
                                int[] retardosCs, int maxColores) {
        if (fotogramas == null || fotogramas.isEmpty()) {
            throw new IllegalArgumentException("Sin fotogramas que codificar");
        }
        if (ancho < 1 || ancho > 65535 || alto < 1 || alto > 65535) {
            throw new IllegalArgumentException(
                    "Tamaño inválido: " + ancho + "×" + alto);
        }
        if (maxColores < 2 || maxColores > MAX_COLORES) {
            throw new IllegalArgumentException(
                    "maxColores debe estar entre 2 y 256: " + maxColores);
        }
        if (retardosCs != null && retardosCs.length != fotogramas.size()) {
            throw new IllegalArgumentException("Hay " + fotogramas.size()
                    + " fotogramas y " + retardosCs.length + " retardos");
        }
        for (int f = 0; f < fotogramas.size(); f++) {
            int[] fotograma = fotogramas.get(f);
            if (fotograma == null || fotograma.length != ancho * alto) {
                throw new IllegalArgumentException("El fotograma " + f
                        + " no tiene " + (ancho * alto) + " píxeles");
            }
            if (retardosCs != null
                    && (retardosCs[f] < 0 || retardosCs[f] > 65535)) {
                throw new IllegalArgumentException("Retardo fuera de rango"
                        + " en el fotograma " + f + ": " + retardosCs[f]);
            }
        }
    }

    private static void escribirAscii(ByteArrayOutputStream salida, String texto) {
        for (int i = 0; i < texto.length(); i++) {
            salida.write(texto.charAt(i));
        }
    }

    private static void escribirCorto(ByteArrayOutputStream salida, int valor) {
        salida.write(valor & 0xFF);
        salida.write((valor >> 8) & 0xFF);
    }

    // ---------- Paleta: exacta si cabe, corte mediano si no ----------

    private static final class Paleta {
        final int[] colores;
        final boolean cuantizado;
        private final Map<Integer, Integer> indiceExacto; // null si cuantizada
        private final int[] indicePorCubo;                // null si exacta

        Paleta(int[] colores, boolean cuantizado,
               Map<Integer, Integer> indiceExacto, int[] indicePorCubo) {
            this.colores = colores;
            this.cuantizado = cuantizado;
            this.indiceExacto = indiceExacto;
            this.indicePorCubo = indicePorCubo;
        }

        int indiceDe(int rgb) {
            if (indiceExacto != null) {
                return indiceExacto.get(rgb);
            }
            return indicePorCubo[cubo(rgb)];
        }
    }

    /** Cubo de 5 bits por canal: agrupa colores casi iguales para cuantizar. */
    private static int cubo(int rgb) {
        return (((rgb >> 16) & 0xF8) << 7)
                | (((rgb >> 8) & 0xF8) << 2)
                | ((rgb & 0xF8) >> 3);
    }

    private static Paleta construirPaleta(List<int[]> fotogramas, int maxColores) {
        // Una pasada: conteo exacto (hasta pasarse del máximo) y cubos.
        Map<Integer, Integer> conteo = new HashMap<>();
        int[] cuentaCubo = new int[32768];
        long[] sumaR = new long[32768];
        long[] sumaG = new long[32768];
        long[] sumaB = new long[32768];
        boolean exacto = true;
        for (int[] fotograma : fotogramas) {
            for (int pixel : fotograma) {
                int rgb = pixel & 0xFFFFFF;
                int c = cubo(rgb);
                cuentaCubo[c]++;
                sumaR[c] += (rgb >> 16) & 0xFF;
                sumaG[c] += (rgb >> 8) & 0xFF;
                sumaB[c] += rgb & 0xFF;
                if (exacto) {
                    Integer antes = conteo.get(rgb);
                    if (antes == null) {
                        if (conteo.size() >= maxColores) {
                            exacto = false;
                            conteo = null;
                        } else {
                            conteo.put(rgb, 1);
                        }
                    } else {
                        conteo.put(rgb, antes + 1);
                    }
                }
            }
        }
        if (exacto) {
            // Paleta exacta, ordenada por uso (el fondo suele quedar el 0).
            List<Map.Entry<Integer, Integer>> entradas =
                    new ArrayList<>(conteo.entrySet());
            entradas.sort((a, b) -> {
                int porUso = Integer.compare(b.getValue(), a.getValue());
                return porUso != 0 ? porUso
                        : Integer.compare(a.getKey(), b.getKey());
            });
            int[] colores = new int[entradas.size()];
            Map<Integer, Integer> indice = new HashMap<>();
            for (int i = 0; i < entradas.size(); i++) {
                colores[i] = entradas.get(i).getKey();
                indice.put(colores[i], i);
            }
            return new Paleta(colores, false, indice, null);
        }
        return paletaCorteMediano(cuentaCubo, sumaR, sumaG, sumaB, maxColores);
    }

    /**
     * Corte mediano clásico sobre los cubos ocupados: se parte por la
     * mitad (en población) la caja con mayor rango de color hasta tener
     * maxColores cajas; cada color de paleta es la media ponderada de su
     * caja. Cada cubo se asigna después al color de paleta más cercano.
     */
    private static Paleta paletaCorteMediano(int[] cuenta, long[] sumaR,
                                             long[] sumaG, long[] sumaB,
                                             int maxColores) {
        int ocupados = 0;
        for (int n : cuenta) {
            if (n > 0) {
                ocupados++;
            }
        }
        int[] cubos = new int[ocupados];
        int[] colorCubo = new int[32768];
        int pos = 0;
        for (int c = 0; c < cuenta.length; c++) {
            if (cuenta[c] > 0) {
                cubos[pos++] = c;
                colorCubo[c] = ((int) (sumaR[c] / cuenta[c]) << 16)
                        | ((int) (sumaG[c] / cuenta[c]) << 8)
                        | (int) (sumaB[c] / cuenta[c]);
            }
        }
        List<int[]> cajas = new ArrayList<>();
        cajas.add(cubos);
        while (cajas.size() < maxColores) {
            int mejor = -1;
            int mejorRango = 0;
            int mejorCanal = 0;
            long mejorPoblacion = -1;
            for (int i = 0; i < cajas.size(); i++) {
                int[] caja = cajas.get(i);
                if (caja.length < 2) {
                    continue;
                }
                int[] min = {255, 255, 255};
                int[] max = {0, 0, 0};
                long poblacion = 0;
                for (int c : caja) {
                    poblacion += cuenta[c];
                    for (int canal = 0; canal < 3; canal++) {
                        int v = (colorCubo[c] >> (16 - 8 * canal)) & 0xFF;
                        min[canal] = Math.min(min[canal], v);
                        max[canal] = Math.max(max[canal], v);
                    }
                }
                int canal = 0;
                for (int k = 1; k < 3; k++) {
                    if (max[k] - min[k] > max[canal] - min[canal]) {
                        canal = k;
                    }
                }
                int rango = max[canal] - min[canal];
                if (rango > mejorRango
                        || (rango == mejorRango && rango > 0
                                && poblacion > mejorPoblacion)) {
                    mejor = i;
                    mejorRango = rango;
                    mejorCanal = canal;
                    mejorPoblacion = poblacion;
                }
            }
            if (mejor < 0) {
                break; // ninguna caja se puede partir más
            }
            int[] caja = cajas.remove(mejor);
            final int desplazamiento = 16 - 8 * mejorCanal;
            Integer[] ordenados = new Integer[caja.length];
            for (int i = 0; i < caja.length; i++) {
                ordenados[i] = caja[i];
            }
            Arrays.sort(ordenados, (a, b) -> Integer.compare(
                    (colorCubo[a] >> desplazamiento) & 0xFF,
                    (colorCubo[b] >> desplazamiento) & 0xFF));
            long mitad = mejorPoblacion / 2;
            long acumulado = 0;
            int corte = 1;
            for (int i = 0; i < ordenados.length - 1; i++) {
                acumulado += cuenta[ordenados[i]];
                corte = i + 1;
                if (acumulado >= mitad) {
                    break;
                }
            }
            int[] izquierda = new int[corte];
            int[] derecha = new int[ordenados.length - corte];
            for (int i = 0; i < ordenados.length; i++) {
                if (i < corte) {
                    izquierda[i] = ordenados[i];
                } else {
                    derecha[i - corte] = ordenados[i];
                }
            }
            cajas.add(izquierda);
            cajas.add(derecha);
        }
        int[] colores = new int[cajas.size()];
        for (int i = 0; i < cajas.size(); i++) {
            long r = 0, g = 0, b = 0, total = 0;
            for (int c : cajas.get(i)) {
                r += sumaR[c];
                g += sumaG[c];
                b += sumaB[c];
                total += cuenta[c];
            }
            colores[i] = ((int) (r / total) << 16)
                    | ((int) (g / total) << 8)
                    | (int) (b / total);
        }
        int[] indicePorCubo = new int[32768];
        Arrays.fill(indicePorCubo, 0);
        for (int c : cubos) {
            int mejorIndice = 0;
            int mejorDistancia = Integer.MAX_VALUE;
            int rgb = colorCubo[c];
            for (int i = 0; i < colores.length; i++) {
                int dr = ((rgb >> 16) & 0xFF) - ((colores[i] >> 16) & 0xFF);
                int dg = ((rgb >> 8) & 0xFF) - ((colores[i] >> 8) & 0xFF);
                int db = (rgb & 0xFF) - (colores[i] & 0xFF);
                int distancia = dr * dr + dg * dg + db * db;
                if (distancia < mejorDistancia) {
                    mejorDistancia = distancia;
                    mejorIndice = i;
                }
            }
            indicePorCubo[c] = mejorIndice;
        }
        return new Paleta(colores, true, null, indicePorCubo);
    }

    // ---------- LZW de GIF (código variable, subbloques de 255) ----------

    private static final class Lzw {
        private final ByteArrayOutputStream salida;
        private final int codigoMinimo;
        private final int codigoLimpiar;
        private final int codigoFin;
        private int tamanoCodigo;
        private int siguienteCodigo;
        private final Map<Integer, Integer> diccionario = new HashMap<>();
        private int acumulador;
        private int bitsAcumulados;
        private final byte[] bloque = new byte[255];
        private int enBloque;

        Lzw(ByteArrayOutputStream salida, int codigoMinimo) {
            this.salida = salida;
            this.codigoMinimo = codigoMinimo;
            this.codigoLimpiar = 1 << codigoMinimo;
            this.codigoFin = codigoLimpiar + 1;
            reiniciar();
        }

        private void reiniciar() {
            diccionario.clear();
            siguienteCodigo = codigoFin + 1;
            tamanoCodigo = codigoMinimo + 1;
        }

        void comprimir(int[] indices) {
            emitir(codigoLimpiar);
            int prefijo = indices[0];
            for (int i = 1; i < indices.length; i++) {
                int k = indices[i];
                int clave = (prefijo << 8) | k;
                Integer conocido = diccionario.get(clave);
                if (conocido != null) {
                    prefijo = conocido;
                    continue;
                }
                emitir(prefijo);
                if (siguienteCodigo < 4096) {
                    diccionario.put(clave, siguienteCodigo++);
                } else {
                    // Diccionario lleno: código de limpieza y a empezar,
                    // emitido con el tamaño vigente antes de reiniciar.
                    emitir(codigoLimpiar);
                    reiniciar();
                }
                prefijo = k;
            }
            emitir(prefijo);
            emitir(codigoFin);
            if (bitsAcumulados > 0) {
                meterByte(acumulador & 0xFF);
                acumulador = 0;
                bitsAcumulados = 0;
            }
            vaciarBloque();
        }

        private void emitir(int codigo) {
            acumulador |= codigo << bitsAcumulados;
            bitsAcumulados += tamanoCodigo;
            while (bitsAcumulados >= 8) {
                meterByte(acumulador & 0xFF);
                acumulador >>>= 8;
                bitsAcumulados -= 8;
            }
            // El decodificador va un código por detrás añadiendo entradas:
            // el tamaño crece cuando el próximo código libre ya no cabe.
            if (siguienteCodigo > (1 << tamanoCodigo) - 1
                    && tamanoCodigo < 12) {
                tamanoCodigo++;
            }
        }

        private void meterByte(int b) {
            bloque[enBloque++] = (byte) b;
            if (enBloque == bloque.length) {
                vaciarBloque();
            }
        }

        private void vaciarBloque() {
            if (enBloque > 0) {
                salida.write(enBloque);
                salida.write(bloque, 0, enBloque);
                enBloque = 0;
            }
        }
    }
}
