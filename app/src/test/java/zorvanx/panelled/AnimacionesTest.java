package zorvanx.panelled;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Biblioteca de animaciones y plantillas para el carro. */
class AnimacionesTest {

    private static int encendidos(int[] fotograma) {
        int cuenta = 0;
        for (int px : fotograma) {
            if (px != 0) {
                cuenta++;
            }
        }
        return cuenta;
    }

    @Test
    void hayAlMenosDoceConIdsUnicosYNombre() {
        assertTrue(Animaciones.TODAS.length >= 12);
        Set<String> ids = new HashSet<>();
        for (Animaciones.Animacion a : Animaciones.TODAS) {
            assertTrue(ids.add(a.id), "id repetido: " + a.id);
            assertFalse(a.nombre.isBlank(), a.id);
            assertTrue(a.fotogramas >= 4 && a.fotogramas <= 10, a.id);
            assertTrue(a.retardoMs >= 60 && a.retardoMs <= 400, a.id);
            assertEquals(a, Animaciones.porId(a.id));
            assertEquals(a.retardoMs, Animaciones.retardoMs(a.id));
        }
        assertEquals(Animaciones.TODAS.length, Animaciones.lista().size());
        assertNull(Animaciones.porId("no-existe"));
        assertNull(Animaciones.porId(null));
    }

    @Test
    void fotogramasDelTamanoPedidoYConLuz() {
        int[][] tamanos = {{16, 16}, {32, 16}, {32, 32}, {64, 16},
                {128, 32}, {16, 32}, {8, 8}};
        for (Animaciones.Animacion a : Animaciones.TODAS) {
            for (int[] t : tamanos) {
                int[][] fotogramas = Animaciones.fotogramas(a.id, t[0], t[1]);
                assertEquals(a.fotogramas, fotogramas.length, a.id);
                for (int[] f : fotogramas) {
                    assertEquals(t[0] * t[1], f.length,
                            a.id + " en " + t[0] + "x" + t[1]);
                    assertTrue(encendidos(f) > 0,
                            a.id + " apagado en " + t[0] + "x" + t[1]);
                    for (int px : f) {
                        assertEquals(px, px & 0xFFFFFF, a.id);
                    }
                }
            }
        }
    }

    @Test
    void a16DeAltoSeLeeConSuficientesPuntos() {
        // En la zona típica del panel (32x16) ningún fotograma puede ser
        // un puñado de puntos: la forma tiene que leerse de lejos.
        for (Animaciones.Animacion a : Animaciones.TODAS) {
            for (int[] f : Animaciones.fotogramas(a.id, 32, 16)) {
                assertTrue(encendidos(f) >= 20,
                        a.id + " solo enciende " + encendidos(f));
            }
            for (int[] f : Animaciones.fotogramas(a.id, 16, 16)) {
                assertTrue(encendidos(f) >= 12,
                        a.id + " en 16x16 solo enciende " + encendidos(f));
            }
        }
    }

    @Test
    void cambianEntreFotogramas() {
        for (Animaciones.Animacion a : Animaciones.TODAS) {
            int[][] fotogramas = Animaciones.fotogramas(a.id, 32, 16);
            Set<String> distintos = new HashSet<>();
            for (int[] f : fotogramas) {
                distintos.add(Arrays.toString(f));
            }
            assertTrue(distintos.size() >= 3,
                    a.id + " casi no se mueve: " + distintos.size());
            boolean algunCambioSeguido = false;
            for (int i = 1; i < fotogramas.length; i++) {
                if (!Arrays.equals(fotogramas[i - 1], fotogramas[i])) {
                    algunCambioSeguido = true;
                }
            }
            assertTrue(algunCambioSeguido, a.id);
        }
    }

    @Test
    void deterministasYSinCompartirMemoria() {
        int[][] uno = Animaciones.fotogramas("taxi", 32, 16);
        int[][] dos = Animaciones.fotogramas("taxi", 32, 16);
        for (int i = 0; i < uno.length; i++) {
            assertArrayEquals(uno[i], dos[i]);
        }
        uno[0][0] = 0x123456;
        assertFalse(Animaciones.fotogramas("taxi", 32, 16)[0][0] == 0x123456);
    }

    @Test
    void idYTamanoInvalidos() {
        assertThrows(IllegalArgumentException.class,
                () -> Animaciones.fotogramas("no-existe", 16, 16));
        assertThrows(IllegalArgumentException.class,
                () -> Animaciones.fotogramas(null, 16, 16));
        assertThrows(IllegalArgumentException.class,
                () -> Animaciones.fotogramas("taxi", 0, 16));
        assertThrows(IllegalArgumentException.class,
                () -> Animaciones.fotogramas("taxi", 32, -1));
        assertThrows(IllegalArgumentException.class,
                () -> Animaciones.retardoMs("no-existe"));
    }

    @Test
    void plantillasValidasYConAnimacionExistente() {
        assertTrue(Plantillas.TODAS.length >= 10);
        Set<String> ids = new HashSet<>();
        for (Plantillas.Plantilla p : Plantillas.TODAS) {
            assertTrue(ids.add(p.id), "id repetido: " + p.id);
            assertFalse(p.nombre.isBlank(), p.id);
            assertFalse(p.texto.isBlank(), p.id);
            // Corto para leerse en el carro y dentro del límite de mensajes.
            assertTrue(p.texto.length() <= Mensajes.MAX_CARACTERES, p.texto);
            assertNotNull(Animaciones.porId(p.animacionId),
                    p.id + " -> " + p.animacionId);
            assertTrue(p.colorTexto != 0, p.id);
            assertEquals(p.colorTexto, p.colorTexto & 0xFFFFFF, p.id);
            assertNotNull(p.movimiento, p.id);
            assertEquals(p, Plantillas.porId(p.id));
        }
        assertNull(Plantillas.porId("no-existe"));
        assertNull(Plantillas.porId(null));
    }

    @Test
    void movimientosLlevanElEfectoDeProtocolo() {
        assertEquals(Protocolo.EFECTO_FIJO,
                Plantillas.Movimiento.FIJO.efecto);
        assertEquals(Protocolo.EFECTO_IZQUIERDA,
                Plantillas.Movimiento.IZQUIERDA.efecto);
        assertEquals(Protocolo.EFECTO_PARPADEO,
                Plantillas.Movimiento.PARPADEO.efecto);
        for (Plantillas.Movimiento m : Plantillas.Movimiento.values()) {
            assertFalse(m.nombre.isBlank());
        }
    }

    @Test
    void plantillasClasicasDelCarro() {
        // Las que pide cualquier conductor tienen que estar.
        for (String id : new String[]{"disponible", "ocupado", "taxi-libre",
                "precaucion", "nino-a-bordo", "gracias"}) {
            assertNotNull(Plantillas.porId(id), id);
        }
        assertEquals("DISPONIBLE", Plantillas.porId("disponible").texto);
        assertEquals("OCUPADO", Plantillas.porId("ocupado").texto);
        assertEquals("taxi", Plantillas.porId("taxi-libre").animacionId);
    }
}
