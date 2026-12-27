package zorvanx.panelled;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lista en bucle, rejilla de dibujo y conversión de imagen (1.3). */
class NuevasFuncionesTest {

    // ---------- Lista de reproducción ----------

    @Test
    void listaGuardaOrdenYRecupera() {
        ListaReproduccion lista = new ListaReproduccion();
        lista.alternar(3);
        lista.alternar(1);
        lista.alternar(5);
        assertEquals("3,1,5", lista.aTexto());
        ListaReproduccion cargada = ListaReproduccion.desdeTexto("3,1,5", 6);
        assertEquals(3, cargada.total());
        assertEquals(2, cargada.posicionDe(1));
        assertFalse(cargada.contiene(2));
    }

    @Test
    void listaDesmarcarQuitaYCorruptosSeIgnoran() {
        ListaReproduccion lista = ListaReproduccion.desdeTexto("2,x,99,2,4", 999);
        assertEquals("2,4", lista.aTexto());
        assertEquals(ListaReproduccion.SEGUNDOS_MAX, lista.segundos());
        lista.alternar(2);
        assertEquals("4", lista.aTexto());
    }

    @Test
    void listaBuclePausaYParada() {
        ListaReproduccion lista = ListaReproduccion.desdeTexto("2,4", 5);
        assertEquals(-1, lista.actual());
        assertEquals(2, lista.iniciar());
        assertEquals(4, lista.siguiente());
        assertEquals(2, lista.siguiente()); // vuelve al principio
        lista.pausar();
        assertTrue(lista.pausada());
        assertEquals(2, lista.actual());
        lista.seguir();
        assertFalse(lista.pausada());
        lista.parar();
        assertFalse(lista.sonando());
        assertEquals(-1, lista.siguiente());
    }

    @Test
    void listaVaciaNoArranca() {
        ListaReproduccion lista = new ListaReproduccion();
        assertEquals(-1, lista.iniciar());
        assertFalse(lista.sonando());
    }

    // ---------- Dibujo ----------

    @Test
    void dibujoPintarRellenarDeshacer() {
        Dibujo d = new Dibujo(8, 4);
        d.guardarEnHistoria();
        d.trazo(0, 0, 7, 0, 0xFF0000);
        assertEquals(0xFF0000, d.colorEn(4, 0));
        d.guardarEnHistoria();
        d.rellenar(0, 3, 0x00FF00);
        assertEquals(0x00FF00, d.colorEn(7, 3));
        assertEquals(0xFF0000, d.colorEn(7, 0)); // la línea no se rellena
        assertTrue(d.deshacer());
        assertEquals(0, d.colorEn(7, 3));
        assertTrue(d.deshacer());
        assertTrue(d.vacio());
        assertFalse(d.deshacer());
    }

    @Test
    void dibujoSerializaYRedimensiona() {
        Dibujo d = new Dibujo(4, 2);
        d.pintar(3, 1, 0x123456);
        Dibujo cargado = Dibujo.desdeTexto(d.aTexto(), 64, 16);
        assertEquals(4, cargado.ancho());
        assertEquals(0x123456, cargado.colorEn(3, 1));
        cargado.redimensionar(2, 2);
        assertEquals(0, cargado.colorEn(3, 1)); // fuera: apagado
        Dibujo corrupto = Dibujo.desdeTexto("basura", 64, 16);
        assertEquals(64, corrupto.ancho());
    }

    // ---------- Imagen ----------

    @Test
    void imagenRecortaYRealza() {
        // Foto 4x4: mitad izquierda roja, mitad derecha negra.
        int[] foto = new int[16];
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                foto[y * 4 + x] = x < 2 ? 0xFFFF0000 : 0xFF000000;
            }
        }
        int[] panel = ImagenPanel.convertir(foto, 4, 4, 4, 2);
        assertEquals(8, panel.length);
        // Proporción panel 2:1 sobre foto 1:1: recorta alto, rojo a la izq.
        assertEquals(0xFF0000, panel[0]);
        assertEquals(0, panel[3]);
    }

    @Test
    void imagenCasiNegroSeApagaYMedioSube() {
        assertEquals(0, ImagenPanel.realzar(10));
        assertTrue(ImagenPanel.realzar(128) > 128);
        assertEquals(255, ImagenPanel.realzar(255));
    }

    @Test
    void detectaGif() {
        assertTrue(ImagenPanel.esGif(new byte[]{'G', 'I', 'F', '8', '9', 'a', 1}));
        assertFalse(ImagenPanel.esGif(new byte[]{(byte) 0x89, 'P', 'N', 'G'}));
        assertFalse(ImagenPanel.esGif(null));
    }

    @Test
    void marcoImagenCoincideConProtocolo() {
        // PNG mínimo inventado: el marco debe llevar tipo 02 y CRC del archivo.
        byte[] png = new byte[]{1, 2, 3, 4, 5};
        java.util.List<byte[]> ventanas = Protocolo.codificarImagen(png, false, 0);
        assertEquals(1, ventanas.size());
        byte[] marco = ventanas.get(0);
        assertEquals(0x02, marco[2]);
        assertEquals(0x00, marco[3]);
        assertEquals(5, marco[5] & 0xFF); // longitud LE
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(png);
        long crcMarco = (marco[9] & 0xFFL) | ((marco[10] & 0xFFL) << 8)
                | ((marco[11] & 0xFFL) << 16) | ((marco[12] & 0xFFL) << 24);
        assertEquals(crc.getValue(), crcMarco);
        // GIF: tipo 03 y marca 02 antes de la ranura.
        byte[] marcoGif = Protocolo.codificarImagen(png, true, 0).get(0);
        assertEquals(0x03, marcoGif[2]);
        assertEquals(0x02, marcoGif[13]);
    }
}
