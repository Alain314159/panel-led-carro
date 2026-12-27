package zorvanx.panelled;

import java.util.ArrayList;
import java.util.List;

/**
 * Lista de reproducción en bucle de mensajes guardados: qué mensajes
 * entran, en qué orden y cuánto dura cada uno. Lógica pura sin Android
 * ni temporizadores (eso lo pone MainActivity) para probarla en la JVM.
 *
 * Se guarda como texto en preferencias: "1,3,5" para el orden y los
 * segundos por mensaje aparte. El orden es el orden en que se marcaron.
 */
final class ListaReproduccion {

    static final int SEGUNDOS_MIN = 2;
    static final int SEGUNDOS_MAX = 60;
    static final int SEGUNDOS_DEFECTO = 6;

    private final List<Integer> orden = new ArrayList<>();
    private int segundos = SEGUNDOS_DEFECTO;
    private int posicion = -1;
    private boolean sonando = false;
    private boolean pausada = false;

    ListaReproduccion() {}

    static ListaReproduccion desdeTexto(String guardado, int segundosGuardados) {
        ListaReproduccion lista = new ListaReproduccion();
        lista.setSegundos(segundosGuardados);
        if (guardado != null) {
            for (String parte : guardado.split(",")) {
                try {
                    int numero = Integer.parseInt(parte.trim());
                    if (numero >= 1 && numero <= Mensajes.TOTAL
                            && !lista.orden.contains(numero)) {
                        lista.orden.add(numero);
                    }
                } catch (NumberFormatException ignorado) {
                    // Trozo corrupto en preferencias: se ignora.
                }
            }
        }
        return lista;
    }

    String aTexto() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < orden.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(orden.get(i));
        }
        return sb.toString();
    }

    int segundos() {
        return segundos;
    }

    void setSegundos(int valor) {
        segundos = Math.max(SEGUNDOS_MIN, Math.min(SEGUNDOS_MAX, valor));
    }

    /** Marca o desmarca un mensaje; al marcar entra al final del orden. */
    boolean alternar(int numero) {
        if (orden.contains(numero)) {
            orden.remove(Integer.valueOf(numero));
            return false;
        }
        orden.add(numero);
        return true;
    }

    boolean contiene(int numero) {
        return orden.contains(numero);
    }

    /** Posición 1..n dentro del orden, o 0 si no está. */
    int posicionDe(int numero) {
        return orden.indexOf(numero) + 1;
    }

    int total() {
        return orden.size();
    }

    boolean vacia() {
        return orden.isEmpty();
    }

    List<Integer> orden() {
        return new ArrayList<>(orden);
    }

    // ---------- Reproducción ----------

    boolean sonando() {
        return sonando;
    }

    boolean pausada() {
        return pausada;
    }

    /** Mensaje actual (1..9) o -1 si no suena nada. */
    int actual() {
        if (!sonando || posicion < 0 || posicion >= orden.size()) {
            return -1;
        }
        return orden.get(posicion);
    }

    /** Arranca desde el principio. Devuelve el primer mensaje o -1 si vacía. */
    int iniciar() {
        if (orden.isEmpty()) {
            return -1;
        }
        sonando = true;
        pausada = false;
        posicion = 0;
        return actual();
    }

    /** Siguiente mensaje del bucle (vuelve al principio). -1 si no suena. */
    int siguiente() {
        if (!sonando || orden.isEmpty()) {
            return -1;
        }
        posicion = (posicion + 1) % orden.size();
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
