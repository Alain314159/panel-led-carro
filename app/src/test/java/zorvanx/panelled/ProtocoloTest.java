package zorvanx.panelled;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Vectores esperados generados ejecutando pypixelcolor (MIT) en Python,
 * sin BLE, el 2026-12-24. Ejemplo:
 *   send_text("HOLA", animation="scroll_left", speed=80,
 *             color="ff0000", char_height=16, save_slot=0)
 * Los paquetes de esta app deben coincidir byte a byte.
 */
class ProtocoloTest {

    @Test
    void textoHolaRojoDesplazando() {
        Protocolo.TextoCodificado r = Protocolo.codificarTexto(
                "HOLA", Protocolo.EFECTO_IZQUIERDA, 80, 0xFF0000, 16, 0);
        assertEquals(0, r.sustituidos);
        assertEquals(
                "6d000001005e000000437d10ff000004000101015000ff000000000000"
                + "00ff000000000000424242427e4242424242000000ff000000000000"
                + "3c42424242424242423c000000ff0000000000000202020202020202"
                + "027e000000ff00000000000018242442427e424242420000",
                Protocolo.aHex(r.paquete));
    }

    @Test
    void textoTaxiVerdeFijo() {
        Protocolo.TextoCodificado r = Protocolo.codificarTexto(
                "TAXI", Protocolo.EFECTO_FIJO, 50, 0x00FF00, 16, 0);
        assertEquals(
                "6d000001005e000000efac2eb300000400010100320000ff0000000000"
                + "0000ff0000000000fe10101010101010101000000000ff0000000000"
                + "18242442427e4242424200000000ff00000000004242242418182424"
                + "424200000000ff00000000007c10101010101010107c0000",
                Protocolo.aHex(r.paquete));
    }

    @Test
    void textoGuardandoEnRanura3() {
        Protocolo.TextoCodificado r = Protocolo.codificarTexto(
                "HOLA", Protocolo.EFECTO_IZQUIERDA, 80, 0xFF0000, 16, 3);
        assertEquals(
                "6d000001005e000000437d10ff000304000101015000ff000000000000"
                + "00ff000000000000424242427e4242424242000000ff000000000000"
                + "3c42424242424242423c000000ff0000000000000202020202020202"
                + "027e000000ff00000000000018242442427e424242420000",
                Protocolo.aHex(r.paquete));
    }

    @Test
    void comandosCortos() {
        assertEquals("050004803c", Protocolo.aHex(Protocolo.brillo(60)));
        assertEquals("0500070101", Protocolo.aHex(Protocolo.encendido(true)));
        assertEquals("0500070100", Protocolo.aHex(Protocolo.encendido(false)));
        assertEquals("07000880010003", Protocolo.aHex(Protocolo.mostrarRanura(3)));
        assertEquals("08000180080a0f00", Protocolo.aHex(Protocolo.pedirInfo(8, 10, 15)));
    }

    @Test
    void interpretarInfo() {
        // tipo 132 = 96x16, tipo 131 = 64x16, tipo 134 = 128x32
        assertArrayEquals(new int[]{96, 16, 132},
                Protocolo.interpretarInfo(new byte[]{0, 0, 0, 0, (byte) 132, 0, 0, 0, 0, 0, (byte) 255}));
        assertArrayEquals(new int[]{64, 16, 131},
                Protocolo.interpretarInfo(new byte[]{0, 0, 0, 0, (byte) 131}));
        assertArrayEquals(new int[]{128, 32, 134},
                Protocolo.interpretarInfo(new byte[]{0, 0, 0, 0, (byte) 134}));
        assertNull(Protocolo.interpretarInfo(new byte[]{0, 0, 0, 0, 99}));
        assertNull(Protocolo.interpretarInfo(new byte[]{1, 2}));
        assertNull(Protocolo.interpretarInfo(null));
    }

    @Test
    void ackYTroceo() {
        assertTrue(Protocolo.esAck(new byte[]{5, 0, 0, 0, 3}));
        assertTrue(Protocolo.esAck(new byte[]{5, 0, 0, 0, 0}));
        assertFalse(Protocolo.esAck(new byte[]{5, 0, 0, 0, 2}));
        assertFalse(Protocolo.esAck(new byte[]{1, 2, 3}));

        byte[] paquete = new byte[109];
        assertEquals(6, Protocolo.trocear(paquete, 20).size());
        assertEquals(1, Protocolo.trocear(paquete, 244).size());
        assertEquals(9, Protocolo.trocear(paquete, 20).get(5).length);
    }

    @Test
    void caracterNoSoportadoSeSustituye() {
        Protocolo.TextoCodificado r = Protocolo.codificarTexto(
                "HOLA\uD83D\uDE00", Protocolo.EFECTO_FIJO, 80, 0xFFFFFF, 16, 0);
        // El emoji son 2 unidades UTF-16 no soportadas -> 2 sustituciones
        assertEquals(2, r.sustituidos);
    }

    @Test
    void acentosEspanolesExisten() {
        Protocolo.TextoCodificado r = Protocolo.codificarTexto(
                "¡Niño, camión!", Protocolo.EFECTO_IZQUIERDA, 80, 0xFFFFFF, 16, 0);
        assertEquals(0, r.sustituidos);
    }

    @Test
    void reloj() {
        // 24/12/2026 jueves=4; 01/01/2027 viernes=5 (lunes=1)
        assertEquals("0b0006010101011a0c1804",
                Protocolo.aHex(Protocolo.reloj(1, true, true, 2026, 12, 24, 4)));
        assertEquals("0b0006010000001b010105",
                Protocolo.aHex(Protocolo.reloj(0, false, false, 2027, 1, 1, 5)));
    }

    @Test
    void arcoirisDelFirmware() {
        Protocolo.TextoCodificado r = Protocolo.codificarTexto(
                "HOLA", Protocolo.EFECTO_IZQUIERDA, 80, 0xFF0000, 16, 0,
                1, null, -1, false);
        assertEquals(
                "6d000001005e0000005a35d5a8000004000101015001ff000000000000"
                + "00ff000000000000424242427e4242424242000000ff000000000000"
                + "3c42424242424242423c000000ff0000000000000202020202020202"
                + "027e000000ff00000000000018242442427e424242420000",
                Protocolo.aHex(r.paquete));
    }

    @Test
    void coloresPorLetra() {
        // Equivale a send_text("[#ff0000]A[/][#00ff00]B[/]") en pypixelcolor
        Protocolo.TextoCodificado r = Protocolo.codificarTexto(
                "AB", Protocolo.EFECTO_FIJO, 80, 0xFFFFFF, 16, 0,
                0, new int[]{0xFF0000, 0x00FF00}, -1, false);
        assertEquals(
                "4500000100360000000008df16000002000101005000ffffff00000000"
                + "00ff00000000000018242442427e4242424200000000ff00000000003e"
                + "4242423e424242423e0000",
                Protocolo.aHex(r.paquete));
        // A la derecha el color sigue a su letra (B verde sale primero)
        Protocolo.TextoCodificado d = Protocolo.codificarTexto(
                "AB", Protocolo.EFECTO_DERECHA, 80, 0xFFFFFF, 16, 0,
                0, new int[]{0xFF0000, 0x00FF00}, -1, false);
        assertEquals(
                "450000010036000000b9c307cb000002000101025000ffffff00000000"
                + "0000ff00000000003e4242423e424242423e000000ff00000000000018"
                + "242442427e424242420000",
                Protocolo.aHex(d.paquete));
    }

    @Test
    void fondoDeAlerta() {
        Protocolo.TextoCodificado r = Protocolo.codificarTexto(
                "ALERT", Protocolo.EFECTO_PARPADEO, 80, 0xFFFFFF, 16, 0,
                0, null, 0xFF0000, false);
        assertEquals(
                "8100000100720000006c69a30e000005000101055000ffffff01ff0000"
                + "00ffffff0000000018242442427e42424242000000ffffff0000000002"
                + "02020202020202027e000000ffffff000000007e0202023e020202027e00"
                + "0000ffffff000000003e4242423e1222224242000000ffffff00000000"
                + "fe1010101010101010100000",
                Protocolo.aHex(r.paquete));
    }

    @Test
    void espejoParaParabrisas() {
        // Sin equivalente en pypixelcolor: transformación calculada aparte
        Protocolo.TextoCodificado r = Protocolo.codificarTexto(
                "LO", Protocolo.EFECTO_FIJO, 80, 0xFF0000, 16, 0,
                0, null, -1, true);
        assertEquals(
                "450000010036000000ea2c7160000002000101005000ff000000000000"
                + "00ff0000000000003c42424242424242423c000000ff00000000000040"
                + "40404040404040407e0000",
                Protocolo.aHex(r.paquete));
    }

    @Test
    void marcoDeImagen() {
        assertEquals("1200020000030000001d80bc550000010203",
                Protocolo.aHex(Protocolo.codificarImagen(
                        new byte[]{1, 2, 3}, false, 0).get(0)));
        assertEquals("1200030000030000001d80bc550202010203",
                Protocolo.aHex(Protocolo.codificarImagen(
                        new byte[]{1, 2, 3}, true, 2).get(0)));
        assertEquals(2, Protocolo.codificarImagen(new byte[12289], false, 0).size());
    }
}
