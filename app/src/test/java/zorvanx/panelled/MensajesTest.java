package zorvanx.panelled;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Mensajes guardados: ejemplos, validación y persistencia simulada. */
class MensajesTest {

    /** Almacén falso en memoria, como SharedPreferences pero sin Android. */
    private static Mensajes.Almacen almacenFalso(Map<String, String> mapa) {
        return new Mensajes.Almacen() {
            @Override public String leer(String clave, String defecto) {
                return mapa.getOrDefault(clave, defecto);
            }
            @Override public void escribir(String clave, String valor) {
                mapa.put(clave, valor);
            }
            @Override public void borrar(String clave) {
                mapa.remove(clave);
            }
        };
    }

    @Test
    void ejemplosValidosYEnLaFuente() {
        assertEquals(9, Mensajes.EJEMPLOS.length);
        for (int n = 1; n <= Mensajes.TOTAL; n++) {
            String ejemplo = Mensajes.ejemplo(n);
            assertNull(Mensajes.problema(ejemplo), ejemplo);
            assertTrue(ejemplo.length() <= 16, ejemplo);
            assertEquals(0, Mensajes.noSoportados(ejemplo, 16), ejemplo);
            assertTrue(Mensajes.esEjemplo(n, ejemplo));
        }
    }

    @Test
    void limpiarYValidar() {
        assertEquals("hola mundo", Mensajes.limpiar("  hola\n  mundo\t "));
        assertEquals("", Mensajes.limpiar(null));
        assertNotNull(Mensajes.problema(""));
        assertNotNull(Mensajes.problema("a".repeat(41)));
        assertNull(Mensajes.problema("a".repeat(40)));
    }

    @Test
    void guardarLeerYRestablecer() {
        Map<String, String> mapa = new HashMap<>();
        Mensajes.Almacen almacen = almacenFalso(mapa);
        assertEquals("DISPONIBLE", Mensajes.leer(almacen, 1));
        assertEquals("LIBRE", Mensajes.guardar(almacen, 1, "  LIBRE  "));
        assertEquals("LIBRE", Mensajes.leer(almacen, 1));
        assertFalse(Mensajes.esEjemplo(1, Mensajes.leer(almacen, 1)));
        assertEquals("1", mapa.get("mensajes_version"));
        Mensajes.restablecer(almacen, 1);
        assertEquals("DISPONIBLE", Mensajes.leer(almacen, 1));
        assertThrows(IllegalArgumentException.class,
                () -> Mensajes.guardar(almacen, 1, "   "));
    }

    @Test
    void migracionNoTocaLoYaGuardado() {
        // Preferencias de la 1.1: sin claves de mensajes.
        Map<String, String> mapa = new HashMap<>();
        mapa.put("texto", "HOLA");
        mapa.put("color", "0");
        Mensajes.Almacen almacen = almacenFalso(mapa);
        assertEquals("OCUPADO", Mensajes.leer(almacen, 2));
        Mensajes.guardar(almacen, 2, "EN VIAJE");
        assertEquals("HOLA", mapa.get("texto"));
        assertEquals("0", mapa.get("color"));
    }

    @Test
    void visiblesYAvisosDeLongitud() {
        assertEquals(12, Mensajes.caracteresVisibles(96, 16));
        assertEquals(16, Mensajes.caracteresVisibles(128, 16));
        assertEquals(8, Mensajes.caracteresVisibles(128, 32));
        assertNotNull(Mensajes.avisoLongitud("MANTÉN DISTANCIA", 96, 16, true));
        assertNull(Mensajes.avisoLongitud("MANTÉN DISTANCIA", 128, 16, true));
        assertNull(Mensajes.avisoLongitud("MANTÉN DISTANCIA", 96, 16, false));
        assertNotNull(Mensajes.avisoLongitud("a".repeat(25), 128, 16, false));
    }

    @Test
    void caracteresNoSoportados() {
        assertEquals(0, Mensajes.noSoportados("¡Niño, camión!", 16));
        assertEquals(2, Mensajes.noSoportados("HOLA\uD83D\uDE00", 16));
    }

    @Test
    void numeroFueraDeRango() {
        assertThrows(IllegalArgumentException.class, () -> Mensajes.ejemplo(0));
        assertThrows(IllegalArgumentException.class, () -> Mensajes.clave(10));
    }
}
