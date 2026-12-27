package zorvanx.panelled;

/**
 * Plantillas de mensajes para el carro: conjuntos listos de texto +
 * animación (de Animaciones) + color del texto + movimiento sugerido,
 * para aplicar de un toque sin configurar nada. Lógica pura sin
 * Android; el movimiento lleva el valor de efecto de Protocolo para
 * que MainActivity lo aplique tal cual.
 */
final class Plantillas {

    /** Movimiento sugerido para el texto, con su efecto de Protocolo. */
    enum Movimiento {
        FIJO("Fijo", Protocolo.EFECTO_FIJO),
        IZQUIERDA("Desplazamiento a la izquierda", Protocolo.EFECTO_IZQUIERDA),
        DERECHA("Desplazamiento a la derecha", Protocolo.EFECTO_DERECHA),
        PARPADEO("Parpadeo", Protocolo.EFECTO_PARPADEO),
        RESPIRACION("Respiración", Protocolo.EFECTO_RESPIRACION),
        NIEVE("Nieve", Protocolo.EFECTO_NIEVE),
        LASER("Láser", Protocolo.EFECTO_LASER);

        final String nombre;
        final int efecto;

        Movimiento(String nombre, int efecto) {
            this.nombre = nombre;
            this.efecto = efecto;
        }
    }

    /** Una plantilla lista para aplicar. */
    static final class Plantilla {
        final String id;
        final String nombre;
        final String texto;
        /** Id de una animación de Animaciones. */
        final String animacionId;
        /** Color sugerido para el texto, 0xRRGGBB. */
        final int colorTexto;
        final Movimiento movimiento;

        Plantilla(String id, String nombre, String texto, String animacionId,
                  int colorTexto, Movimiento movimiento) {
            this.id = id;
            this.nombre = nombre;
            this.texto = texto;
            this.animacionId = animacionId;
            this.colorTexto = colorTexto;
            this.movimiento = movimiento;
        }
    }

    static final Plantilla[] TODAS = {
            new Plantilla("disponible", "Disponible", "DISPONIBLE",
                    "check", 0x22DD55, Movimiento.FIJO),
            new Plantilla("ocupado", "Ocupado", "OCUPADO",
                    "prohibido", 0xFF2222, Movimiento.FIJO),
            new Plantilla("taxi-libre", "Taxi libre", "TAXI LIBRE",
                    "taxi", 0xFFC400, Movimiento.IZQUIERDA),
            new Plantilla("precaucion", "Precaución", "PRECAUCIÓN",
                    "alerta", 0xFFAA00, Movimiento.PARPADEO),
            new Plantilla("nino-a-bordo", "Niño a bordo", "NIÑO A BORDO",
                    "corazon", 0xFF5577, Movimiento.IZQUIERDA),
            new Plantilla("gracias", "Gracias", "¡GRACIAS!",
                    "pulgar-arriba", 0x22DD55, Movimiento.FIJO),
            new Plantilla("vuelvo-enseguida", "Vuelvo enseguida",
                    "VUELVO ENSEGUIDA", "cafe", 0xFF9500, Movimiento.IZQUIERDA),
            new Plantilla("buen-viaje", "Buen viaje", "¡BUEN VIAJE!",
                    "estrella", 0xFFD400, Movimiento.IZQUIERDA),
            new Plantilla("buen-dia", "Buen día", "¡BUEN DÍA!",
                    "sonrisa", 0xFFD21F, Movimiento.FIJO),
            new Plantilla("manten-distancia", "Mantén distancia",
                    "MANTÉN DISTANCIA", "ojo", 0x22CCFF, Movimiento.IZQUIERDA),
            new Plantilla("vehiculo-lento", "Vehículo lento", "VEHÍCULO LENTO",
                    "alerta", 0xFF6A00, Movimiento.IZQUIERDA),
            new Plantilla("giro-izquierda", "Giro a la izquierda",
                    "GIRO IZQUIERDA", "flecha-izquierda", 0xFFAA00,
                    Movimiento.PARPADEO),
            new Plantilla("giro-derecha", "Giro a la derecha", "GIRO DERECHA",
                    "flecha-derecha", 0xFFAA00, Movimiento.PARPADEO),
            new Plantilla("giro-en-u", "Giro en U", "GIRO EN U",
                    "flecha-giro", 0x22DD55, Movimiento.PARPADEO),
            new Plantilla("no-adelantar", "No adelantar", "NO ADELANTAR",
                    "prohibido", 0xFF2222, Movimiento.PARPADEO),
            new Plantilla("emergencia", "Emergencia", "EMERGENCIA",
                    "cruz-medica", 0xFF3355, Movimiento.PARPADEO),
            new Plantilla("cargando", "Cargando", "CARGANDO",
                    "bateria", 0x22DD55, Movimiento.FIJO),
            new Plantilla("musica", "Música", "SUBE LA MÚSICA",
                    "nota-musical", 0xFF3FA4, Movimiento.RESPIRACION),
            new Plantilla("precaucion-hielo", "Precaución hielo",
                    "PRECAUCIÓN HIELO", "copo-nieve", 0x9FE8FF,
                    Movimiento.IZQUIERDA),
            new Plantilla("fiesta", "Fiesta", "¡A CELEBRAR!",
                    "ecualizador", 0xFF3FA4, Movimiento.IZQUIERDA),
    };

    private Plantillas() {}

    /** La plantilla con ese id, o null si no existe. */
    static Plantilla porId(String id) {
        if (id != null) {
            for (Plantilla p : TODAS) {
                if (p.id.equals(id)) {
                    return p;
                }
            }
        }
        return null;
    }
}
