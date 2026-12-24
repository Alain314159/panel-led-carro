package zorvanx.panelled;

import java.util.PriorityQueue;

/**
 * Reloj virtual determinista. Modela Handler.postDelayed/removeCallbacks
 * del hilo principal de Android: las tareas corren en orden de vencimiento
 * (y de inserción si empatan), sin dormir de verdad.
 */
final class Planificador {

    static final class Handle {
        boolean cancelada;
    }

    private static final class Tarea implements Comparable<Tarea> {
        final long cuando;
        final long orden;
        final Runnable accion;
        final Handle handle;

        Tarea(long cuando, long orden, Runnable accion, Handle handle) {
            this.cuando = cuando;
            this.orden = orden;
            this.accion = accion;
            this.handle = handle;
        }

        @Override
        public int compareTo(Tarea otra) {
            int c = Long.compare(cuando, otra.cuando);
            return (c != 0) ? c : Long.compare(orden, otra.orden);
        }
    }

    private final PriorityQueue<Tarea> cola = new PriorityQueue<>();
    private long ahoraMs = 0;
    private long secuencia = 0;

    long ahora() {
        return ahoraMs;
    }

    /** Equivale a principal.postDelayed(r, ms). Devuelve asa cancelable. */
    Handle postDelayed(Runnable accion, long ms) {
        Handle h = new Handle();
        cola.add(new Tarea(ahoraMs + ms, secuencia++, accion, h));
        return h;
    }

    /** Equivale a principal.removeCallbacks(r). */
    void removeCallbacks(Handle h) {
        if (h != null) {
            h.cancelada = true;
        }
    }

    boolean hayPendientes() {
        for (Tarea t : cola) {
            if (!t.handle.cancelada) {
                return true;
            }
        }
        return false;
    }

    /** Avanza el reloj hasta que no quede nada, con tope de seguridad. */
    void avanzarHastaIdle(long topeMs) {
        while (true) {
            Tarea t = cola.poll();
            if (t == null) {
                return;
            }
            if (t.handle.cancelada) {
                continue;
            }
            if (t.cuando > topeMs) {
                throw new IllegalStateException(
                        "Tope virtual superado: tarea en t=" + t.cuando + " ms");
            }
            ahoraMs = Math.max(ahoraMs, t.cuando);
            t.accion.run();
        }
    }
}
