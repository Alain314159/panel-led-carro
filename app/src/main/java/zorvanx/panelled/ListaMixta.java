package zorvanx.panelled;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Lista en bucle MEZCLADA (1.4): rota elementos de varios tipos en el
 * orden en que se añadieron. Lógica pura sin Android ni temporizadores
 * (eso lo pone MainActivity, igual que con ListaReproduccion).
 *
 * Por qué archivo nuevo y no ampliar ListaReproduccion: la lista vieja
 * sigue intacta para la interfaz y los tests de la 1.3, y esta clase la
 * envuelve en compatibilidad de formato (ver abajo). Cuando la interfaz
 * migre del todo, ListaReproduccion podrá retirarse sin prisa.
 *
 * Tipos de elemento:
 *  - MENSAJE: mensaje guardado 1..9 (el texto vive en Mensajes).
 *  - GIF_TEXTO: GIF+texto regenerable de la biblioteca o del editor:
 *    se guarda el id de la plantilla/animación de biblioteca y, si el
 *    editor puso un texto propio, también ese texto. Con id + texto se
 *    regenera el GIF igual que la primera vez.
 *  - ANIMACION: animación de la biblioteca, por su id.
 *  - IMAGEN: foto/imagen del usuario. SOLO EN SESIÓN.
 *  - DIBUJO: dibujo del usuario. SOLO EN SESIÓN.
 *
 * Qué se persiste en preferencias (aTexto) y qué no:
 *  - Se persisten MENSAJE, GIF_TEXTO y ANIMACION: son regenerables a
 *    partir de un id (y el texto del GIF+texto), caben en un texto corto.
 *  - NO se persisten IMAGEN ni DIBUJO del usuario: sus píxeles/archivo
 *    no caben razonablemente en preferencias (un dibujo 64x16 ya son
 *    ~7 KB de texto; una foto/GIF del usuario, mucho más y sin cota).
 *    Viven solo mientras la app está abierta; al guardar, aTexto los
 *    omite y hayDeSesion() permite avisar en la interfaz de que esos
 *    elementos no se guardarán. Si algún día se quiere persistirlos,
 *    el sitio es un archivo en almacenamiento interno y guardar aquí
 *    solo su nombre, no las preferencias.
 *
 * Formato guardado:
 *  - Compatibilidad: si todo lo persistente son mensajes sin segundos
 *    propios ni repetidos, aTexto devuelve el formato de siempre,
 *    "1,3,5", y desdeTexto lee ese formato tal cual (los guardados
 *    actuales de la 1.3 siguen valiendo, y una versión vieja de la app
 *    seguiría leyendo una lista de solo mensajes).
 *  - Si hay mezcla, repetidos o segundos por elemento, formato v2:
 *    "v2:m1;a:corazon;g:olas:HOLA%20MUNDO@10;m3@4"
 *      m<n>            mensaje guardado n (1..9)
 *      a:<id>          animación de biblioteca
 *      g:<id>          GIF+texto de biblioteca/plantilla
 *      g:<id>:<texto>  GIF+texto del editor (texto en %XX UTF-8)
 *      ...@<seg>       segundos propios de ese elemento (opcional)
 *    Los segundos globales se guardan aparte, como hasta ahora.
 *    Ojo: una versión vieja leyendo un texto v2 no entendería nada
 *    (ignoraría los trozos); solo pasa si se baja de versión con una
 *    lista mezclada guardada.
 *  - Trozos corruptos o desconocidos al leer se ignoran, igual que en
 *    ListaReproduccion. Tokens i:/d: (imagen/dibujo) nunca se escriben
 *    y si aparecieran se ignoran: son de sesión por diseño.
 *
 * Segundos: cada elemento puede llevar los suyos (2..60) o 0 = usar el
 * global de la lista (2..60, defecto 6, mismos límites que la 1.3).
 */
final class ListaMixta {

    static final int MAX_ELEMENTOS = 50;
    static final int MAX_TEXTO_GIF = 100;
    private static final String PREFIJO_V2 = "v2:";

    enum Tipo {
        MENSAJE, GIF_TEXTO, IMAGEN, DIBUJO, ANIMACION
    }

    /** Un elemento de la lista. Inmutable; conSegundos devuelve copia. */
    static final class Elemento {
        private final Tipo tipo;
        private final String id;
        private final String texto; // solo GIF_TEXTO; puede ser null
        private final int segundosPropios; // 0 = usar el global

        private Elemento(Tipo tipo, String id, String texto, int segundosPropios) {
            this.tipo = tipo;
            this.id = id;
            this.texto = texto;
            this.segundosPropios = segundosPropios;
        }

        static Elemento mensaje(int numero) {
            if (numero < 1 || numero > Mensajes.TOTAL) {
                throw new IllegalArgumentException(
                        "Mensaje fuera de 1.." + Mensajes.TOTAL + ": " + numero);
            }
            return new Elemento(Tipo.MENSAJE, String.valueOf(numero), null, 0);
        }

        /** GIF+texto de biblioteca/plantilla, sin texto propio. */
        static Elemento gifTexto(String idPlantilla) {
            return gifTexto(idPlantilla, null);
        }

        /** GIF+texto del editor: plantilla de biblioteca + texto propio. */
        static Elemento gifTexto(String idPlantilla, String texto) {
            comprobarId(idPlantilla);
            String limpio = (texto == null) ? null : texto.trim();
            if (limpio != null && limpio.isEmpty()) {
                limpio = null;
            }
            if (limpio != null && limpio.length() > MAX_TEXTO_GIF) {
                throw new IllegalArgumentException(
                        "Texto del GIF demasiado largo (máx. " + MAX_TEXTO_GIF + ")");
            }
            return new Elemento(Tipo.GIF_TEXTO, idPlantilla, limpio, 0);
        }

        /** Imagen del usuario: solo sesión, no se persiste. */
        static Elemento imagen(String idSesion) {
            comprobarId(idSesion);
            return new Elemento(Tipo.IMAGEN, idSesion, null, 0);
        }

        /** Dibujo del usuario: solo sesión, no se persiste. */
        static Elemento dibujo(String idSesion) {
            comprobarId(idSesion);
            return new Elemento(Tipo.DIBUJO, idSesion, null, 0);
        }

        static Elemento animacion(String idBiblioteca) {
            comprobarId(idBiblioteca);
            return new Elemento(Tipo.ANIMACION, idBiblioteca, null, 0);
        }

        /**
         * Copia con segundos propios. 0 (o negativo) = usar el global;
         * cualquier otro valor se recorta a 2..60 como en la 1.3.
         */
        Elemento conSegundos(int segundos) {
            int valor = (segundos <= 0) ? 0
                    : Math.max(ListaReproduccion.SEGUNDOS_MIN,
                            Math.min(ListaReproduccion.SEGUNDOS_MAX, segundos));
            return new Elemento(tipo, id, texto, valor);
        }

        Tipo tipo() { return tipo; }

        /** Id: número de mensaje como texto, id de biblioteca o de sesión. */
        String id() { return id; }

        /** Texto propio del GIF+texto, o null si no lleva. */
        String texto() { return texto; }

        /** Segundos propios, o 0 si usa el global de la lista. */
        int segundosPropios() { return segundosPropios; }

        /** Número 1..9 si es MENSAJE; -1 en cualquier otro tipo. */
        int numeroMensaje() {
            return (tipo == Tipo.MENSAJE) ? Integer.parseInt(id) : -1;
        }

        /** ¿Se guarda en preferencias? Imagen y dibujo del usuario, no. */
        boolean esPersistente() {
            return tipo == Tipo.MENSAJE || tipo == Tipo.GIF_TEXTO
                    || tipo == Tipo.ANIMACION;
        }

        boolean esDeSesion() {
            return !esPersistente();
        }

        /** Texto corto para mostrar en la interfaz. */
        String descripcion() {
            switch (tipo) {
                case MENSAJE:
                    return "Mensaje " + id;
                case GIF_TEXTO:
                    return (texto == null) ? "GIF + texto (" + id + ")"
                            : "GIF + texto: " + texto;
                case IMAGEN:
                    return "Imagen (" + id + ")";
                case DIBUJO:
                    return "Dibujo (" + id + ")";
                case ANIMACION:
                default:
                    return "Animación (" + id + ")";
            }
        }

        @Override
        public boolean equals(Object otro) {
            if (!(otro instanceof Elemento)) {
                return false;
            }
            Elemento e = (Elemento) otro;
            return tipo == e.tipo && id.equals(e.id)
                    && Objects.equals(texto, e.texto)
                    && segundosPropios == e.segundosPropios;
        }

        @Override
        public int hashCode() {
            return Objects.hash(tipo, id, texto, segundosPropios);
        }

        @Override
        public String toString() {
            return descripcion();
        }
    }

    private final List<Elemento> elementos = new ArrayList<>();
    private int segundos = ListaReproduccion.SEGUNDOS_DEFECTO;
    private int posicion = -1;
    private boolean sonando = false;
    private boolean pausada = false;

    ListaMixta() {}

    // ---------- Persistencia ----------

    /**
     * Lee lo guardado en preferencias: formato viejo "1,3,5" o v2.
     * segundosGuardados es el global guardado aparte, como en la 1.3.
     */
    static ListaMixta desdeTexto(String guardado, int segundosGuardados) {
        ListaMixta lista = new ListaMixta();
        lista.setSegundos(segundosGuardados);
        if (guardado == null || guardado.trim().isEmpty()) {
            return lista;
        }
        String texto = guardado.trim();
        if (texto.startsWith(PREFIJO_V2)) {
            for (String token : texto.substring(PREFIJO_V2.length()).split(";", -1)) {
                Elemento e = elementoDesdeToken(token.trim());
                if (e != null) {
                    lista.anadir(e); // respeta MAX_ELEMENTOS
                }
            }
        } else {
            // Formato de la 1.3: números separados por comas, sin repetir.
            for (String parte : texto.split(",")) {
                try {
                    int numero = Integer.parseInt(parte.trim());
                    if (numero >= 1 && numero <= Mensajes.TOTAL
                            && !lista.contieneMensaje(numero)) {
                        lista.anadir(Elemento.mensaje(numero));
                    }
                } catch (NumberFormatException ignorado) {
                    // Trozo corrupto en preferencias: se ignora.
                }
            }
        }
        return lista;
    }

    /**
     * Texto para preferencias. Solo elementos persistentes: imagen y
     * dibujo del usuario se quedan fuera (son de sesión). Lista de solo
     * mensajes sin segundos propios ni repetidos -> formato viejo.
     */
    String aTexto() {
        List<Elemento> persistentes = new ArrayList<>();
        for (Elemento e : elementos) {
            if (e.esPersistente()) {
                persistentes.add(e);
            }
        }
        if (persistentes.isEmpty()) {
            return "";
        }
        if (esFormatoViejo(persistentes)) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < persistentes.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(persistentes.get(i).id);
            }
            return sb.toString();
        }
        StringBuilder sb = new StringBuilder(PREFIJO_V2);
        for (int i = 0; i < persistentes.size(); i++) {
            if (i > 0) {
                sb.append(';');
            }
            sb.append(tokenDe(persistentes.get(i)));
        }
        return sb.toString();
    }

    private static boolean esFormatoViejo(List<Elemento> persistentes) {
        List<String> vistos = new ArrayList<>();
        for (Elemento e : persistentes) {
            if (e.tipo != Tipo.MENSAJE || e.segundosPropios != 0
                    || vistos.contains(e.id)) {
                return false;
            }
            vistos.add(e.id);
        }
        return true;
    }

    private static String tokenDe(Elemento e) {
        StringBuilder sb = new StringBuilder();
        switch (e.tipo) {
            case MENSAJE:
                sb.append('m').append(e.id);
                break;
            case ANIMACION:
                sb.append("a:").append(e.id);
                break;
            case GIF_TEXTO:
                sb.append("g:").append(e.id);
                if (e.texto != null) {
                    sb.append(':').append(codificar(e.texto));
                }
                break;
            default:
                // Imagen/dibujo nunca llegan aquí: no se persisten.
                throw new IllegalStateException("No persistente: " + e.tipo);
        }
        if (e.segundosPropios > 0) {
            sb.append('@').append(e.segundosPropios);
        }
        return sb.toString();
    }

    private static Elemento elementoDesdeToken(String token) {
        if (token.isEmpty()) {
            return null;
        }
        int segundosPropios = 0;
        String cuerpo = token;
        int arroba = token.lastIndexOf('@');
        if (arroba > 0) {
            try {
                segundosPropios = Integer.parseInt(token.substring(arroba + 1));
                cuerpo = token.substring(0, arroba);
            } catch (NumberFormatException ignorado) {
                return null; // token corrupto
            }
        }
        try {
            Elemento e;
            if (cuerpo.startsWith("m") && cuerpo.length() > 1
                    && cuerpo.indexOf(':') < 0) {
                e = Elemento.mensaje(Integer.parseInt(cuerpo.substring(1)));
            } else if (cuerpo.startsWith("a:")) {
                e = Elemento.animacion(cuerpo.substring(2));
            } else if (cuerpo.startsWith("g:")) {
                String resto = cuerpo.substring(2);
                int corte = resto.indexOf(':');
                if (corte < 0) {
                    e = Elemento.gifTexto(resto);
                } else {
                    e = Elemento.gifTexto(resto.substring(0, corte),
                            decodificar(resto.substring(corte + 1)));
                }
            } else {
                // i:/d: (sesión) y cualquier desconocido: se ignora.
                return null;
            }
            return (segundosPropios > 0) ? e.conSegundos(segundosPropios) : e;
        } catch (IllegalArgumentException corrupto) {
            return null;
        }
    }

    /** %XX UTF-8 para todo lo que no sea [A-Za-z0-9._~-]. */
    private static String codificar(String texto) {
        StringBuilder sb = new StringBuilder();
        for (byte b : texto.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            boolean seguro = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_'
                    || c == '~' || c == '-';
            if (seguro) {
                sb.append((char) c);
            } else {
                sb.append('%').append(String.format("%02X", c));
            }
        }
        return sb.toString();
    }

    private static String decodificar(String codificado) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int i = 0; i < codificado.length(); i++) {
            char c = codificado.charAt(i);
            if (c == '%' && i + 2 < codificado.length()) {
                try {
                    bytes.write(Integer.parseInt(
                            codificado.substring(i + 1, i + 3), 16));
                    i += 2;
                    continue;
                } catch (NumberFormatException ignorado) {
                    // % corrupto: se trata como carácter literal.
                }
            }
            byte[] utf8 = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
            bytes.write(utf8, 0, utf8.length);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void comprobarId(String id) {
        if (id == null || id.isEmpty() || id.length() > 64) {
            throw new IllegalArgumentException("Id vacío o demasiado largo");
        }
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_'
                    || c == '-';
            if (!ok) {
                throw new IllegalArgumentException(
                        "Id con caracteres no válidos (usa letras, números, . _ -): " + id);
            }
        }
    }

    // ---------- Segundos ----------

    int segundos() {
        return segundos;
    }

    void setSegundos(int valor) {
        segundos = Math.max(ListaReproduccion.SEGUNDOS_MIN,
                Math.min(ListaReproduccion.SEGUNDOS_MAX, valor));
    }

    /** Segundos que dura un elemento: los suyos o el global. */
    int segundosDe(Elemento e) {
        return (e != null && e.segundosPropios > 0)
                ? e.segundosPropios : segundos;
    }

    /** Segundos del elemento actual, o el global si no suena nada. */
    int segundosActual() {
        return segundosDe(actual());
    }

    // ---------- Edición de la lista ----------

    /**
     * Añade al final del orden. Se permiten repetidos (mismo mensaje o
     * animación dos veces, p. ej. con segundos distintos). Devuelve
     * false si la lista ya tiene MAX_ELEMENTOS.
     */
    boolean anadir(Elemento e) {
        if (e == null) {
            throw new IllegalArgumentException("Elemento nulo");
        }
        if (elementos.size() >= MAX_ELEMENTOS) {
            return false;
        }
        elementos.add(e);
        return true;
    }

    /** Inserta en una posición 0..total sin perder el elemento actual. */
    boolean anadirEn(int indice, Elemento e) {
        if (e == null) {
            throw new IllegalArgumentException("Elemento nulo");
        }
        if (indice < 0 || indice > elementos.size()) {
            throw new IndexOutOfBoundsException("Posición " + indice);
        }
        if (elementos.size() >= MAX_ELEMENTOS) {
            return false;
        }
        elementos.add(indice, e);
        if (sonando && indice <= posicion) {
            posicion++;
        }
        return true;
    }

    /**
     * Marca o desmarca un mensaje guardado, como en la 1.3: al marcar
     * entra al final; al desmarcar salen todas sus apariciones.
     * Devuelve si quedó marcado.
     */
    boolean alternarMensaje(int numero) {
        Elemento buscado = Elemento.mensaje(numero); // valida 1..9
        if (contieneMensaje(numero)) {
            // Cuántos quedan antes del actual: ahí quedará el actual si
            // sobrevive, o el siguiente si el actual era ese mensaje.
            int quedanAntes = 0;
            boolean actualSobrevive = false;
            for (int i = 0; i < elementos.size(); i++) {
                Elemento e = elementos.get(i);
                boolean sale = e.tipo == Tipo.MENSAJE
                        && e.numeroMensaje() == numero;
                if (sonando && i < posicion && !sale) {
                    quedanAntes++;
                }
                if (sonando && i == posicion && !sale) {
                    actualSobrevive = true;
                }
            }
            elementos.removeIf(e -> e.tipo == Tipo.MENSAJE
                    && e.numeroMensaje() == numero);
            if (sonando) {
                if (elementos.isEmpty()) {
                    parar();
                } else {
                    posicion = (actualSobrevive || quedanAntes < elementos.size())
                            ? quedanAntes : 0;
                }
            }
            return false;
        }
        anadir(buscado);
        return true;
    }

    boolean contieneMensaje(int numero) {
        for (Elemento e : elementos) {
            if (e.tipo == Tipo.MENSAJE && e.numeroMensaje() == numero) {
                return true;
            }
        }
        return false;
    }

    /** Posición 1..n de la primera aparición del mensaje, o 0 si no está. */
    int posicionDeMensaje(int numero) {
        for (int i = 0; i < elementos.size(); i++) {
            Elemento e = elementos.get(i);
            if (e.tipo == Tipo.MENSAJE && e.numeroMensaje() == numero) {
                return i + 1;
            }
        }
        return 0;
    }

    /** Quita el elemento de esa posición y lo devuelve. */
    Elemento quitarEn(int indice) {
        Elemento quitado = elementos.remove(indice);
        if (sonando) {
            if (elementos.isEmpty()) {
                parar();
            } else if (indice < posicion) {
                posicion--;
            } else if (indice == posicion && posicion >= elementos.size()) {
                posicion = 0; // el actual era el último: sigue el primero
            }
            // Si se quitó el actual sin ser el último, posicion ya
            // apunta al siguiente: es el que debe sonar ahora.
        }
        return quitado;
    }

    /** Mueve un elemento de sitio conservando cuál suena. */
    boolean mover(int desde, int hasta) {
        if (desde < 0 || desde >= elementos.size()
                || hasta < 0 || hasta >= elementos.size()) {
            return false;
        }
        if (desde == hasta) {
            return true;
        }
        Elemento e = elementos.remove(desde);
        elementos.add(hasta, e);
        if (sonando) {
            if (posicion == desde) {
                posicion = hasta;
            } else if (desde < posicion && hasta >= posicion) {
                posicion--;
            } else if (desde > posicion && hasta <= posicion) {
                posicion++;
            }
        }
        return true;
    }

    void vaciar() {
        elementos.clear();
        parar();
    }

    int total() {
        return elementos.size();
    }

    boolean vacia() {
        return elementos.isEmpty();
    }

    /** Copia de los elementos en orden de reproducción. */
    List<Elemento> elementos() {
        return new ArrayList<>(elementos);
    }

    Elemento elementoEn(int indice) {
        return elementos.get(indice);
    }

    int totalPersistentes() {
        int cuenta = 0;
        for (Elemento e : elementos) {
            if (e.esPersistente()) {
                cuenta++;
            }
        }
        return cuenta;
    }

    /** ¿Hay imagen/dibujo del usuario que NO se guardará al cerrar? */
    boolean hayDeSesion() {
        for (Elemento e : elementos) {
            if (e.esDeSesion()) {
                return true;
            }
        }
        return false;
    }

    // ---------- Puente con la lista de la 1.3 ----------

    static ListaMixta desdeListaReproduccion(ListaReproduccion vieja) {
        ListaMixta lista = new ListaMixta();
        if (vieja == null) {
            return lista;
        }
        lista.setSegundos(vieja.segundos());
        for (int numero : vieja.orden()) {
            lista.anadir(Elemento.mensaje(numero));
        }
        return lista;
    }

    /**
     * Solo los mensajes, para convivir con la interfaz vieja. Los
     * repetidos se colapsan (la lista vieja no los admite) y se pierden
     * los demás tipos y los segundos por elemento.
     */
    ListaReproduccion aListaReproduccion() {
        ListaReproduccion vieja = new ListaReproduccion();
        vieja.setSegundos(segundos);
        for (Elemento e : elementos) {
            if (e.tipo == Tipo.MENSAJE && !vieja.contiene(e.numeroMensaje())) {
                vieja.alternar(e.numeroMensaje());
            }
        }
        return vieja;
    }

    // ---------- Reproducción ----------

    boolean sonando() {
        return sonando;
    }

    boolean pausada() {
        return pausada;
    }

    /** Elemento actual, o null si no suena nada. */
    Elemento actual() {
        if (!sonando || posicion < 0 || posicion >= elementos.size()) {
            return null;
        }
        return elementos.get(posicion);
    }

    /** Posición 0..n-1 del actual, o -1 si no suena nada. */
    int posicionActual() {
        return (actual() == null) ? -1 : posicion;
    }

    /** Arranca desde el principio. Devuelve el primero o null si vacía. */
    Elemento iniciar() {
        if (elementos.isEmpty()) {
            return null;
        }
        sonando = true;
        pausada = false;
        posicion = 0;
        return actual();
    }

    /**
     * Siguiente elemento del bucle (vuelve al principio). Null si no
     * suena. Avanza también en pausa, como en la 1.3: quien pone el
     * temporizador decide no llamarlo mientras esté pausada.
     */
    Elemento siguiente() {
        if (!sonando || elementos.isEmpty()) {
            return null;
        }
        posicion = (posicion + 1) % elementos.size();
        return actual();
    }

    void pausar() {
        if (sonando) {
            pausada = true;
        }
    }

    void seguir() {
        if (sonando) {
            pausada = false;
        }
    }

    void parar() {
        sonando = false;
        pausada = false;
        posicion = -1;
    }
}
