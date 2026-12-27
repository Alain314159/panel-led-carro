package zorvanx.panelled;

import org.junit.jupiter.api.Test;

import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Efectos de texto 3 (arriba) y 4 (abajo), verificados contra
 * referencias/pypixelcolor sin inventar códigos:
 *
 *  - commands/send_text/models.py, TextAnimation: 0 STATIC, 1 SCROLL_LEFT,
 *    2 SCROLL_RIGHT, 3 SCROLL_UP, 4 SCROLL_DOWN, 5 BLINK, 6 FADE,
 *    7 SNOWFLAKE, 8 LASER. parse_animation rechaza cualquier otro valor
 *    (p. ej. 9 o 99): no hay más efectos nativos verificables.
 *  - commands/send_text/__init__.py: el efecto va tal cual en
 *    build_text_properties (byte 3 de las propiedades) y la carga es
 *    [nº caracteres][propiedades][caracteres], así que en el paquete
 *    completo el efecto es el byte 19 (15 de marco + 1 + 3). El único
 *    tratamiento especial es SCROLL_RIGHT (2), que invierte el orden de
 *    los caracteres (rtl); 3 y 4 no invierten nada.
 *  - Ojo: send_text lanza ValueError con 3/4 si el dispositivo no es
 *    32x32 ("not supported ... on non-32x32 devices"). En un panel
 *    64x16 como el habitual no deben ofrecerse; solo en 32x32.
 *
 * Vector: el paquete de "HOLA" efecto 1 ya está verificado byte a byte
 * contra pypixelcolor en ProtocoloTest. Con efecto 3 o 4 el paquete es
 * idéntico salvo el byte 19 (el efecto) y los bytes 9..12 (CRC32 LE de
 * la carga, que cambia porque la carga lleva el efecto). Estos tests
 * comprueban exactamente eso, byte a byte.
 *
 * Para integrarlos en Protocolo (no hecho aquí para no tocar archivos
 * de otros frentes):
 *     static final int EFECTO_ARRIBA = 3; // solo paneles 32x32
 *     static final int EFECTO_ABAJO = 4;  // solo paneles 32x32
 * y en la interfaz ofrecerlos solo si ancho == 32 && alto == 32.
 */
class EfectosTextoTest {

    // Vector pypixelcolor de ProtocoloTest: "HOLA", efecto 1, vel. 80,
    // rojo, alto 16, ranura 0.
    private static final String HOLA_IZQUIERDA =
            "6d000001005e000000437d10ff000004000101015000ff000000000000"
            + "00ff000000000000424242427e4242424242000000ff000000000000"
            + "3c42424242424242423c000000ff0000000000000202020202020202"
            + "027e000000ff00000000000018242442427e424242420000";

    @Test
    void efectoArribaEsElByte19YNadaMas() {
        comprobarEfectoVertical(3);
    }

    @Test
    void efectoAbajoEsElByte19YNadaMas() {
        comprobarEfectoVertical(4);
    }

    private void comprobarEfectoVertical(int efecto) {
        byte[] base = Protocolo.codificarTexto(
                "HOLA", Protocolo.EFECTO_IZQUIERDA, 80, 0xFF0000, 16, 0).paquete;
        assertEquals(HOLA_IZQUIERDA, Protocolo.aHex(base));

        byte[] paquete = Protocolo.codificarTexto(
                "HOLA", efecto, 80, 0xFF0000, 16, 0).paquete;
        assertEquals(base.length, paquete.length);
        assertEquals(efecto, paquete[19] & 0xFF);
        for (int i = 0; i < paquete.length; i++) {
            if (i == 19 || (i >= 9 && i <= 12)) {
                continue; // efecto y CRC: lo único que cambia
            }
            assertEquals(base[i], paquete[i], "byte " + i);
        }
        // El CRC del marco es el CRC32 de la carga (desde el byte 15).
        CRC32 crc = new CRC32();
        crc.update(paquete, 15, paquete.length - 15);
        long crcMarco = (paquete[9] & 0xFFL) | ((paquete[10] & 0xFFL) << 8)
                | ((paquete[11] & 0xFFL) << 16) | ((paquete[12] & 0xFFL) << 24);
        assertEquals(crc.getValue(), crcMarco);
        // Y difiere del de efecto 1: la carga no es la misma.
        assertTrue(crcMarco != 0xFF107D43L);
    }
}
