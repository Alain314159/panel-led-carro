package zorvanx.panelled;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * La vista previa debe pintar los mismos puntos que se envían: estos
 * casos fijan el formato de los glifos de Fuente (filas de arriba abajo,
 * bit menos significativo = píxel de la izquierda).
 */
class MatrizTextoTest {

    /** Fila como texto, p. ej. ".#....#."; solo para leer los casos. */
    private static String fila(boolean[][] pixeles, int y) {
        StringBuilder sb = new StringBuilder();
        for (boolean encendido : pixeles[y]) {
            sb.append(encendido ? '#' : '.');
        }
        return sb.toString();
    }

    @Test
    void holaOcupaCuatroCeldasDeOcho() {
        MatrizTexto.Resultado r = MatrizTexto.componer("HOLA", 16);
        assertEquals(32, r.ancho); // 4 caracteres × 8 puntos
        assertEquals(16, r.alto);
        assertEquals(0, r.sustituidos);
        assertEquals(".#....#.", fila(r.pixeles, 4).substring(0, 8)); // H
        assertEquals(".######.", fila(r.pixeles, 8).substring(0, 8)); // travesaño
        assertTrue(r.pixeles[4][11]);  // parte alta de la O
        assertFalse(r.pixeles[0][0]);  // filas libres arriba
    }

    @Test
    void acentosYEnieExistenConSuTilde() {
        MatrizTexto.Resultado r = MatrizTexto.componer("¡Niño, camión!", 16);
        assertEquals(0, r.sustituidos);
        assertEquals(112, r.ancho); // 14 caracteres × 8
        // La tilde de la ñ (cuarto carácter, columnas 24-31) va en la fila 2.
        assertTrue(r.pixeles[2][26]);
        assertTrue(r.pixeles[2][27]);
        // Y el acento de la ó (columnas 88-95) también.
        assertTrue(r.pixeles[2][92]);
        assertTrue(r.pixeles[2][93]);
    }

    @Test
    void textoMasAnchoQueElPanelSeRecortaPorVentana() {
        MatrizTexto.Resultado r = MatrizTexto.componer("TAXI LIBRE", 16);
        assertEquals(80, r.ancho); // no cabe en 64: tendrá que desplazarse
        boolean[][] principio = MatrizTexto.ventana(r, 64, 16, 0);
        assertEquals(16, principio.length);
        assertEquals(64, principio[0].length);
        assertEquals(fila(r.pixeles, 13).substring(0, 64), fila(principio, 13));
        // Desplazado 16 columnas a la izquierda se ve el final del texto.
        boolean[][] finalTexto = MatrizTexto.ventana(r, 64, 16, -16);
        assertEquals(fila(r.pixeles, 13).substring(16, 80), fila(finalTexto, 13));
        // La estrella ocupa doble celda; el resto, una.
        assertEquals(24, MatrizTexto.componer("★A", 16).ancho);
    }

    @Test
    void caracterDesconocidoSaleComoInterrogacion() {
        // El emoji son 2 unidades UTF-16: 2 sustituciones, como en Protocolo.
        MatrizTexto.Resultado r = MatrizTexto.componer("HOLA\uD83D\uDE00", 16);
        assertEquals(2, r.sustituidos);
        assertEquals(48, r.ancho); // 6 celdas de 8
        MatrizTexto.Resultado interrogacion = MatrizTexto.componer("?", 16);
        for (int y = 0; y < 16; y++) {
            assertEquals(fila(interrogacion.pixeles, y),
                    fila(r.pixeles, y).substring(32, 40));
        }
        // El euro sí está en la fuente.
        assertEquals(0, MatrizTexto.componer("5€", 16).sustituidos);
    }

    @Test
    void alto32YCentradoEnPanelMasAlto() {
        MatrizTexto.Resultado r = MatrizTexto.componer("A", 32);
        assertEquals(16, r.ancho); // celda de 16 con alto 32
        assertEquals(32, r.alto);
        assertEquals("......####......", fila(r.pixeles, 8));
        // Centrada en 128×32 empieza en la columna 56.
        boolean[][] v = MatrizTexto.ventana(r, 128, 32,
                MatrizTexto.xCentrado(r, 128));
        assertTrue(v[8][62]);
        assertFalse(v[8][56]);
        // Glifos de 16 en un panel de alto 20: 2 filas libres arriba.
        MatrizTexto.Resultado h = MatrizTexto.componer("H", 16);
        boolean[][] v20 = MatrizTexto.ventana(h, 64, 20, 0);
        assertFalse(v20[1][1]);
        assertTrue(v20[6][1]); // fila 4 del glifo + 2 de centrado
    }
}
