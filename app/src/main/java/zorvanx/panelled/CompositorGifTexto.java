package zorvanx.panelled;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Compone fotogramas del tamaño exacto del panel con una zona de
 * animación a un lado (p. ej. un GIF de 32×16) y texto al otro lado,
 * usando los glifos de {@link MatrizTexto}/{@link Fuente}. El texto se
 * recorta siempre a su zona: nunca pinta encima de la animación.
 *
 * Lógica pura sin Android. Uso típico desde la interfaz:
 * <pre>
 * CompositorGifTexto.Config config = new CompositorGifTexto.Config.Builder(128, 16)
 *         .animacion(fotogramasZona, 32, 16)   // int[] 0xRRGGBB de 32×16
 *         .ladoAnimacion(CompositorGifTexto.Lado.IZQUIERDA)
 *         .texto("TAXI LIBRE")
 *         .colorTexto(0x00FF00)
 *         .movimiento(CompositorGifTexto.Movimiento.ARRIBA_ABAJO)
 *         .velocidad(1)                        // puntos por fotograma
 *         .retardoCs(10)                       // 0,10 s por fotograma
 *         .build();
 * CompositorGifTexto.Resultado r = CompositorGifTexto.generarGif(config);
 * // r.gif listo para Protocolo.codificarImagen(r.gif, true, ranura);
 * // r.aviso explica en español si hubo que reducir para caber en 256 KB.
 * </pre>
 */
final class CompositorGifTexto {

    /** Límite de tamaño del GIF que acepta el envío al panel. */
    static final int MAX_BYTES_DEFECTO = 256 * 1024;

    /** Lado del panel que ocupa la zona de animación; el texto va al otro. */
    enum Lado { IZQUIERDA, DERECHA }

    /**
     * Movimiento del texto dentro de su zona. Los nombres indican el
     * sentido del viaje: ARRIBA_ABAJO entra por arriba y sale por abajo,
     * IZQUIERDA_DERECHA entra por la izquierda de su zona y sale por la
     * derecha (DERECHA_IZQUIERDA es el marquesina clásico para leer
     * textos largos). REBOTE sube y baja sin salir del todo y PARPADEO
     * alterna visible/oculto (ahí velocidad = fotogramas por fase).
     */
    enum Movimiento {
        FIJO,
        ARRIBA_ABAJO,
        ABAJO_ARRIBA,
        IZQUIERDA_DERECHA,
        DERECHA_IZQUIERDA,
        REBOTE,
        PARPADEO
    }

    /** Configuración inmutable; se crea con {@link Builder}. */
    static final class Config {
        final int anchoPanel;
        final int altoPanel;
        /** Fotogramas de la zona de animación; vacío = sin animación. */
        final List<int[]> fotogramasAnimacion;
        final int anchoZonaAnimacion; // 0 = sin zona, texto a todo el panel
        final int altoZonaAnimacion;  // se centra en vertical y se recorta
        final Lado ladoAnimacion;
        final String texto;
        final int colorTexto;  // 0xRRGGBB
        final int colorFondo;  // 0xRRGGBB
        final Movimiento movimiento;
        /** Puntos por fotograma (en PARPADEO: fotogramas por fase). */
        final int velocidad;
        /** Retardo de cada fotograma en centésimas de segundo. */
        final int retardoCs;
        /** 0 = automático según el movimiento; &gt;0 = ese número exacto. */
        final int numeroFotogramas;
        /** 0 = automático (16, o 32 si el panel tiene 32 de alto); 16 o 32. */
        final int altoTexto;

        private Config(Builder b) {
            anchoPanel = b.anchoPanel;
            altoPanel = b.altoPanel;
            fotogramasAnimacion = b.fotogramasAnimacion;
            anchoZonaAnimacion = b.anchoZonaAnimacion;
            altoZonaAnimacion = b.altoZonaAnimacion;
            ladoAnimacion = b.ladoAnimacion;
            texto = b.texto;
            colorTexto = b.colorTexto & 0xFFFFFF;
            colorFondo = b.colorFondo & 0xFFFFFF;
            movimiento = b.movimiento;
            velocidad = b.velocidad;
            retardoCs = b.retardoCs;
            numeroFotogramas = b.numeroFotogramas;
            altoTexto = b.altoTexto;
        }

        static final class Builder {
            private final int anchoPanel;
            private final int altoPanel;
            private List<int[]> fotogramasAnimacion = new ArrayList<>();
            private int anchoZonaAnimacion = 0;
            private int altoZonaAnimacion = 0;
            private Lado ladoAnimacion = Lado.IZQUIERDA;
            private String texto = "";
            private int colorTexto = 0xFFFFFF;
            private int colorFondo = 0x000000;
            private Movimiento movimiento = Movimiento.FIJO;
            private int velocidad = 1;
            private int retardoCs = 10;
            private int numeroFotogramas = 0;
            private int altoTexto = 0;

            Builder(int anchoPanel, int altoPanel) {
                this.anchoPanel = anchoPanel;
                this.altoPanel = altoPanel;
            }

            /**
             * Zona de animación: fotogramas int[anchoZona*altoZona] en
             * 0xRRGGBB. Se repiten en bucle si el ciclo del texto dura más
             * que la animación. Sin llamar a esto no hay zona y el texto
             * ocupa todo el ancho.
             */
            Builder animacion(List<int[]> fotogramas, int anchoZona,
                              int altoZona) {
                fotogramasAnimacion = fotogramas == null
                        ? new ArrayList<>() : new ArrayList<>(fotogramas);
                anchoZonaAnimacion = anchoZona;
                altoZonaAnimacion = altoZona;
                return this;
            }

            Builder ladoAnimacion(Lado lado) {
                ladoAnimacion = lado;
                return this;
            }

            Builder texto(String texto) {
                this.texto = texto == null ? "" : texto;
                return this;
            }

            Builder colorTexto(int rgb) {
                colorTexto = rgb;
                return this;
            }

            Builder colorFondo(int rgb) {
                colorFondo = rgb;
                return this;
            }

            Builder movimiento(Movimiento movimiento) {
                this.movimiento = movimiento;
                return this;
            }

            Builder velocidad(int puntosPorFotograma) {
                velocidad = puntosPorFotograma;
                return this;
            }

            Builder retardoCs(int centesimas) {
                retardoCs = centesimas;
                return this;
            }

            Builder numeroFotogramas(int numero) {
                numeroFotogramas = numero;
                return this;
            }

            Builder altoTexto(int alto) {
                altoTexto = alto;
                return this;
            }

            Config build() {
                Config config = new Config(this);
                validar(config);
                return config;
            }
        }
    }

    /** Fotogramas compuestos, listos para {@link CodificadorGif}. */
    static final class Composicion {
        final List<int[]> fotogramas; // int[ancho*alto] 0xRRGGBB
        final int[] retardosCs;
        final int ancho;
        final int alto;

        Composicion(List<int[]> fotogramas, int[] retardosCs,
                    int ancho, int alto) {
            this.fotogramas = fotogramas;
            this.retardosCs = retardosCs;
            this.ancho = ancho;
            this.alto = alto;
        }
    }

    /** GIF final y qué se redujo (si algo) para respetar el máximo. */
    static final class Resultado {
        final byte[] gif;
        final int ancho;
        final int alto;
        /** Fotogramas que lleva el GIF final. */
        final int fotogramas;
        /** Fotogramas compuestos antes de reducir. */
        final int fotogramasOriginales;
        /** Colores de la paleta del GIF final. */
        final int colores;
        /** Tope de colores aplicado (256 si no se redujo la paleta). */
        final int maxColores;
        /** 1 = todos los fotogramas; 2 = uno de cada dos, etc. */
        final int saltoFotogramas;
        final boolean reducido;
        /** Explicación en español, lista para mostrar al usuario. */
        final String aviso;

        Resultado(byte[] gif, int ancho, int alto, int fotogramas,
                  int fotogramasOriginales, int colores, int maxColores,
                  int saltoFotogramas, boolean reducido, String aviso) {
            this.gif = gif;
            this.ancho = ancho;
            this.alto = alto;
            this.fotogramas = fotogramas;
            this.fotogramasOriginales = fotogramasOriginales;
            this.colores = colores;
            this.maxColores = maxColores;
            this.saltoFotogramas = saltoFotogramas;
            this.reducido = reducido;
            this.aviso = aviso;
        }
    }

    private CompositorGifTexto() {}

    /**
     * Compone los fotogramas. El número automático es un ciclo completo
     * del texto (en FIJO manda la animación; en PARPADEO se redondea a
     * fases completas sin bajar de la duración de la animación). La
     * animación se repite en bucle dentro del ciclo y puede cortarse al
     * reiniciar si su duración no divide al ciclo; con numeroFotogramas
     * se fuerza otro número (el movimiento se reparte en ese ciclo).
     */
    static Composicion componer(Config config) {
        validar(config);
        int altoTexto = config.altoTexto != 0 ? config.altoTexto
                : (config.altoPanel >= 32 ? 32 : 16);
        MatrizTexto.Resultado texto =
                MatrizTexto.componer(config.texto, altoTexto);
        int anchoZonaTexto = config.anchoPanel - config.anchoZonaAnimacion;
        int xZonaAnimacion = config.ladoAnimacion == Lado.IZQUIERDA
                ? 0 : anchoZonaTexto;
        int xZonaTexto = config.ladoAnimacion == Lado.IZQUIERDA
                ? config.anchoZonaAnimacion : 0;
        int total = numeroFotogramas(config, texto, anchoZonaTexto);

        List<int[]> fotogramas = new ArrayList<>(total);
        int[] retardos = new int[total];
        Arrays.fill(retardos, config.retardoCs);
        for (int i = 0; i < total; i++) {
            int[] fotograma = new int[config.anchoPanel * config.altoPanel];
            Arrays.fill(fotograma, config.colorFondo);
            dibujarAnimacion(config, i, xZonaAnimacion, fotograma);
            dibujarTexto(config, texto, i, total, xZonaTexto, anchoZonaTexto,
                    fotograma);
            fotogramas.add(fotograma);
        }
        return new Composicion(fotogramas, retardos,
                config.anchoPanel, config.altoPanel);
    }

    /** GIF final respetando el límite del panel (256 KB). */
    static Resultado generarGif(Config config) {
        return generarGif(config, MAX_BYTES_DEFECTO);
    }

    /**
     * GIF final de como mucho maxBytes. Si no cabe, se reduce por pasos:
     * primero la paleta (128, 64 colores) y después fotogramas (uno de
     * cada 2, 3, 4… sumando los retardos de los saltados para conservar
     * la duración total) combinando ambas cosas, hasta que quepa. Solo
     * con un máximo imposiblemente pequeño puede devolver el GIF mínimo
     * por encima del límite, y el aviso lo dice claramente.
     */
    static Resultado generarGif(Config config, int maxBytes) {
        if (maxBytes < 1) {
            throw new IllegalArgumentException("maxBytes debe ser positivo");
        }
        Composicion composicion = componer(config);
        int originales = composicion.fotogramas.size();
        // Escalera de reducción: {salto de fotogramas, máximo de colores}.
        List<int[]> intentos = new ArrayList<>(Arrays.asList(
                new int[]{1, 256}, new int[]{1, 128}, new int[]{1, 64},
                new int[]{2, 128}, new int[]{2, 64}, new int[]{2, 32},
                new int[]{3, 64}, new int[]{4, 64}, new int[]{4, 32},
                new int[]{6, 32}, new int[]{8, 32}, new int[]{8, 16},
                new int[]{12, 16}, new int[]{16, 16}));
        for (int salto = 32; salto <= originales; salto *= 2) {
            intentos.add(new int[]{salto, 16});
        }
        intentos.add(new int[]{originales, 16});
        intentos.add(new int[]{originales, 8});
        intentos.add(new int[]{originales, 4});
        intentos.add(new int[]{originales, 2});

        Resultado mejor = null;
        String ultimoIntento = "";
        for (int[] intento : intentos) {
            int salto = Math.min(intento[0], originales);
            int maxColores = intento[1];
            String clave = salto + "/" + maxColores;
            if (clave.equals(ultimoIntento)) {
                continue;
            }
            ultimoIntento = clave;
            List<int[]> fotogramas = new ArrayList<>();
            List<Integer> retardos = new ArrayList<>();
            for (int i = 0; i < originales; i += salto) {
                fotogramas.add(composicion.fotogramas.get(i));
                int suma = 0;
                for (int j = i; j < Math.min(originales, i + salto); j++) {
                    suma += composicion.retardosCs[j];
                }
                retardos.add(Math.min(65535, suma));
            }
            int[] retardosArray = new int[retardos.size()];
            for (int i = 0; i < retardos.size(); i++) {
                retardosArray[i] = retardos.get(i);
            }
            CodificadorGif.Resultado codificado =
                    CodificadorGif.codificarConDetalle(fotogramas,
                            composicion.ancho, composicion.alto,
                            retardosArray, maxColores);
            boolean reducido = salto > 1 || maxColores < 256;
            Resultado resultado = new Resultado(codificado.gif,
                    composicion.ancho, composicion.alto, fotogramas.size(),
                    originales, codificado.coloresPaleta, maxColores, salto,
                    reducido, aviso(codificado.gif.length, maxBytes, originales,
                            fotogramas.size(), salto, maxColores,
                            codificado.coloresPaleta, reducido));
            if (mejor == null || resultado.gif.length < mejor.gif.length) {
                mejor = resultado;
            }
            if (resultado.gif.length <= maxBytes) {
                return resultado;
            }
        }
        // Ni el GIF mínimo cabe: se devuelve ese mínimo con aviso claro.
        return new Resultado(mejor.gif, mejor.ancho, mejor.alto,
                mejor.fotogramas, mejor.fotogramasOriginales, mejor.colores,
                mejor.maxColores, mejor.saltoFotogramas, true,
                "No cabe ni reducido al mínimo: el GIF más pequeño posible"
                        + " ocupa " + kb(mejor.gif.length) + " y el máximo es "
                        + kb(maxBytes) + ". Acorta el texto, baja la velocidad"
                        + " o usa una zona de animación más pequeña.");
    }

    private static String aviso(int bytes, int maxBytes, int originales,
                                int fotogramas, int salto, int maxColores,
                                int colores, boolean reducido) {
        if (!reducido) {
            return "Sin reducción: " + fotogramas + " fotogramas, "
                    + colores + " colores, " + kb(bytes) + ".";
        }
        StringBuilder texto = new StringBuilder("Reducido para caber en ")
                .append(kb(maxBytes)).append(": ");
        if (salto > 1) {
            texto.append("fotogramas ").append(originales).append(" → ")
                    .append(fotogramas).append(" (uno de cada ")
                    .append(salto).append(", retardos sumados)");
        }
        if (maxColores < 256) {
            if (salto > 1) {
                texto.append(" y ");
            }
            texto.append("paleta a ").append(maxColores).append(" colores");
        }
        texto.append(". Tamaño final ").append(kb(bytes)).append('.');
        return texto.toString();
    }

    private static String kb(int bytes) {
        return ((bytes + 512) / 1024) + " KB";
    }

    // ---------- Dibujo ----------

    private static void dibujarAnimacion(Config config, int indice,
                                         int xZona, int[] fotograma) {
        if (config.fotogramasAnimacion.isEmpty()
                || config.anchoZonaAnimacion == 0) {
            return;
        }
        int[] zona = config.fotogramasAnimacion.get(
                indice % config.fotogramasAnimacion.size());
        int yZona = (config.altoPanel - config.altoZonaAnimacion) / 2;
        for (int y = 0; y < config.altoZonaAnimacion; y++) {
            int fila = y + yZona;
            if (fila < 0 || fila >= config.altoPanel) {
                continue;
            }
            for (int x = 0; x < config.anchoZonaAnimacion; x++) {
                int columna = x + xZona;
                if (columna >= 0 && columna < config.anchoPanel) {
                    fotograma[fila * config.anchoPanel + columna] =
                            zona[y * config.anchoZonaAnimacion + x] & 0xFFFFFF;
                }
            }
        }
    }

    private static void dibujarTexto(Config config, MatrizTexto.Resultado texto,
                                     int indice, int total, int xZonaTexto,
                                     int anchoZonaTexto, int[] fotograma) {
        if (texto.ancho == 0 || anchoZonaTexto == 0) {
            return;
        }
        if (config.movimiento == Movimiento.PARPADEO
                && (indice / config.velocidad) % 2 != 0) {
            return; // fase oculta
        }
        int xCentrado = xZonaTexto + (anchoZonaTexto - texto.ancho) / 2;
        int yCentrado = (config.altoPanel - texto.alto) / 2;
        int x = xCentrado;
        int y = yCentrado;
        switch (config.movimiento) {
            case ARRIBA_ABAJO: {
                int recorrido = config.altoPanel + texto.alto;
                y = -texto.alto + desplazamiento(indice, total, recorrido);
                break;
            }
            case ABAJO_ARRIBA: {
                int recorrido = config.altoPanel + texto.alto;
                y = config.altoPanel
                        - desplazamiento(indice, total, recorrido);
                break;
            }
            case IZQUIERDA_DERECHA: {
                int recorrido = anchoZonaTexto + texto.ancho;
                x = xZonaTexto - texto.ancho
                        + desplazamiento(indice, total, recorrido);
                break;
            }
            case DERECHA_IZQUIERDA: {
                int recorrido = anchoZonaTexto + texto.ancho;
                x = xZonaTexto + anchoZonaTexto
                        - desplazamiento(indice, total, recorrido);
                break;
            }
            case REBOTE: {
                int rango = rangoRebote(config, texto);
                int t = desplazamiento(indice, total, 2 * rango);
                int yMin = yCentrado - rango / 2;
                y = t <= rango ? yMin + t : yMin + 2 * rango - t;
                break;
            }
            default:
                break; // FIJO y PARPADEO: centrado
        }
        for (int filaTexto = 0; filaTexto < texto.alto; filaTexto++) {
            int fila = y + filaTexto;
            if (fila < 0 || fila >= config.altoPanel) {
                continue;
            }
            for (int colTexto = 0; colTexto < texto.ancho; colTexto++) {
                int columna = x + colTexto;
                // Recorte duro a la zona de texto: jamás sobre la animación.
                if (columna < xZonaTexto
                        || columna >= xZonaTexto + anchoZonaTexto) {
                    continue;
                }
                if (texto.pixeles[filaTexto][colTexto]) {
                    fotograma[fila * config.anchoPanel + columna] =
                            config.colorTexto;
                }
            }
        }
    }

    /**
     * Avance dentro del ciclo repartido en total fotogramas: así el bucle
     * es continuo aunque la velocidad no divida exacto al recorrido.
     */
    private static int desplazamiento(int indice, int total, int recorrido) {
        return (int) ((long) indice * recorrido / total);
    }

    /**
     * Recorrido vertical del rebote. Si el texto ya ocupa todo el alto
     * (glifo de 16 en panel de 16) rebota saliéndose un cuarto por arriba
     * y por abajo, para que el movimiento se vea; con altoTexto menor que
     * el panel rebota dentro sin salirse.
     */
    private static int rangoRebote(Config config, MatrizTexto.Resultado texto) {
        int rango = config.altoPanel - texto.alto;
        return rango > 0 ? rango : Math.max(2, texto.alto / 2);
    }

    private static int numeroFotogramas(Config config,
                                        MatrizTexto.Resultado texto,
                                        int anchoZonaTexto) {
        if (config.numeroFotogramas > 0) {
            return config.numeroFotogramas;
        }
        int animacion = Math.max(1, config.fotogramasAnimacion.size());
        switch (config.movimiento) {
            case FIJO:
                return animacion;
            case PARPADEO: {
                int ciclo = 2 * config.velocidad;
                return Math.max(ciclo,
                        ((animacion + ciclo - 1) / ciclo) * ciclo);
            }
            case ARRIBA_ABAJO:
            case ABAJO_ARRIBA:
                return Math.max(1, techo(config.altoPanel + texto.alto,
                        config.velocidad));
            case IZQUIERDA_DERECHA:
            case DERECHA_IZQUIERDA:
                return Math.max(1, techo(anchoZonaTexto + texto.ancho,
                        config.velocidad));
            case REBOTE:
                return Math.max(2, techo(2 * rangoRebote(config, texto),
                        config.velocidad));
            default:
                return animacion;
        }
    }

    private static int techo(int dividendo, int divisor) {
        return (dividendo + divisor - 1) / divisor;
    }

    private static void validar(Config config) {
        if (config == null) {
            throw new IllegalArgumentException("Sin configuración");
        }
        if (config.anchoPanel < 1 || config.altoPanel < 1) {
            throw new IllegalArgumentException("Panel inválido: "
                    + config.anchoPanel + "×" + config.altoPanel);
        }
        if (config.anchoZonaAnimacion < 0
                || config.anchoZonaAnimacion > config.anchoPanel) {
            throw new IllegalArgumentException("La zona de animación ("
                    + config.anchoZonaAnimacion + ") no cabe en el panel ("
                    + config.anchoPanel + ")");
        }
        if (config.anchoZonaAnimacion > 0) {
            if (config.altoZonaAnimacion < 1) {
                throw new IllegalArgumentException(
                        "La zona de animación necesita un alto");
            }
            int esperados = config.anchoZonaAnimacion
                    * config.altoZonaAnimacion;
            for (int i = 0; i < config.fotogramasAnimacion.size(); i++) {
                int[] fotograma = config.fotogramasAnimacion.get(i);
                if (fotograma == null || fotograma.length != esperados) {
                    throw new IllegalArgumentException("El fotograma de"
                            + " animación " + i + " no tiene " + esperados
                            + " píxeles (" + config.anchoZonaAnimacion + "×"
                            + config.altoZonaAnimacion + ")");
                }
            }
        }
        if (config.ladoAnimacion == null || config.movimiento == null) {
            throw new IllegalArgumentException(
                    "Falta el lado de la animación o el movimiento");
        }
        if (config.velocidad < 1) {
            throw new IllegalArgumentException(
                    "La velocidad debe ser al menos 1");
        }
        if (config.retardoCs < 1 || config.retardoCs > 65535) {
            throw new IllegalArgumentException(
                    "Retardo fuera de rango: " + config.retardoCs);
        }
        if (config.numeroFotogramas < 0) {
            throw new IllegalArgumentException(
                    "numeroFotogramas no puede ser negativo");
        }
        if (config.altoTexto != 0 && config.altoTexto != 16
                && config.altoTexto != 32) {
            throw new IllegalArgumentException(
                    "altoTexto debe ser 0 (automático), 16 o 32");
        }
    }
}
