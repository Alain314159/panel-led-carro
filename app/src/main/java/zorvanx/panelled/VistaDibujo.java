package zorvanx.panelled;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * Rejilla táctil para dibujar en el panel: cada punto es un LED.
 * Herramientas: lápiz (color actual), borrador (color 0) y cubo
 * (rellenar). El modelo vive en Dibujo; esta vista solo pinta y toca.
 */
final class VistaDibujo extends View {

    static final int HERRAMIENTA_LAPIZ = 0;
    static final int HERRAMIENTA_BORRADOR = 1;
    static final int HERRAMIENTA_CUBO = 2;

    interface Oyente {
        void alCambiar();
    }

    private final Paint pincelFondo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pincelApagado = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pincelPunto = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pincelBrillo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rectangulo = new RectF();

    private Dibujo dibujo = new Dibujo(64, 16);
    private int colorActual = 0xFF0000;
    private int herramienta = HERRAMIENTA_LAPIZ;
    private Oyente oyente;
    private int ultimoX = -1;
    private int ultimoY = -1;
    private boolean trazoEnCurso = false;

    VistaDibujo(Context contexto) {
        super(contexto);
        pincelFondo.setColor(Color.rgb(5, 7, 10));
        pincelApagado.setColor(Color.rgb(28, 37, 49));
        setContentDescription("Rejilla para dibujar en el panel LED");
    }

    void setDibujo(Dibujo nuevo) {
        dibujo = nuevo;
        requestLayout();
        invalidate();
    }

    Dibujo dibujo() {
        return dibujo;
    }

    void setColorActual(int rgb) {
        colorActual = rgb & 0xFFFFFF;
        if (herramienta == HERRAMIENTA_BORRADOR) {
            herramienta = HERRAMIENTA_LAPIZ;
        }
    }

    int colorActual() {
        return colorActual;
    }

    void setHerramienta(int nueva) {
        herramienta = nueva;
    }

    int herramienta() {
        return herramienta;
    }

    void setOyente(Oyente nuevo) {
        oyente = nuevo;
    }

    void refrescar() {
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int anchoSpec, int altoSpec) {
        int ancho = MeasureSpec.getSize(anchoSpec);
        if (ancho <= 0) {
            ancho = Math.round(320 * getResources().getDisplayMetrics().density);
        }
        int alto = Math.round((float) ancho * dibujo.alto() / dibujo.ancho());
        // Alto mínimo tocable aunque el panel sea muy ancho.
        alto = Math.max(alto, Math.round(96 * getResources().getDisplayMetrics().density));
        setMeasuredDimension(ancho, alto);
    }

    private float paso() {
        return Math.min((float) getWidth() / dibujo.ancho(),
                (float) getHeight() / dibujo.alto());
    }

    private float origenX() {
        return (getWidth() - paso() * dibujo.ancho()) / 2f;
    }

    private float origenY() {
        return (getHeight() - paso() * dibujo.alto()) / 2f;
    }

    @Override
    protected void onDraw(Canvas lienzo) {
        super.onDraw(lienzo);
        float paso = paso();
        float ox = origenX();
        float oy = origenY();
        rectangulo.set(0, 0, getWidth(), getHeight());
        lienzo.drawRoundRect(rectangulo, paso, paso, pincelFondo);
        float radio = paso * 0.38f;
        for (int y = 0; y < dibujo.alto(); y++) {
            float cy = oy + paso * (y + 0.5f);
            for (int x = 0; x < dibujo.ancho(); x++) {
                float cx = ox + paso * (x + 0.5f);
                int color = dibujo.colorEn(x, y);
                if (color == 0) {
                    lienzo.drawCircle(cx, cy, radio, pincelApagado);
                } else {
                    pincelBrillo.setColor(0x33000000 | color);
                    lienzo.drawCircle(cx, cy, radio * 1.9f, pincelBrillo);
                    pincelPunto.setColor(0xFF000000 | color);
                    lienzo.drawCircle(cx, cy, radio, pincelPunto);
                }
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent evento) {
        float paso = paso();
        int x = (int) ((evento.getX() - origenX()) / paso);
        int y = (int) ((evento.getY() - origenY()) / paso);
        switch (evento.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                dibujo.guardarEnHistoria();
                trazoEnCurso = true;
                if (herramienta == HERRAMIENTA_CUBO) {
                    dibujo.rellenar(x, y, colorActual);
                } else {
                    dibujo.pintar(x, y,
                            herramienta == HERRAMIENTA_BORRADOR ? 0 : colorActual);
                }
                ultimoX = x;
                ultimoY = y;
                invalidate();
                avisarCambio();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (trazoEnCurso && herramienta != HERRAMIENTA_CUBO) {
                    dibujo.trazo(ultimoX, ultimoY, x, y,
                            herramienta == HERRAMIENTA_BORRADOR ? 0 : colorActual);
                    ultimoX = x;
                    ultimoY = y;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                trazoEnCurso = false;
                avisarCambio();
                performClick();
                return true;
            default:
                return super.onTouchEvent(evento);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void avisarCambio() {
        if (oyente != null) {
            oyente.alCambiar();
        }
    }
}
