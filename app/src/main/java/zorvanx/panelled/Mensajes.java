package zorvanx.panelled;

import java.util.Map;

/**
 * Los 9 mensajes guardados (uno por botón del control remoto).
 * Lógica pura sin Android para poder probarla en la JVM: la persistencia
 * entra por la interfaz Almacen (en la app, SharedPreferences; en las
 * pruebas, un mapa en memoria).
 */
final class Mensajes {

    static final int TOTAL = 9;
    static final int MAX_CARACTERES = 40;
    static final int LARGO_PARA_CARRO = 24;

    /** Ejemplos de fábrica, editables. El orden es el botón del control. */
    static final String[] EJEMPLOS = {
            "DISPONIBLE",        // 1
            "OCUPADO",           // 2
            "VUELVO ENSEGUIDA",  // 3
            "¡GRACIAS!",         // 4
            "PRECAUCIÓN",        // 5
            "MANTÉN DISTANCIA",  // 6
            "VEHÍCULO LENTO",    // 7
            "NIÑO A BORDO",      // 8
            "¡BUEN VIAJE!",      // 9
    };

    /** Persistencia mínima: leer, escribir y borrar claves de texto. */
    interface Almacen {
        String leer(String clave, String defecto);
        void escribir(String clave, String valor);
        void borrar(String clave);
    }

    private Mensajes() {}

    static String clave(int numero) {
        comprobarNumero(numero);
        return "mensaje_" + numero;
    }

    static String ejemplo(int numero) {
        comprobarNumero(numero);
        return EJEMPLOS[numero - 1];
    }

    private static void comprobarNumero(int numero) {
        if (numero < 1 || numero > TOTAL) {
            throw new IllegalArgumentException("Mensaje fuera de 1..9: " + numero);
        }
    }

    /** Texto actual del mensaje: el editado, o el ejemplo si nunca se editó. */
    static String leer(Almacen almacen, int numero) {
        return almacen.leer(clave(numero), ejemplo(numero));
    }

    /** ¿Sigue siendo el ejemplo de fábrica (sin editar)? */
    static boolean esEjemplo(int numero, String texto) {
        return ejemplo(numero).equals(texto);
    }

    /** Limpia un texto tecleado: sin saltos de línea ni espacios dobles. */
    static String limpiar(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replaceAll("\\s+", " ").trim();
    }

    /** Problema que impide guardar, en español, o null si está bien. */
    static String problema(String textoLimpio) {
        if (textoLimpio == null || textoLimpio.isEmpty()) {
            return "Escribe un mensaje: no puede quedar vacío.";
        }
        if (textoLimpio.length() > MAX_CARACTERES) {
            return "Muy largo: máximo " + MAX_CARACTERES
                    + " caracteres para un mensaje guardado. Para textos más "
                    + "largos usa el campo «Texto a mostrar» de arriba.";
        }
        return null;
    }

    /**
     * Guarda el mensaje en la app (no en el panel). Devuelve el texto ya
     * limpio. Lanza IllegalArgumentException si problema() no es null.
     */
    static String guardar(Almacen almacen, int numero, String texto) {
        String limpio = limpiar(texto);
        String problema = problema(limpio);
        if (problema != null) {
            throw new IllegalArgumentException(problema);
        }
        almacen.escribir(clave(numero), limpio);
        almacen.escribir("mensajes_version", "1");
        return limpio;
    }

    /** Vuelve al ejemplo de fábrica borrando lo editado. */
    static void restablecer(Almacen almacen, int numero) {
        almacen.borrar(clave(numero));
    }

    /** Caracteres que se ven sin desplazar: glifo de 8 px (alto 16) o 16 (alto 32). */
    static int caracteresVisibles(int anchoPanel, int alto) {
        int anchoGlifo = (alto >= 32) ? 16 : 8;
        return Math.max(1, anchoPanel / anchoGlifo);
    }

    /** Aviso de longitud para leer en el carro, o null si no hay nada que avisar. */
    static String avisoLongitud(String texto, int anchoPanel, int alto, boolean efectoFijo) {
        int visibles = caracteresVisibles(anchoPanel, alto);
        if (efectoFijo && texto.length() > visibles) {
            return "Ojo: con el efecto Fijo en tu panel se ven " + visibles
                    + " caracteres y este tiene " + texto.length()
                    + ". Usa desplazamiento o acórtalo.";
        }
        if (texto.length() > LARGO_PARA_CARRO) {
            return "Es largo para leerlo de un vistazo en el carro; "
                    + "con desplazamiento se lee mejor.";
        }
        return null;
    }

    /** Caracteres que no existen en la fuente y saldrían como «?» en el panel. */
    static int noSoportados(String texto, int alto) {
        Map<Character, Fuente.Glifo> fuente = (alto >= 32) ? Fuente.ALTO_32 : Fuente.ALTO_16;
        int cuenta = 0;
        for (int i = 0; i < texto.length(); i++) {
            if (!fuente.containsKey(texto.charAt(i))) {
                cuenta++;
            }
        }
        return cuenta;
    }
}
