package zorvanx.panelled;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Node;

/**
 * GIF + texto: el GIF generado se decodifica con javax.imageio (solo en
 * la JVM de escritorio) y se comprueban dimensiones, fotogramas,
 * retardos y píxeles concretos, no solo que «no explota».
 */
class GifTextoTest {

    // ---------- Decodificador de test ----------

    private static final class Decodificado {
        final List<int[]> fotogramas = new ArrayList<>();
        int[] retardosCs;
        int ancho;
        int alto;
    }

    private static Decodificado decodificar(byte[] gif) throws IOException {
        Iterator<ImageReader> lectores =
                ImageIO.getImageReadersByFormatName("gif");
        assertTrue(lectores.hasNext(), "sin lector GIF en la JVM");
        ImageReader lector = lectores.next();
        lector.setInput(new MemoryCacheImageInputStream(
                new ByteArrayInputStream(gif)));
        Decodificado resultado = new Decodificado();
        int total = lector.getNumImages(true);
        resultado.retardosCs = new int[total];
        for (int i = 0; i < total; i++) {
            BufferedImage imagen = lector.read(i);
            resultado.ancho = imagen.getWidth();
            resultado.alto = imagen.getHeight();
            int[] pixeles = new int[resultado.ancho * resultado.alto];
            for (int y = 0; y < resultado.alto; y++) {
                for (int x = 0; x < resultado.ancho; x++) {
                    pixeles[y * resultado.ancho + x] =
                            imagen.getRGB(x, y) & 0xFFFFFF;
                }
            }
            resultado.fotogramas.add(pixeles);
            resultado.retardosCs[i] = retardoDe(lector.getImageMetadata(i));
        }
        lector.dispose();
        return resultado;
    }

    private static int retardoDe(IIOMetadata metadatos) {
        Node raiz = metadatos.getAsTree("javax_imageio_gif_image_1.0");
        for (Node hijo = raiz.getFirstChild(); hijo != null;
                hijo = hijo.getNextSibling()) {
            if ("GraphicControlExtension".equals(hijo.getNodeName())) {
                return Integer.parseInt(hijo.getAttributes()
                        .getNamedItem("delayTime").getNodeValue());
            }
        }
        return -1;
    }

    // ---------- Ayudas ----------

    private static int[] fotogramaSolido(int ancho, int alto, int rgb) {
        int[] fotograma = new int[ancho * alto];
        java.util.Arrays.fill(fotograma, rgb);
        return fotograma;
    }

    /** Zona de animación de prueba: fondo oscuro y un bloque que se mueve. */
    private static List<int[]> animacionBloque(int ancho, int alto,
                                               int fotogramas) {
        List<int[]> lista = new ArrayList<>();
        for (int f = 0; f < fotogramas; f++) {
            int[] fotograma = fotogramaSolido(ancho, alto, 0x101010);
            int x0 = (f * 4) % (ancho - 4);
            for (int y = 4; y < 12 && y < alto; y++) {
                for (int x = x0; x < x0 + 4; x++) {
                    fotograma[y * ancho + x] = 0xFF0000;
                }
            }
            lista.add(fotograma);
        }
        return lista;
    }

    private static int cuentaColor(int[] fotograma, int rgb) {
        int cuenta = 0;
        for (int pixel : fotograma) {
            if (pixel == rgb) {
                cuenta++;
            }
        }
        return cuenta;
    }

    /** Centro de masas {x, y} de los píxeles de un color; null si no hay. */
    private static double[] centroide(int[] fotograma, int ancho, int rgb) {
        long sumaX = 0, sumaY = 0, cuenta = 0;
        for (int i = 0; i < fotograma.length; i++) {
            if (fotograma[i] == rgb) {
                sumaX += i % ancho;
                sumaY += i / ancho;
                cuenta++;
            }
        }
        if (cuenta == 0) {
            return null;
        }
        return new double[]{(double) sumaX / cuenta, (double) sumaY / cuenta};
    }

    private static CompositorGifTexto.Config.Builder base64() {
        return new CompositorGifTexto.Config.Builder(64, 16)
                .animacion(animacionBloque(32, 16, 3), 32, 16)
                .texto("HI")
                .colorTexto(0xFFFFFF);
    }

    // ---------- CodificadorGif ----------

    @Test
    void gifBasicoExactoConRetardosYBucleInfinito() throws IOException {
        List<int[]> fotogramas = new ArrayList<>();
        int[] primero = fotogramaSolido(32, 16, 0x000000);
        primero[0] = 0xFF0000;
        primero[31] = 0x00FF00;
        primero[15 * 32 + 31] = 0x0000FF;
        fotogramas.add(primero);
        fotogramas.add(fotogramaSolido(32, 16, 0x123456));
        fotogramas.add(fotogramaSolido(32, 16, 0xABCDEF));
        byte[] gif = CodificadorGif.codificar(fotogramas, 32, 16,
                new int[]{5, 10, 20});

        assertEquals("GIF89a", new String(gif, 0, 6,
                java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals(0x3B, gif[gif.length - 1] & 0xFF);
        String comoTexto = new String(gif,
                java.nio.charset.StandardCharsets.ISO_8859_1);
        int netscape = comoTexto.indexOf("NETSCAPE2.0");
        assertTrue(netscape > 0, "falta la extensión de bucle");
        // Tras el nombre: tamaño 3, sub-bloque 1, repeticiones 0 = infinito.
        assertEquals(3, gif[netscape + 11]);
        assertEquals(1, gif[netscape + 12]);
        assertEquals(0, gif[netscape + 13] | gif[netscape + 14]);

        Decodificado decodificado = decodificar(gif);
        assertEquals(32, decodificado.ancho);
        assertEquals(16, decodificado.alto);
        assertEquals(3, decodificado.fotogramas.size());
        assertArrayEquals(new int[]{5, 10, 20}, decodificado.retardosCs);
        for (int f = 0; f < 3; f++) {
            assertArrayEquals(fotogramas.get(f),
                    decodificado.fotogramas.get(f), "fotograma " + f);
        }
    }

    @Test
    void retardosNulosValenDiezCentesimas() throws IOException {
        byte[] gif = CodificadorGif.codificar(
                List.of(fotogramaSolido(16, 16, 0xFF0000)), 16, 16, null);
        assertArrayEquals(new int[]{10}, decodificar(gif).retardosCs);
    }

    @Test
    void lzwConRuidoDecodificaExacto() throws IOException {
        // Ruido con 180 colores: el diccionario LZW crece hasta 12 bits y
        // se llena (código de limpieza), y aun así debe salir exacto.
        Random aleatorio = new Random(42);
        int[] paleta = new int[180];
        for (int i = 0; i < paleta.length; i++) {
            paleta[i] = aleatorio.nextInt(0x1000000);
        }
        List<int[]> fotogramas = new ArrayList<>();
        for (int f = 0; f < 4; f++) {
            int[] fotograma = new int[96 * 16];
            for (int i = 0; i < fotograma.length; i++) {
                fotograma[i] = paleta[aleatorio.nextInt(paleta.length)];
            }
            fotogramas.add(fotograma);
        }
        Decodificado decodificado = decodificar(
                CodificadorGif.codificar(fotogramas, 96, 16, null));
        assertEquals(4, decodificado.fotogramas.size());
        for (int f = 0; f < 4; f++) {
            assertArrayEquals(fotogramas.get(f),
                    decodificado.fotogramas.get(f), "fotograma " + f);
        }
    }

    @Test
    void cuantizacionRespetaElMaximoDeColores() throws IOException {
        Random aleatorio = new Random(7);
        int[] fotograma = new int[128 * 32];
        for (int i = 0; i < fotograma.length; i++) {
            fotograma[i] = aleatorio.nextInt(0x1000000);
        }
        for (int maximo : new int[]{256, 128, 64}) {
            CodificadorGif.Resultado resultado =
                    CodificadorGif.codificarConDetalle(
                            List.of(fotograma), 128, 32, null, maximo);
            assertTrue(resultado.cuantizado);
            assertTrue(resultado.coloresPaleta <= maximo,
                    resultado.coloresPaleta + " > " + maximo);
            Decodificado decodificado = decodificar(resultado.gif);
            Set<Integer> colores = new HashSet<>();
            for (int pixel : decodificado.fotogramas.get(0)) {
                colores.add(pixel);
            }
            assertTrue(colores.size() <= maximo,
                    colores.size() + " colores con máximo " + maximo);
        }
        // Con pocos colores la paleta es exacta y no se cuantiza.
        CodificadorGif.Resultado exacto = CodificadorGif.codificarConDetalle(
                List.of(fotogramaSolido(16, 16, 0xFF8000)), 16, 16, null, 64);
        assertFalse(exacto.cuantizado);
        assertEquals(1, exacto.coloresPaleta);
    }

    @Test
    void codificadorValidaSusEntradas() {
        int[] bueno = fotogramaSolido(16, 16, 0);
        assertThrows(IllegalArgumentException.class, () ->
                CodificadorGif.codificar(List.of(), 16, 16, null));
        assertThrows(IllegalArgumentException.class, () ->
                CodificadorGif.codificar(List.of(new int[10]), 16, 16, null));
        assertThrows(IllegalArgumentException.class, () ->
                CodificadorGif.codificar(List.of(bueno), 16, 16,
                        new int[]{5, 5}));
        assertThrows(IllegalArgumentException.class, () ->
                CodificadorGif.codificar(List.of(bueno), 16, 16, null, 257));
        assertThrows(IllegalArgumentException.class, () ->
                CodificadorGif.codificar(List.of(bueno), 16, 16, null, 1));
    }

    // ---------- Compositor: zonas y lados ----------

    @Test
    void fijoZonaIzquierdaTextoALaDerecha() throws IOException {
        CompositorGifTexto.Config config = base64()
                .movimiento(CompositorGifTexto.Movimiento.FIJO)
                .retardoCs(7)
                .build();
        CompositorGifTexto.Composicion composicion =
                CompositorGifTexto.componer(config);
        assertEquals(3, composicion.fotogramas.size()); // manda la animación
        assertArrayEquals(new int[]{7, 7, 7}, composicion.retardosCs);
        for (int f = 0; f < 3; f++) {
            int[] fotograma = composicion.fotogramas.get(f);
            assertEquals(64 * 16, fotograma.length);
            assertTrue(cuentaColor(fotograma, 0xFF0000) > 0, "bloque animado");
            assertTrue(cuentaColor(fotograma, 0xFFFFFF) > 0, "texto");
            // Ni un píxel de texto en la zona de animación (x < 32) ni
            // del bloque animado en la zona de texto (x >= 32).
            for (int i = 0; i < fotograma.length; i++) {
                if (i % 64 < 32) {
                    assertTrue(fotograma[i] != 0xFFFFFF);
                } else {
                    assertTrue(fotograma[i] != 0xFF0000);
                }
            }
        }
        // El bloque se mueve entre fotogramas y el texto no.
        double[] bloque0 = centroide(composicion.fotogramas.get(0), 64, 0xFF0000);
        double[] bloque1 = centroide(composicion.fotogramas.get(1), 64, 0xFF0000);
        assertTrue(bloque1[0] > bloque0[0]);
        double[] texto0 = centroide(composicion.fotogramas.get(0), 64, 0xFFFFFF);
        double[] texto2 = centroide(composicion.fotogramas.get(2), 64, 0xFFFFFF);
        assertEquals(texto0[0], texto2[0], 0.001);
        assertEquals(texto0[1], texto2[1], 0.001);

        // Y el GIF final decodifica a los mismos píxeles y retardos.
        CompositorGifTexto.Resultado resultado =
                CompositorGifTexto.generarGif(config);
        assertFalse(resultado.reducido);
        assertTrue(resultado.aviso.startsWith("Sin reducción"),
                resultado.aviso);
        Decodificado decodificado = decodificar(resultado.gif);
        assertEquals(64, decodificado.ancho);
        assertEquals(16, decodificado.alto);
        assertEquals(3, decodificado.fotogramas.size());
        assertArrayEquals(new int[]{7, 7, 7}, decodificado.retardosCs);
        assertArrayEquals(composicion.fotogramas.get(1),
                decodificado.fotogramas.get(1));
    }

    @Test
    void zonaALaDerechaTextoALaIzquierda() {
        CompositorGifTexto.Composicion composicion = CompositorGifTexto.componer(
                base64().ladoAnimacion(CompositorGifTexto.Lado.DERECHA)
                        .build());
        int[] fotograma = composicion.fotogramas.get(0);
        double[] bloque = centroide(fotograma, 64, 0xFF0000);
        double[] texto = centroide(fotograma, 64, 0xFFFFFF);
        assertTrue(bloque[0] >= 32, "animación a la derecha: " + bloque[0]);
        assertTrue(texto[0] < 32, "texto a la izquierda: " + texto[0]);
    }

    // ---------- Compositor: movimientos ----------

    @Test
    void arribaAbajoSeMueveEnVerticalDeVerdad() throws IOException {
        CompositorGifTexto.Config config = base64().texto("A")
                .movimiento(CompositorGifTexto.Movimiento.ARRIBA_ABAJO)
                .velocidad(2)
                .build();
        CompositorGifTexto.Composicion composicion =
                CompositorGifTexto.componer(config);
        // Recorrido 16 de panel + 16 de glifo, a 2 por fotograma.
        assertEquals(16, composicion.fotogramas.size());
        double y4 = centroide(composicion.fotogramas.get(4), 64, 0xFFFFFF)[1];
        double y8 = centroide(composicion.fotogramas.get(8), 64, 0xFFFFFF)[1];
        double y12 = centroide(composicion.fotogramas.get(12), 64, 0xFFFFFF)[1];
        assertTrue(y4 < y8 && y8 < y12,
                "el texto baja: " + y4 + " < " + y8 + " < " + y12);
        // En el fotograma central el glifo entero está dentro del panel.
        MatrizTexto.Resultado glifo = MatrizTexto.componer("A", 16);
        int encendidos = 0;
        for (boolean[] fila : glifo.pixeles) {
            for (boolean pixel : fila) {
                if (pixel) {
                    encendidos++;
                }
            }
        }
        assertEquals(encendidos,
                cuentaColor(composicion.fotogramas.get(8), 0xFFFFFF));
        // El GIF decodificado conserva ese fotograma píxel a píxel.
        Decodificado decodificado = decodificar(
                CompositorGifTexto.generarGif(config).gif);
        assertEquals(16, decodificado.fotogramas.size());
        assertArrayEquals(composicion.fotogramas.get(8),
                decodificado.fotogramas.get(8));
    }

    @Test
    void abajoArribaSubeEHorizontalSeDesplazaEnSuZona() {
        CompositorGifTexto.Composicion sube = CompositorGifTexto.componer(
                base64().texto("A")
                        .movimiento(CompositorGifTexto.Movimiento.ABAJO_ARRIBA)
                        .velocidad(2).build());
        double y4 = centroide(sube.fotogramas.get(4), 64, 0xFFFFFF)[1];
        double y12 = centroide(sube.fotogramas.get(12), 64, 0xFFFFFF)[1];
        assertTrue(y4 > y12, "el texto sube: " + y4 + " > " + y12);

        CompositorGifTexto.Composicion horizontal =
                CompositorGifTexto.componer(base64().texto("A")
                        .movimiento(
                                CompositorGifTexto.Movimiento.IZQUIERDA_DERECHA)
                        .velocidad(2).build());
        // Zona de texto 32 + glifo 8, a 2 por fotograma.
        assertEquals(20, horizontal.fotogramas.size());
        double x5 = centroide(horizontal.fotogramas.get(5), 64, 0xFFFFFF)[0];
        double x15 = centroide(horizontal.fotogramas.get(15), 64, 0xFFFFFF)[0];
        assertTrue(x5 >= 32 && x15 > x5,
                "se desplaza a la derecha en su zona: " + x5 + " → " + x15);

        CompositorGifTexto.Composicion marquesina =
                CompositorGifTexto.componer(base64().texto("A")
                        .movimiento(
                                CompositorGifTexto.Movimiento.DERECHA_IZQUIERDA)
                        .velocidad(2).build());
        double mx5 = centroide(marquesina.fotogramas.get(5), 64, 0xFFFFFF)[0];
        double mx15 = centroide(marquesina.fotogramas.get(15), 64, 0xFFFFFF)[0];
        assertTrue(mx15 < mx5, "marquesina a la izquierda");
    }

    @Test
    void reboteYParpadeo() {
        CompositorGifTexto.Composicion rebote = CompositorGifTexto.componer(
                base64().texto("A")
                        .movimiento(CompositorGifTexto.Movimiento.REBOTE)
                        .velocidad(1).build());
        assertEquals(16, rebote.fotogramas.size());
        double y0 = centroide(rebote.fotogramas.get(0), 64, 0xFFFFFF)[1];
        double y4 = centroide(rebote.fotogramas.get(4), 64, 0xFFFFFF)[1];
        double y8 = centroide(rebote.fotogramas.get(8), 64, 0xFFFFFF)[1];
        double y12 = centroide(rebote.fotogramas.get(12), 64, 0xFFFFFF)[1];
        assertTrue(y0 < y4 && y4 < y8, "baja rebotando");
        assertEquals(y4, y12, 0.001); // y vuelve a subir

        CompositorGifTexto.Composicion parpadeo = CompositorGifTexto.componer(
                new CompositorGifTexto.Config.Builder(64, 16)
                        .animacion(animacionBloque(32, 16, 1), 32, 16)
                        .texto("HI").colorTexto(0xFFFFFF)
                        .movimiento(CompositorGifTexto.Movimiento.PARPADEO)
                        .velocidad(3).build());
        assertEquals(6, parpadeo.fotogramas.size()); // 3 visible + 3 oculto
        assertTrue(cuentaColor(parpadeo.fotogramas.get(0), 0xFFFFFF) > 0);
        assertEquals(0, cuentaColor(parpadeo.fotogramas.get(3), 0xFFFFFF));
        // La animación sigue presente en la fase oculta.
        assertTrue(cuentaColor(parpadeo.fotogramas.get(3), 0xFF0000) > 0);
    }

    // ---------- Límite de tamaño ----------

    @Test
    void limiteDeTamanoSeRespetaReduciendoSolo() throws IOException {
        // Zona de ruido de colores (incompresible) en un panel 128×32.
        Random aleatorio = new Random(99);
        List<int[]> ruido = new ArrayList<>();
        for (int f = 0; f < 40; f++) {
            int[] fotograma = new int[64 * 32];
            for (int i = 0; i < fotograma.length; i++) {
                fotograma[i] = aleatorio.nextInt(0x1000000);
            }
            ruido.add(fotograma);
        }
        CompositorGifTexto.Config config =
                new CompositorGifTexto.Config.Builder(128, 32)
                        .animacion(ruido, 64, 32)
                        .texto("TAXI").colorTexto(0x00FF00)
                        .movimiento(CompositorGifTexto.Movimiento.FIJO)
                        .retardoCs(10)
                        .build();
        int maximo = 24 * 1024;
        CompositorGifTexto.Resultado resultado =
                CompositorGifTexto.generarGif(config, maximo);
        assertTrue(resultado.gif.length <= maximo,
                resultado.gif.length + " > " + maximo);
        assertTrue(resultado.reducido);
        assertEquals(40, resultado.fotogramasOriginales);
        assertTrue(resultado.fotogramas < 40 || resultado.maxColores < 256);
        assertTrue(resultado.aviso.startsWith("Reducido"), resultado.aviso);
        // La duración total se conserva sumando retardos de los saltados.
        Decodificado decodificado = decodificar(resultado.gif);
        assertEquals(resultado.fotogramas, decodificado.fotogramas.size());
        int duracion = 0;
        for (int retardo : decodificado.retardosCs) {
            duracion += retardo;
        }
        assertEquals(40 * 10, duracion);
        // Con el límite normal del panel también cabe.
        assertTrue(CompositorGifTexto.generarGif(config).gif.length
                <= CompositorGifTexto.MAX_BYTES_DEFECTO);
    }

    @Test
    void maximoImposibleSeAvisaSinMentir() {
        CompositorGifTexto.Resultado resultado =
                CompositorGifTexto.generarGif(base64().build(), 40);
        assertTrue(resultado.gif.length > 40);
        assertTrue(resultado.reducido);
        assertTrue(resultado.aviso.contains("No cabe"), resultado.aviso);
    }

    // ---------- Casos borde ----------

    @Test
    void textoLargoNoInvadeLaAnimacionYCabe() {
        StringBuilder largo = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            largo.append('A');
        }
        CompositorGifTexto.Config config = base64().texto(largo.toString())
                .movimiento(CompositorGifTexto.Movimiento.IZQUIERDA_DERECHA)
                .velocidad(4).build();
        CompositorGifTexto.Composicion composicion =
                CompositorGifTexto.componer(config);
        assertEquals(128, composicion.fotogramas.size()); // (32+480)/4
        for (int[] fotograma : composicion.fotogramas) {
            for (int i = 0; i < fotograma.length; i++) {
                if (i % 64 < 32) {
                    assertTrue(fotograma[i] != 0xFFFFFF,
                            "texto sobre la animación");
                }
            }
        }
        assertTrue(CompositorGifTexto.generarGif(config).gif.length
                <= CompositorGifTexto.MAX_BYTES_DEFECTO);
    }

    @Test
    void zonaAnchaUnSoloFotogramaYSinZona() {
        // Zona de 48 en panel de 64: quedan 16 para el texto, «HI» justo.
        CompositorGifTexto.Composicion ancha = CompositorGifTexto.componer(
                new CompositorGifTexto.Config.Builder(64, 16)
                        .animacion(animacionBloque(48, 16, 1), 48, 16)
                        .texto("HI").colorTexto(0xFFFFFF).build());
        assertEquals(1, ancha.fotogramas.size()); // un solo fotograma
        assertTrue(cuentaColor(ancha.fotogramas.get(0), 0xFFFFFF) > 0);
        assertTrue(centroide(ancha.fotogramas.get(0), 64, 0xFFFFFF)[0] >= 48);

        // Sin zona: el texto ocupa todo el panel, centrado.
        CompositorGifTexto.Composicion sinZona = CompositorGifTexto.componer(
                new CompositorGifTexto.Config.Builder(64, 16)
                        .texto("HI").colorTexto(0xFFFFFF)
                        .numeroFotogramas(2).build());
        assertEquals(2, sinZona.fotogramas.size());
        double x = centroide(sinZona.fotogramas.get(0), 64, 0xFFFFFF)[0];
        assertTrue(x > 24 && x < 40, "centrado en el panel: " + x);

        // Texto vacío: solo la animación, sin romperse.
        CompositorGifTexto.Composicion vacio = CompositorGifTexto.componer(
                base64().texto("").build());
        assertEquals(3, vacio.fotogramas.size());
        assertEquals(0, cuentaColor(vacio.fotogramas.get(0), 0xFFFFFF));
        assertTrue(cuentaColor(vacio.fotogramas.get(0), 0xFF0000) > 0);
    }

    @Test
    void tamanosDePanelHabituales() throws IOException {
        int[][] paneles = {{64, 16}, {96, 16}, {128, 16}, {128, 32}};
        for (int[] panel : paneles) {
            CompositorGifTexto.Config config =
                    new CompositorGifTexto.Config.Builder(panel[0], panel[1])
                            .animacion(animacionBloque(32, panel[1], 2),
                                    32, panel[1])
                            .texto("HOLA").colorTexto(0xFFFF00)
                            .movimiento(
                                    CompositorGifTexto.Movimiento.ARRIBA_ABAJO)
                            .velocidad(2).build();
            CompositorGifTexto.Resultado resultado =
                    CompositorGifTexto.generarGif(config);
            Decodificado decodificado = decodificar(resultado.gif);
            assertEquals(panel[0], decodificado.ancho);
            assertEquals(panel[1], decodificado.alto);
            assertEquals(resultado.fotogramas,
                    decodificado.fotogramas.size());
            assertTrue(resultado.gif.length
                    <= CompositorGifTexto.MAX_BYTES_DEFECTO);
            // En 128×32 el glifo automático es el de 32 de alto.
            if (panel[1] == 32) {
                assertEquals(32, decodificado.fotogramas.size());
            }
        }
    }

    @Test
    void compositorValidaSusEntradas() {
        assertThrows(IllegalArgumentException.class, () ->
                new CompositorGifTexto.Config.Builder(64, 16)
                        .animacion(animacionBloque(32, 16, 1), 80, 16)
                        .build());
        assertThrows(IllegalArgumentException.class, () ->
                new CompositorGifTexto.Config.Builder(64, 16)
                        .animacion(List.of(new int[10]), 32, 16).build());
        assertThrows(IllegalArgumentException.class, () ->
                base64().velocidad(0).build());
        assertThrows(IllegalArgumentException.class, () ->
                base64().retardoCs(0).build());
        assertThrows(IllegalArgumentException.class, () ->
                base64().altoTexto(24).build());
        assertThrows(IllegalArgumentException.class, () ->
                CompositorGifTexto.generarGif(base64().build(), 0));
    }
}
