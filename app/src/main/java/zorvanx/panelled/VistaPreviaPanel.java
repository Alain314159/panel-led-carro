package zorvanx.panelled;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.util.List;

/**
 * Vista previa del panel: pinta la matriz de puntos tal como la recibirá
 * el panel (mismos glifos que se envían), con su tamaño y color.
 *
 * Solo se anima cuando hace falta verlo todo: texto más ancho que el
 * panel con efecto de desplazamiento. Entonces avanza 1 columna cada
 * 80-200 ms (5-12 pasos por segundo, según la velocidad elegida), nada
 * de repintar a 60 fps. Si el texto cabe se muestra centrado y quieto,
 * y los efectos parpadeo/respiración/nieve/láser se muestran fijos
 * (su aspecto exacto lo hace el panel, no se promete aquí).
 * Tocar la vista previa pausa o sigue el desplazamiento.
 */
final class VistaPreviaPanel extends View {

    private final Paint pincelFondo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pincelApagado = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pincelEncendido = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pincelBrillo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rectangulo = new RectF();
    private final Handler temporizador = new Handler(Looper.getMainLooper());

    private MatrizTexto.Resultado resultado = MatrizTexto.componer("", 16);
    private boolean[][] ventana = new boolean[16][64];
    private String ultimoTexto = "";
    private int ultimoAltoGlifo = 16;
    private int anchoPanel = 64;
    private int altoPanel = 16;
    private int efecto = Protocolo.EFECTO_IZQUIERDA;
    private int velocidad = 80;
    private int xInicioTexto = 0;
    private boolean pausada = false;
    private int[] pixelesImagen = null; // modo imagen/dibujo: 0xRRGGBB por punto
    private List<int[]> fotogramasAnimacion = null; // modo GIF+texto
    private int[] retardosAnimacionCs = null;
    private int indiceFotograma = 0;

    private final Runnable pasoAnimacion = new Runnable() {
        @Override
        public void run() {
            if (fotogramasAnimacion == null || fotogramasAnimacion.isEmpty()
                    || pausada || getVisibility() != VISIBLE
                    || !isAttachedToWindow()) {
                return;
            }
            indiceFotograma = (indiceFotograma + 1) % fotogramasAnimacion.size();
            pixelesImagen = fotogramasAnimacion.get(indiceFotograma);
            invalidate();
            programarAnimacion();
        }
    };

    private void programarAnimacion() {
        temporizador.removeCallbacks(pasoAnimacion);
        if (fotogramasAnimacion != null && fotogramasAnimacion.size() > 1
                && !pausada && getVisibility() == VISIBLE
                && isAttachedToWindow()) {
            int cs = retardosAnimacionCs != null
                    && indiceFotograma < retardosAnimacionCs.length
                    ? retardosAnimacionCs[indiceFotograma] : 10;
            temporizador.postDelayed(pasoAnimacion, Math.max(30, cs * 10L));
        }
    }

    /** Muestra una animación (GIF+texto) fotograma a fotograma, en bucle. */
    void mostrarAnimacion(List<int[]> fotogramas, int[] retardosCs,
                          int anchoPanel, int altoPanel) {
        boolean cambiaTamano = anchoPanel != this.anchoPanel
                || altoPanel != this.altoPanel;
        this.anchoPanel = anchoPanel;
        this.altoPanel = altoPanel;
        this.fotogramasAnimacion = fotogramas;
        this.retardosAnimacionCs = retardosCs;
        // Empezar con el texto ya visible, no entrando desde fuera.
        this.indiceFotograma = (fotogramas != null && !fotogramas.isEmpty())
                ? fotogramas.size() / 3 : 0;
        this.pausada = false;
        this.pixelesImagen = (fotogramas != null && !fotogramas.isEmpty())
                ? fotogramas.get(this.indiceFotograma) : null;
        temporizador.removeCallbacks(paso);
        if (cambiaTamano) {
            requestLayout();
        }
        setContentDescription("Vista previa animada del panel "
                + altoPanel + " por " + anchoPanel);
        programarAnimacion();
        invalidate();
    }

    private final Runnable paso = new Runnable() {
        @Override
        public void run() {
            if (!debeAnimar()) {
                return;
            }
            if (efecto == Protocolo.EFECTO_IZQUIERDA) {
                xInicioTexto--;
                if (xInicioTexto < -resultado.ancho) {
                    xInicioTexto = anchoPanel; // vuelve a entrar por la derecha
                }
            } else {
                xInicioTexto++;
                if (xInicioTexto > anchoPanel) {
                    xInicioTexto = -resultado.ancho; // vuelve a entrar por la izquierda
                }
            }
            actualizarVentana();
            invalidate();
            programar();
        }
    };

    VistaPreviaPanel(Context contexto) {
        super(contexto);
        pincelFondo.setColor(Color.rgb(5, 7, 10));
        pincelApagado.setColor(Color.rgb(28, 37, 49));
        pincelEncendido.setColor(Color.RED);
        setOnClickListener(v -> {
            pausada = !pausada;
            programar();
            programarAnimacion();
        });
    }

    /**
     * Actualiza la previa. colorRgb es 0xRRGGBB como en Protocolo;
     * altoGlifo es 16 o 32 (el que se enviará) y altoPanel el del panel,
     * que puede ser otro (p. ej. 20): el texto se centra en vertical.
     */
    void mostrar(String texto, int colorRgb, int efecto, int velocidad,
                 int anchoPanel, int altoPanel, int altoGlifo) {
        fotogramasAnimacion = null;
        temporizador.removeCallbacks(pasoAnimacion);
        pixelesImagen = null;
        boolean cambiaTamano = anchoPanel != this.anchoPanel
                || altoPanel != this.altoPanel;
        boolean mismoTexto = texto.equals(ultimoTexto)
                && altoGlifo == ultimoAltoGlifo;
        boolean mismoEfecto = efecto == this.efecto;
        this.anchoPanel = anchoPanel;
        this.altoPanel = altoPanel;
        this.efecto = efecto;
        this.velocidad = Math.max(0, Math.min(100, velocidad));
        pincelEncendido.setColor(0xFF000000 | colorRgb);
        if (!mismoTexto) {
            resultado = MatrizTexto.componer(texto, altoGlifo);
            ultimoTexto = texto;
            ultimoAltoGlifo = altoGlifo;
        }
        if (!mismoTexto || !mismoEfecto || cambiaTamano) {
            // Si cabe, centrado; si no, se empieza viendo el principio.
            xInicioTexto = cabe()
                    ? MatrizTexto.xCentrado(resultado, anchoPanel) : 0;
            pausada = false;
        }
        actualizarVentana();
        if (cambiaTamano) {
            requestLayout();
        }
        setContentDescription("Vista previa del panel " + altoPanel + " por "
                + anchoPanel + ": " + (texto.isEmpty() ? "sin texto" : texto));
        programar();
        invalidate();
    }

    /** Muestra una imagen/dibujo ya convertido a puntos del panel. */
    void mostrarPixeles(int[] pixeles, int anchoPanel, int altoPanel) {
        fotogramasAnimacion = null;
        temporizador.removeCallbacks(pasoAnimacion);
        boolean cambiaTamano = anchoPanel != this.anchoPanel
                || altoPanel != this.altoPanel;
        this.anchoPanel = anchoPanel;
        this.altoPanel = altoPanel;
        this.pixelesImagen = pixeles;
        temporizador.removeCallbacks(paso);
        if (cambiaTamano) {
            requestLayout();
        }
        setContentDescription("Vista previa de la imagen en el panel "
                + altoPanel + " por " + anchoPanel);
        invalidate();
    }

    /** Solo cambia el ritmo de la animación, sin recomponer el texto. */
    void setVelocidad(int velocidad) {
        this.velocidad = Math.max(0, Math.min(100, velocidad));
    }

    int anchoTexto() {
        return resultado.ancho;
    }

    int sustituidos() {
        return resultado.sustituidos;
    }

    boolean cabe() {
        return resultado.ancho <= anchoPanel;
    }

    private boolean esDesplazamiento() {
        return efecto == Protocolo.EFECTO_IZQUIERDA
                || efecto == Protocolo.EFECTO_DERECHA;
    }

    private boolean debeAnimar() {
        return pixelesImagen == null && !pausada && !cabe() && esDesplazamiento()
                && getVisibility() == VISIBLE && isAttachedToWindow();
    }

    private void programar() {
        temporizador.removeCallbacks(paso);
        if (debeAnimar()) {
            // Pausa breve al principio para poder leer el arranque.
            long espera = (xInicioTexto == 0) ? 700
                    : 200 - velocidad * 120 / 100;
            temporizador.postDelayed(paso, espera);
        }
    }

    private void actualizarVentana() {
        ventana = MatrizTexto.ventana(resultado, anchoPanel, altoPanel,
                xInicioTexto);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        programar();
        programarAnimacion();
    }

    @Override
    protected void onDetachedFromWindow() {
        temporizador.removeCallbacks(paso);
        temporizador.removeCallbacks(pasoAnimacion);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View cambiada, int visibilidad) {
        super.onVisibilityChanged(cambiada, visibilidad);
        programar();
        programarAnimacion();
    }

    @Override
    protected void onMeasure(int anchoSpec, int altoSpec) {
        int ancho = MeasureSpec.getSize(anchoSpec);
        if (ancho <= 0) {
            ancho = Math.round(320 * getResources().getDisplayMetrics().density);
        }
        int alto = Math.round((float) ancho * altoPanel / anchoPanel);
        setMeasuredDimension(ancho, alto);
    }

    @Override
    protected void onDraw(Canvas lienzo) {
        super.onDraw(lienzo);
        float pasoX = (float) getWidth() / anchoPanel;
        float pasoY = (float) getHeight() / altoPanel;
        float paso = Math.min(pasoX, pasoY);
        float origenX = (getWidth() - paso * anchoPanel) / 2f;
        float origenY = (getHeight() - paso * altoPanel) / 2f;
        rectangulo.set(0, 0, getWidth(), getHeight());
        lienzo.drawRoundRect(rectangulo, paso, paso, pincelFondo);
        float radio = paso * 0.38f;
        for (int y = 0; y < altoPanel; y++) {
            float centroY = origenY + paso * (y + 0.5f);
            for (int x = 0; x < anchoPanel; x++) {
                float centroX = origenX + paso * (x + 0.5f);
                int color = 0;
                if (pixelesImagen != null) {
                    int pos = y * anchoPanel + x;
                    color = pos < pixelesImagen.length ? pixelesImagen[pos] : 0;
                } else if (ventana[y][x]) {
                    color = pincelEncendido.getColor() & 0xFFFFFF;
                }
                if (color == 0) {
                    lienzo.drawCircle(centroX, centroY, radio, pincelApagado);
                } else {
                    pincelBrillo.setColor(0x33000000 | color);
                    lienzo.drawCircle(centroX, centroY, radio * 1.9f, pincelBrillo);
                    pincelEncendido.setColor(0xFF000000 | color);
                    lienzo.drawCircle(centroX, centroY, radio, pincelEncendido);
                }
            }
        }
    }
}
