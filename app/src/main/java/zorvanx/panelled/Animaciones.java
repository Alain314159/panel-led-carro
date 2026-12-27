package zorvanx.panelled;

import java.util.ArrayList;
import java.util.List;

/**
 * Biblioteca de animaciones propias para el carro, dibujadas por código
 * (formas con relleno y colores vivos sobre negro, pensadas para leerse
 * en 16 puntos de alto). Lógica pura sin Android: cada fotograma es un
 * int[] de píxeles 0xRRGGBB fila a fila, 0 = apagado, como Dibujo.
 *
 * Cada animación se dibuja en un espacio de diseño de 16 unidades de
 * alto; las marcadas "anchas" aprovechan todo el ancho de la zona
 * (flechas, taxi, ecualizador, batería, ojo) y las demás se centran
 * en un cuadrado de lado min(ancho, alto). Así la misma animación
 * sirve para zonas de 16x16, 32x16, 32x32 o el panel entero.
 */
final class Animaciones {

    /** Una animación de la biblioteca. */
    static final class Animacion {
        final String id;
        final String nombre;
        /** Retardo sugerido entre fotogramas, en milisegundos. */
        final int retardoMs;
        final int fotogramas;
        /** true si aprovecha todo el ancho; false si va centrada cuadrada. */
        final boolean ancha;

        Animacion(String id, String nombre, int retardoMs, int fotogramas,
                  boolean ancha) {
            this.id = id;
            this.nombre = nombre;
            this.retardoMs = retardoMs;
            this.fotogramas = fotogramas;
            this.ancha = ancha;
        }
    }

    static final Animacion[] TODAS = {
            new Animacion("flecha-izquierda", "Flecha a la izquierda", 140, 6, true),
            new Animacion("flecha-derecha", "Flecha a la derecha", 140, 6, true),
            new Animacion("corazon", "Corazón latiendo", 160, 6, false),
            new Animacion("taxi", "Taxi", 150, 6, true),
            new Animacion("alerta", "Alerta", 220, 6, false),
            new Animacion("estrella", "Estrella", 120, 8, false),
            new Animacion("sonrisa", "Sonrisa", 200, 6, false),
            new Animacion("pulgar-arriba", "Pulgar arriba", 180, 6, false),
            new Animacion("cafe", "Café", 180, 6, false),
            new Animacion("flecha-giro", "Giro en U", 130, 8, false),
            new Animacion("prohibido", "Prohibido", 220, 6, false),
            new Animacion("ecualizador", "Ecualizador", 110, 8, true),
            new Animacion("llama", "Llama", 130, 6, false),
            new Animacion("copo-nieve", "Copo de nieve", 140, 8, false),
            new Animacion("balon", "Balón", 120, 8, false),
            new Animacion("nota-musical", "Nota musical", 170, 6, false),
            new Animacion("bateria", "Batería cargando", 200, 6, true),
            new Animacion("ojo", "Ojo", 160, 8, true),
            new Animacion("check", "Correcto", 180, 6, false),
            new Animacion("cruz-medica", "Cruz médica", 220, 6, false),
    };

    private Animaciones() {}

    static List<Animacion> lista() {
        List<Animacion> salida = new ArrayList<>();
        for (Animacion a : TODAS) {
            salida.add(a);
        }
        return salida;
    }

    /** La animación con ese id, o null si no existe. */
    static Animacion porId(String id) {
        if (id != null) {
            for (Animacion a : TODAS) {
                if (a.id.equals(id)) {
                    return a;
                }
            }
        }
        return null;
    }

    /**
     * Todos los fotogramas de la animación para una zona de ancho x alto.
     * Cada fotograma es un int[ancho*alto] nuevo (0xRRGGBB, 0 = apagado),
     * listo para reproducir en bucle con el retardo sugerido.
     */
    static int[][] fotogramas(String id, int ancho, int alto) {
        Animacion a = porId(id);
        if (a == null) {
            throw new IllegalArgumentException("Animación desconocida: " + id);
        }
        if (ancho < 1 || alto < 1 || ancho > 2048 || alto > 2048) {
            throw new IllegalArgumentException(
                    "Tamaño de zona inválido: " + ancho + "x" + alto);
        }
        int[][] salida = new int[a.fotogramas][];
        for (int f = 0; f < a.fotogramas; f++) {
            Lienzo l = new Lienzo(ancho, alto, a.ancha);
            dibujar(a.id, l, f, a.fotogramas);
            salida[f] = l.pixeles;
        }
        return salida;
    }

    /** Retardo sugerido entre fotogramas, en milisegundos. */
    static int retardoMs(String id) {
        Animacion a = porId(id);
        if (a == null) {
            throw new IllegalArgumentException("Animación desconocida: " + id);
        }
        return a.retardoMs;
    }

    // ------------------------------------------------------------------
    // Colores vivos para LED sobre negro.
    // ------------------------------------------------------------------
    private static final int AMBAR = 0xFFAA00;
    private static final int AMARILLO = 0xFFD400;
    private static final int NARANJA = 0xFF6A00;
    private static final int ROJO = 0xFF2222;
    private static final int ROSA = 0xFF3FA4;
    private static final int VERDE = 0x22DD55;
    private static final int VERDE_CLARO = 0x2BFF6A;
    private static final int CIAN = 0x22CCFF;
    private static final int AZUL = 0x2288FF;
    private static final int BLANCO = 0xFFFFFF;
    private static final int NEGRO = 0x000000;

    /** Atenúa un color (factor 0..1): para estelas y brillos suaves. */
    private static int atenuar(int rgb, double factor) {
        factor = Math.max(0, Math.min(1, factor));
        int r = (int) Math.round(((rgb >> 16) & 0xFF) * factor);
        int g = (int) Math.round(((rgb >> 8) & 0xFF) * factor);
        int b = (int) Math.round((rgb & 0xFF) * factor);
        return (r << 16) | (g << 8) | b;
    }

    private static void dibujar(String id, Lienzo l, int f, int total) {
        switch (id) {
            case "flecha-izquierda": flecha(l, f, total, -1); break;
            case "flecha-derecha": flecha(l, f, total, 1); break;
            case "corazon": corazon(l, f); break;
            case "taxi": taxi(l, f); break;
            case "alerta": alerta(l, f); break;
            case "estrella": estrella(l, f, total); break;
            case "sonrisa": sonrisa(l, f); break;
            case "pulgar-arriba": pulgar(l, f); break;
            case "cafe": cafe(l, f, total); break;
            case "flecha-giro": giro(l, f, total); break;
            case "prohibido": prohibido(l, f); break;
            case "ecualizador": ecualizador(l, f); break;
            case "llama": llama(l, f, total); break;
            case "copo-nieve": copo(l, f, total); break;
            case "balon": balon(l, f, total); break;
            case "nota-musical": nota(l, f); break;
            case "bateria": bateria(l, f); break;
            case "ojo": ojo(l, f); break;
            case "check": check(l, f); break;
            case "cruz-medica": cruzMedica(l, f); break;
            default: throw new IllegalArgumentException("Animación desconocida: " + id);
        }
    }

    // ------------------------------------------------------------------
    // Cada animación: f = fotograma actual, total = fotogramas del bucle.
    // Coordenadas en unidades de diseño: alto 16, centro (anchoU/2, 8).
    // ------------------------------------------------------------------

    /** Galones ámbar que se encienden en secuencia hacia el sentido. */
    private static void flecha(Lienzo l, int f, int total, int sentido) {
        int n = Math.max(2, (int) Math.round(l.anchoU / 7.0));
        double paso = l.anchoU / n;
        // La cabeza de luz recorre los galones en el sentido de la flecha.
        double cabeza = (double) f / total * (n + 1) - 0.5;
        for (int i = 0; i < n; i++) {
            // i = 0 es el galón trasero; el delantero va en el sentido.
            int orden = sentido < 0 ? n - 1 - i : i;
            double cx = paso * (i + 0.5);
            double puntaX = cx + sentido * paso * 0.30;
            double colaX = cx - sentido * paso * 0.30;
            double dist = Math.abs(orden - cabeza);
            double brillo = Math.max(0.30, 1.0 - dist * 0.5);
            l.polilinea(new double[]{colaX, 2.6, puntaX, 8, colaX, 13.4},
                    3.0, atenuar(AMBAR, brillo), false);
        }
    }

    private static void corazon(Lienzo l, int f) {
        // Latido doble: pum-pum, pausa.
        double[] escala = {1.0, 1.13, 1.03, 1.17, 1.02, 0.97};
        double s = 5.6 * escala[f];
        l.corazon(8, 8.1, s, 0xFF2244);
        l.corazon(8, 7.9, s * 0.62, 0xFF5577);
        l.elipse(5.7, 5.4, 1.15, 0.7, 0xFF99AA);
        if (f == 3) { // destellos en el latido fuerte
            l.destello(2.2, 3.2, 1.3, 0xFFCCDD);
            l.destello(13.8, 4.2, 1.1, 0xFFCCDD);
            l.destello(13.4, 12.6, 0.9, 0xFFCCDD);
        }
    }

    private static void taxi(Lienzo l, int f) {
        double w = l.anchoU;
        double cocheW = Math.min(w - 3, 34);
        double x0 = (w - cocheW) / 2;
        double x1 = x0 + cocheW;
        double salto = (f % 2) * 0.28;
        // Carretera: guiones que corren hacia atrás.
        double desfase = (f * 2.2) % 6.0;
        for (double x = -6 + -desfase; x < w; x += 6) {
            l.rect(x, 14.7, 3.4, 0.85, 0x888888);
        }
        double y = salto;
        // Cabina y ventanillas.
        l.poligono(new double[]{
                x0 + cocheW * 0.18, 8.7 + y, x0 + cocheW * 0.32, 4.9 + y,
                x0 + cocheW * 0.66, 4.9 + y, x0 + cocheW * 0.84, 8.7 + y},
                0xFFC400);
        l.poligono(new double[]{
                x0 + cocheW * 0.26, 8.3 + y, x0 + cocheW * 0.37, 5.8 + y,
                x0 + cocheW * 0.47, 5.8 + y, x0 + cocheW * 0.47, 8.3 + y},
                0x66DDFF);
        l.poligono(new double[]{
                x0 + cocheW * 0.52, 8.3 + y, x0 + cocheW * 0.52, 5.8 + y,
                x0 + cocheW * 0.63, 5.8 + y, x0 + cocheW * 0.75, 8.3 + y},
                0x66DDFF);
        // Letrero del techo, parpadea.
        double cx = (x0 + x1) / 2;
        l.rect(cx - 2.9, 2.05 + y, 5.8, 2.7, NEGRO);
        l.rect(cx - 2.6, 2.35 + y, 5.2, 2.1,
                f % 2 == 0 ? BLANCO : AMARILLO);
        l.rect(cx - 1.95, 2.85 + y, 0.9, 1.1, NEGRO);
        l.rect(cx + 1.05, 2.85 + y, 0.9, 1.1, NEGRO);
        // Carrocería.
        l.rectRedondeado(x0, 8.3 + y, cocheW, 4.6, 1.4, 0xFFC400);
        // Franja de cuadros de taxi.
        int cuadros = (int) (cocheW / 1.6);
        for (int i = 0; i < cuadros; i++) {
            if (i % 2 == 0) {
                l.rect(x0 + 0.8 + i * 1.6, 10.9 + y, 1.55, 1.05, NEGRO);
            }
        }
        // Faros.
        l.rect(x1 - 1.15, 9.1 + y, 1.05, 1.5, 0xFFF6C8);
        l.rect(x0 + 0.1, 9.1 + y, 0.95, 1.5, ROJO);
        // Ruedas con radios que giran.
        double[] ruedas = {x0 + cocheW * 0.22, x0 + cocheW * 0.78};
        for (double rx : ruedas) {
            l.circulo(rx, 12.9 + y, 2.65, NEGRO);
            l.circulo(rx, 12.9 + y, 2.2, 0x222222);
            double ang = Math.toRadians(f * 50);
            for (int k = 0; k < 3; k++) {
                double a = ang + k * Math.PI / 3;
                l.linea(rx - Math.cos(a) * 1.75, 12.9 + y - Math.sin(a) * 1.75,
                        rx + Math.cos(a) * 1.75, 12.9 + y + Math.sin(a) * 1.75,
                        0.85, 0xBBBBBB);
            }
            l.circulo(rx, 12.9 + y, 0.7, 0xDDDDDD);
        }
    }

    private static void alerta(Lienzo l, int f) {
        double pulso = 1 + 0.035 * Math.sin(f * Math.PI / 3);
        double cx = 8, cy = 8.6;
        l.poligono(escalar(new double[]{8, 1.6, 15.0, 14.2, 1.0, 14.2},
                cx, cy, pulso), AMBAR);
        l.poligono(escalar(new double[]{8, 5.4, 12.1, 12.9, 3.9, 12.9},
                cx, cy, pulso), 0x1A0E00);
        int colorSigno = (f / 2) % 2 == 0 ? AMBAR : BLANCO;
        l.rect(7.1, 6.7, 1.8, 3.7, colorSigno);
        l.circulo(8, 11.9, 1.0, colorSigno);
    }

    private static void estrella(Lienzo l, int f, int total) {
        // 8 fotogramas x 9 grados = 72: la estrella de 5 puntas encaja
        // consigo misma y el bucle no salta.
        double rot = f * 72.0 / total;
        l.estrella(8, 8.2, 7.0, 3.0, rot, AMARILLO);
        l.estrella(8, 8.2, 4.3, 1.85, rot, 0xFF9500);
        if (f % 2 == 0) {
            l.destello(2.0, 2.4, 1.2, 0xFFF3B0);
            l.destello(14.0, 12.8, 1.0, 0xFFF3B0);
        } else {
            l.destello(14.0, 2.4, 1.2, 0xFFF3B0);
            l.destello(2.0, 12.8, 1.0, 0xFFF3B0);
        }
    }

    private static void sonrisa(Lienzo l, int f) {
        double dy = (f == 1 || f == 2) ? -0.45 : 0;
        l.circulo(8, 8 + dy, 7.0, 0xFFD21F);
        l.circulo(3.9, 9.9 + dy, 1.2, 0xFF9E7A);
        l.circulo(12.1, 9.9 + dy, 1.2, 0xFF9E7A);
        boolean parpadea = f == 4;
        l.elipse(5.4, 6.6 + dy, 1.0, parpadea ? 0.22 : 1.45, 0x2A1A00);
        l.elipse(10.6, 6.6 + dy, 1.0, parpadea ? 0.22 : 1.45, 0x2A1A00);
        double sonrisaR = f == 5 ? 4.1 : 3.6;
        l.arco(8, 8.4 + dy, sonrisaR, 1.4, 28, 152, 0x2A1A00);
    }

    private static void pulgar(Lienzo l, int f) {
        double[] sube = {0, -0.55, -0.95, -0.55, 0, 0.35};
        double dy = sube[f];
        int piel = 0xFFB066;
        int pielSombra = 0xD9822E;
        // Manga y puño.
        l.rect(2.4, 8.6 + dy, 3.4, 5.8, AZUL);
        l.rect(5.5, 8.6 + dy, 1.1, 5.8, BLANCO);
        // Puño con sombra desplazada para dar volumen.
        l.rectRedondeado(6.7, 7.9 + dy, 6.9, 6.7, 1.7, pielSombra);
        l.rectRedondeado(6.4, 7.6 + dy, 6.9, 6.7, 1.7, piel);
        // Pulgar levantado: tallo y punta redonda.
        l.rectRedondeado(6.1, 3.4 + dy, 2.9, 5.4, 1.45, pielSombra);
        l.rectRedondeado(5.85, 3.2 + dy, 2.9, 5.4, 1.45, piel);
        // Dedos doblados: separaciones sobre el puño.
        for (int i = 0; i < 3; i++) {
            double x = 9.6 + i * 1.55;
            l.linea(x, 8.3 + dy, x, 11.0 + dy, 0.7, 0xA85A1A);
        }
        l.linea(9.2, 11.3 + dy, 13.0, 11.3 + dy, 0.7, 0xA85A1A);
    }

    private static void cafe(Lienzo l, int f, int total) {
        // Vapor: dos ondas que suben y se desvanecen.
        for (int onda = 0; onda < 2; onda++) {
            double baseX = onda == 0 ? 6.3 : 9.7;
            double fase = f * 2 * Math.PI / total + onda * 2.1;
            double[] pts = new double[10];
            for (int i = 0; i < 5; i++) {
                double t = i / 4.0;
                pts[i * 2] = baseX + Math.sin(fase + t * 4.2) * 0.75;
                pts[i * 2 + 1] = 5.7 - t * 3.9;
            }
            l.polilinea(pts, 1.05, atenuar(0xBFEFFF, 0.65 + 0.35
                    * Math.sin(fase + 1.2) * 0.5 + 0.225), false);
        }
        // Asa, taza, café y platillo.
        l.arco(12.7, 10.2, 2.15, 1.3, -72, 72, 0xF2F2F2);
        l.poligono(new double[]{3.3, 7.0, 12.7, 7.0, 11.6, 13.7, 4.4, 13.7},
                0xF2F2F2);
        l.poligono(new double[]{3.95, 9.6, 12.05, 9.6, 11.75, 11.7, 4.25, 11.7},
                NARANJA);
        l.elipse(8, 7.0, 4.7, 1.05, 0x7A3B12);
        l.elipse(8, 14.45, 5.4, 0.8, 0x9FB6C9);
    }

    private static void giro(Lienzo l, int f, int total) {
        // Tallo vertical a la derecha, curva por arriba y punta hacia
        // abajo a la izquierda: la señal de giro en U.
        double cx = 8, cy = 8.8, r = 5.1;
        l.linea(cx + r, cy, cx + r, 14.9, 2.9, atenuar(VERDE, 0.5));
        l.arco(cx, cy, r, 2.9, 180, 360, atenuar(VERDE, 0.5));
        // Tramo brillante que recorre la curva.
        double avance = (double) f / (total - 1);
        double fin = 360 - avance * 150;
        l.arco(cx, cy, r, 2.9, Math.max(180, fin - 55), Math.min(360, fin + 12),
                VERDE_CLARO);
        if (avance > 0.55) {
            l.linea(cx + r, cy, cx + r, 14.9, 2.9, VERDE_CLARO);
        }
        // Punta de flecha hacia abajo, pulsa al llegar la luz.
        double pulso = f >= total - 2 ? 1.14 : 1.0;
        l.poligono(escalar(new double[]{cx - r, 13.1, cx - r - 2.45, 9.2,
                cx - r + 2.45, 9.2}, cx - r, 10.8, pulso), VERDE);
    }

    private static void prohibido(Lienzo l, int f) {
        // Coche blanco de frente dentro del círculo tachado.
        l.rectRedondeado(5.3, 5.7, 5.4, 3.1, 1.0, BLANCO);
        l.rectRedondeado(5.95, 6.3, 4.1, 1.9, 0.7, 0x334455);
        l.rectRedondeado(3.9, 8.4, 8.2, 3.3, 1.0, BLANCO);
        int faros = f % 3 == 2 ? 0x8A7A3A : 0xFFF6C8;
        l.circulo(5.0, 10.0, 0.75, faros);
        l.circulo(11.0, 10.0, 0.75, faros);
        l.circulo(5.2, 12.0, 1.05, 0x222222);
        l.circulo(10.8, 12.0, 1.05, 0x222222);
        double pulso = new double[]{1.0, 0.78, 0.58, 0.78, 1.0, 0.78}[f];
        int rojo = atenuar(ROJO, pulso);
        l.anillo(8, 8, 6.4, 2.5, rojo);
        l.linea(3.5, 3.5, 12.5, 12.5, 2.5, rojo);
    }

    private static void ecualizador(Lienzo l, int f) {
        int n = Math.max(3, (int) (l.anchoU / 2.9));
        double paso = l.anchoU / n;
        double base = 14.8;
        for (int i = 0; i < n; i++) {
            double h = 8.6 + 4.4 * Math.sin(f * 1.35 + i * 1.65)
                    + 1.5 * Math.sin(f * 2.9 + i * 0.7);
            h = Math.max(3.0, Math.min(13.4, h));
            double x = paso * i + (paso - 1.95) / 2;
            // Bloques apilados: verde, amarillo y rojo según la altura.
            for (double y = base; y > base - h; y -= 1.75) {
                double frac = (base - y) / 13.2;
                int color = frac < 0.52 ? VERDE
                        : frac < 0.78 ? AMARILLO : ROJO;
                l.rect(x, y - 1.4, 1.95, 1.4, color);
            }
        }
    }

    private static void llama(Lienzo l, int f, int total) {
        double fase = f * 2 * Math.PI / total;
        double balanceo = Math.sin(fase) * 1.5;
        double altura = 1 + 0.05 * Math.sin(fase + 1.1);
        l.poligono(suavizar(formaLlama(8, 14.5, 1.0, balanceo, altura)),
                NARANJA);
        l.poligono(suavizar(formaLlama(8, 14.5, 0.68, balanceo * 0.75,
                altura)), AMARILLO);
        l.poligono(suavizar(formaLlama(8, 14.5, 0.40, balanceo * 0.5,
                altura)), 0xFFF3B0);
        // Chispas que suben por los lados.
        double sube = (f % 3) / 3.0;
        l.circulo(3.1, 11.5 - sube * 5, 0.5, AMBAR);
        l.circulo(12.9, 12.8 - ((f + 1) % 3) / 3.0 * 5, 0.5, AMBAR);
    }

    /** Contorno de gota de llama anclado en la base, punta balanceándose. */
    private static double[] formaLlama(double cx, double baseY, double escala,
                                       double balanceo, double altura) {
        double[][] puntos = {
                {0, -12.9}, {2.4, -9.6}, {4.1, -6.2}, {4.0, -3.0},
                {2.3, -0.7}, {0, 0}, {-2.3, -0.7}, {-4.0, -3.0},
                {-4.1, -6.2}, {-2.4, -9.6}};
        double[] salida = new double[puntos.length * 2];
        for (int i = 0; i < puntos.length; i++) {
            double t = -puntos[i][1] / 12.9; // 0 en la base, 1 en la punta
            salida[i * 2] = cx + (puntos[i][0] + balanceo * t * t) * escala;
            salida[i * 2 + 1] = baseY + puntos[i][1] * escala * altura;
        }
        return salida;
    }

    private static void copo(Lienzo l, int f, int total) {
        // 8 fotogramas x 7.5 grados = 60: simetría de 6 brazos, sin salto.
        double rot = f * 60.0 / total;
        int hielo = 0x9FE8FF;
        for (int brazo = 0; brazo < 6; brazo++) {
            double a = Math.toRadians(rot + brazo * 60);
            double dx = Math.cos(a), dy = Math.sin(a);
            l.linea(8, 8, 8 + dx * 6.5, 8 + dy * 6.5, 1.2, hielo);
            for (double[] rama : new double[][]{{3.3, 1.9}, {4.9, 1.45}}) {
                for (int lado = -1; lado <= 1; lado += 2) {
                    double ba = a + lado * Math.toRadians(42);
                    double bx = 8 + dx * rama[0], by = 8 + dy * rama[0];
                    l.linea(bx, by, bx + Math.cos(ba) * rama[1],
                            by + Math.sin(ba) * rama[1], 1.0, hielo);
                }
            }
            l.circulo(8 + dx * 6.7, 8 + dy * 6.7, 0.6, BLANCO);
        }
        l.circulo(8, 8, 1.25, BLANCO);
        if (f % 2 == 0) {
            l.destello(2.2, 13.6, 1.0, hielo);
            l.destello(13.8, 2.4, 1.0, hielo);
        }
    }

    private static void balon(Lienzo l, int f, int total) {
        double bote = Math.abs(Math.sin(f * Math.PI / total * 2)) * -0.7;
        double cy = 8.1 + bote;
        l.elipse(8, 15.1, 4.6 + bote * 1.6, 0.65, 0x333333);
        l.circulo(8, cy, 6.7, 0xF07D18);
        int costura = 0x40200A;
        double desp = Math.sin(f * 2 * Math.PI / total) * 1.7;
        // Costuras recortadas al círculo: se muestrean dentro de él.
        l.polilinea(puntosElipse(8 + desp, cy, 2.7, 6.7), 1.1, costura, true);
        l.polilinea(puntosElipse(8 - 7.6 + desp, cy, 6.7, 6.7), 0.95,
                costura, false);
        l.polilinea(puntosElipse(8 + 7.6 + desp, cy, 6.7, 6.7), 0.95,
                costura, false);
        double medio = Math.sqrt(Math.max(0, 6.7 * 6.7 - 0));
        l.linea(8 - medio + 0.2, cy, 8 + medio - 0.2, cy, 1.1, costura);
        l.elipse(5.4, cy - 3.6, 1.5, 0.9, 0xFFB066);
        // Repintar fuera del balón lo que las costuras laterales saquen.
        l.fueraDeCirculo(8, cy, 6.7);
    }

    private static double[] puntosElipse(double cx, double cy, double rx,
                                         double ry) {
        int n = 28;
        double[] pts = new double[n * 2];
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            pts[i * 2] = cx + Math.cos(a) * rx;
            pts[i * 2 + 1] = cy + Math.sin(a) * ry;
        }
        return pts;
    }

    private static void nota(Lienzo l, int f) {
        double[] sube = {0, -0.7, -1.15, -0.7, 0, 0.4};
        double dy = sube[f];
        // Doble corchea: dos cabezas, dos tallos y la barra que los une.
        l.poligono(new double[]{6.1, 4.2 + dy, 12.8, 2.9 + dy,
                12.8, 5.1 + dy, 6.1, 6.4 + dy}, ROSA);
        l.linea(6.1, 12.2 + dy, 6.1, 5.2 + dy, 1.5, ROSA);
        l.linea(12.8, 10.9 + dy, 12.8, 3.9 + dy, 1.5, ROSA);
        l.elipse(4.7, 12.5 + dy, 2.35, 1.7, ROSA);
        l.elipse(11.4, 11.2 + dy, 2.35, 1.7, 0xFF77C2);
        // Notita cian que flota y se apaga.
        double t = f / 5.0;
        int color = atenuar(CIAN, 1 - t * 0.65);
        double nx = 13.6, ny = 12.6 - t * 6.5;
        l.elipse(nx, ny, 1.25, 0.95, color);
        l.linea(nx + 1.1, ny, nx + 1.1, ny - 3.2, 0.95, color);
    }

    private static void bateria(Lienzo l, int f) {
        double w = l.anchoU;
        double x0 = 1.4, anchoCuerpo = w - 4.6;
        l.rectRedondeado(x0, 4.0, anchoCuerpo, 8.0, 1.5, BLANCO);
        l.rectRedondeado(x0 + 1.35, 5.35, anchoCuerpo - 2.7, 5.3, 0.9, NEGRO);
        l.rect(x0 + anchoCuerpo + 0.55, 6.1, 1.7, 3.8, BLANCO);
        int nivel = Math.min(4, f + 1); // 1,2,3,4,4,4
        int[] colores = {ROJO, NARANJA, AMARILLO, VERDE};
        double dentroX = x0 + 1.7, dentroW = anchoCuerpo - 3.4;
        double segW = dentroW / 4;
        for (int i = 0; i < nivel; i++) {
            l.rect(dentroX + i * segW + 0.45, 5.85, segW - 0.9, 4.3,
                    colores[nivel - 1]);
        }
        if (f >= 4) { // llena: rayo parpadeante
            double cx = x0 + anchoCuerpo / 2;
            int rayo = f == 4 ? BLANCO : AMARILLO;
            l.poligono(new double[]{cx + 1.5, 2.0, cx - 2.3, 8.7,
                    cx - 0.2, 8.7, cx - 1.5, 14.0, cx + 2.5, 7.1,
                    cx + 0.3, 7.1}, rayo);
        }
    }

    private static void ojo(Lienzo l, int f) {
        double cx = l.anchoU / 2;
        double rx = Math.min(l.anchoU / 2 - 0.8, 11.5);
        double[] mirada = {0, 2.4, 3.6, 1.2, -1.8, -3.6, -1.2, 0};
        double apertura = f == 6 ? 0.14 : 1.0;
        double ry = 6.0 * apertura;
        // Almendra del ojo.
        int n = 24;
        double[] pts = new double[(n + 1) * 2 * 2];
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            double x = cx - rx + 2 * rx * t;
            double curva = Math.pow(Math.sin(Math.PI * t), 0.75);
            pts[i * 2] = x;
            pts[i * 2 + 1] = 8 - ry * curva;
            pts[(2 * n + 1 - i) * 2] = x;
            pts[(2 * n + 1 - i) * 2 + 1] = 8 + ry * curva;
        }
        l.poligono(pts, BLANCO);
        if (apertura > 0.5) {
            double ix = cx + mirada[f] * Math.min(1, rx / 10);
            l.circulo(ix, 8, 3.45, AZUL);
            l.circulo(ix, 8, 1.75, NEGRO);
            l.circulo(ix - 1.0, 6.8, 0.62, BLANCO);
        } else {
            // Rectángulo y no línea: en zonas muy pequeñas una línea
            // fina puede caer entre dos filas y desaparecer.
            l.rect(cx - rx * 0.82, 7.0, rx * 1.64, 2.0, 0x557799);
        }
    }

    private static void check(Lienzo l, int f) {
        double[] barrido = {80, 170, 260, 360, 360, 360};
        double[] avance = {0.22, 0.52, 0.82, 1, 1, 1};
        int verde = f == 5 ? VERDE_CLARO : VERDE;
        if (barrido[f] >= 360) {
            l.anillo(8, 8, 6.6, 2.1, verde);
        } else {
            l.arco(8, 8, 6.6, 2.1, 270, 270 + barrido[f], verde);
        }
        l.polilineaParcial(new double[]{4.3, 8.6, 7.0, 11.6, 12.1, 4.9},
                2.6, VERDE_CLARO, avance[f]);
    }

    private static void cruzMedica(Lienzo l, int f) {
        // Pulso suave: uno fuerte haría saltar el grosor de la cruz
        // de 2 a 4 píxeles por la cuantización a 16 de alto.
        double pulso = 1 + 0.02 * Math.sin(f * Math.PI / 3);
        double mitad = 6.1 * pulso;
        double brillo = new double[]{0.82, 1.0, 1.0, 0.82, 0.66, 0.82}[f];
        l.rectRedondeado(8 - mitad, 8 - mitad, mitad * 2, mitad * 2,
                2.7 * pulso, atenuar(0xE8112D, brillo));
        double brazo = 1.55 * pulso, largo = 4.1 * pulso;
        int blanco = f % 2 == 0 ? BLANCO : 0xFFE3E8;
        l.rect(8 - brazo, 8 - largo, brazo * 2, largo * 2, blanco);
        l.rect(8 - largo, 8 - brazo, largo * 2, brazo * 2, blanco);
    }

    // ------------------------------------------------------------------
    // Utilidades de puntos.
    // ------------------------------------------------------------------

    /** Escala unos puntos (x,y,...) alrededor de un centro. */
    private static double[] escalar(double[] pts, double cx, double cy,
                                    double factor) {
        double[] salida = new double[pts.length];
        for (int i = 0; i < pts.length; i += 2) {
            salida[i] = cx + (pts[i] - cx) * factor;
            salida[i + 1] = cy + (pts[i + 1] - cy) * factor;
        }
        return salida;
    }

    /** Suaviza un contorno cerrado con Catmull-Rom (4 puntos por tramo). */
    private static double[] suavizar(double[] pts) {
        int n = pts.length / 2;
        double[] salida = new double[n * 4 * 2];
        for (int i = 0; i < n; i++) {
            double[] p0 = punto(pts, (i - 1 + n) % n);
            double[] p1 = punto(pts, i);
            double[] p2 = punto(pts, (i + 1) % n);
            double[] p3 = punto(pts, (i + 2) % n);
            for (int k = 0; k < 4; k++) {
                double t = k / 4.0, t2 = t * t, t3 = t2 * t;
                for (int c = 0; c < 2; c++) {
                    salida[(i * 4 + k) * 2 + c] = 0.5 * ((2 * p1[c])
                            + (-p0[c] + p2[c]) * t
                            + (2 * p0[c] - 5 * p1[c] + 4 * p2[c] - p3[c]) * t2
                            + (-p0[c] + 3 * p1[c] - 3 * p2[c] + p3[c]) * t3);
                }
            }
        }
        return salida;
    }

    private static double[] punto(double[] pts, int i) {
        return new double[]{pts[i * 2], pts[i * 2 + 1]};
    }

    // ------------------------------------------------------------------
    // Lienzo: primitivas con relleno en unidades de diseño.
    // Cada forma se evalúa en el centro de cada píxel de su caja.
    // ------------------------------------------------------------------
    private static final class Lienzo {
        final int ancho;
        final int alto;
        final int[] pixeles;
        final double anchoU;
        private final double u;   // píxeles por unidad
        private final double ox;  // origen del diseño, en píxeles
        private final double oy;

        Lienzo(int ancho, int alto, boolean ancha) {
            this.ancho = ancho;
            this.alto = alto;
            this.pixeles = new int[ancho * alto];
            if (ancha) {
                this.u = alto / 16.0;
                this.ox = 0;
                this.oy = 0;
                this.anchoU = ancho / this.u;
            } else {
                this.u = Math.min(ancho, alto) / 16.0;
                this.ox = (ancho - 16 * this.u) / 2;
                this.oy = (alto - 16 * this.u) / 2;
                this.anchoU = 16;
            }
        }

        private interface Forma {
            boolean dentro(double x, double y);
        }

        private void pintar(double x0, double y0, double x1, double y1,
                            int color, Forma forma) {
            int i0 = Math.max(0, (int) Math.floor(ox + x0 * u));
            int i1 = Math.min(ancho - 1, (int) Math.ceil(ox + x1 * u));
            int j0 = Math.max(0, (int) Math.floor(oy + y0 * u));
            int j1 = Math.min(alto - 1, (int) Math.ceil(oy + y1 * u));
            for (int j = j0; j <= j1; j++) {
                double y = (j + 0.5 - oy) / u;
                for (int i = i0; i <= i1; i++) {
                    double x = (i + 0.5 - ox) / u;
                    if (forma.dentro(x, y)) {
                        pixeles[j * ancho + i] = color & 0xFFFFFF;
                    }
                }
            }
        }

        void rect(double x, double y, double an, double al, int color) {
            pintar(x, y, x + an, y + al, color,
                    (px, py) -> px >= x && px < x + an && py >= y && py < y + al);
        }

        void rectRedondeado(double x, double y, double an, double al,
                            double r, int color) {
            r = Math.min(r, Math.min(an, al) / 2);
            double rr = r;
            pintar(x, y, x + an, y + al, color, (px, py) -> {
                double qx = Math.max(x + rr, Math.min(px, x + an - rr));
                double qy = Math.max(y + rr, Math.min(py, y + al - rr));
                double dx = px - qx, dy = py - qy;
                return dx * dx + dy * dy <= rr * rr;
            });
        }

        void elipse(double cx, double cy, double rx, double ry, int color) {
            pintar(cx - rx, cy - ry, cx + rx, cy + ry, color, (px, py) -> {
                double dx = (px - cx) / rx, dy = (py - cy) / ry;
                return dx * dx + dy * dy <= 1;
            });
        }

        void circulo(double cx, double cy, double r, int color) {
            elipse(cx, cy, r, r, color);
        }

        void anillo(double cx, double cy, double r, double grosor, int color) {
            double ext = r + grosor / 2;
            pintar(cx - ext, cy - ext, cx + ext, cy + ext, color, (px, py) -> {
                double d = Math.hypot(px - cx, py - cy);
                return Math.abs(d - r) <= grosor / 2;
            });
        }

        /**
         * Arco en grados de pantalla: 0 = este, 90 = sur, 180 = oeste,
         * 270 = norte; crece en el sentido de las agujas del reloj.
         * desde puede ser menor que 0 o hasta mayor que 360.
         */
        void arco(double cx, double cy, double r, double grosor,
                  double desde, double hasta, int color) {
            double ext = r + grosor / 2;
            pintar(cx - ext, cy - ext, cx + ext, cy + ext, color, (px, py) -> {
                double d = Math.hypot(px - cx, py - cy);
                if (Math.abs(d - r) > grosor / 2) {
                    return false;
                }
                double ang = Math.toDegrees(Math.atan2(py - cy, px - cx));
                while (ang < desde) {
                    ang += 360;
                }
                while (ang >= desde + 360) {
                    ang -= 360;
                }
                return ang <= hasta;
            });
        }

        void linea(double x1, double y1, double x2, double y2,
                   double grosor, int color) {
            double m = grosor / 2;
            pintar(Math.min(x1, x2) - m, Math.min(y1, y2) - m,
                    Math.max(x1, x2) + m, Math.max(y1, y2) + m, color,
                    (px, py) -> distanciaSegmento(px, py, x1, y1, x2, y2) <= m);
        }

        void polilinea(double[] pts, double grosor, int color, boolean cerrar) {
            int n = pts.length / 2;
            int tramos = cerrar ? n : n - 1;
            for (int i = 0; i < tramos; i++) {
                int j = (i + 1) % n;
                linea(pts[i * 2], pts[i * 2 + 1], pts[j * 2], pts[j * 2 + 1],
                        grosor, color);
            }
        }

        /** Polilínea dibujada solo hasta la fracción indicada de su largo. */
        void polilineaParcial(double[] pts, double grosor, int color,
                              double fraccion) {
            int n = pts.length / 2;
            double total = 0;
            for (int i = 0; i < n - 1; i++) {
                total += Math.hypot(pts[i * 2 + 2] - pts[i * 2],
                        pts[i * 2 + 3] - pts[i * 2 + 1]);
            }
            double queda = total * Math.max(0, Math.min(1, fraccion));
            for (int i = 0; i < n - 1 && queda > 0; i++) {
                double x1 = pts[i * 2], y1 = pts[i * 2 + 1];
                double x2 = pts[i * 2 + 2], y2 = pts[i * 2 + 3];
                double largo = Math.hypot(x2 - x1, y2 - y1);
                double t = largo == 0 ? 0 : Math.min(1, queda / largo);
                linea(x1, y1, x1 + (x2 - x1) * t, y1 + (y2 - y1) * t,
                        grosor, color);
                queda -= largo;
            }
        }

        void poligono(double[] pts, int color) {
            double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE;
            double x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
            for (int i = 0; i < pts.length; i += 2) {
                x0 = Math.min(x0, pts[i]);
                x1 = Math.max(x1, pts[i]);
                y0 = Math.min(y0, pts[i + 1]);
                y1 = Math.max(y1, pts[i + 1]);
            }
            int n = pts.length / 2;
            pintar(x0, y0, x1, y1, color, (px, py) -> {
                boolean dentro = false;
                for (int i = 0, j = n - 1; i < n; j = i++) {
                    double xi = pts[i * 2], yi = pts[i * 2 + 1];
                    double xj = pts[j * 2], yj = pts[j * 2 + 1];
                    if ((yi > py) != (yj > py)
                            && px < (xj - xi) * (py - yi) / (yj - yi) + xi) {
                        dentro = !dentro;
                    }
                }
                return dentro;
            });
        }

        void estrella(double cx, double cy, double rExt, double rInt,
                      double rotGrados, int color) {
            double[] pts = new double[20];
            for (int i = 0; i < 10; i++) {
                double r = i % 2 == 0 ? rExt : rInt;
                double a = Math.toRadians(rotGrados - 90 + i * 36);
                pts[i * 2] = cx + Math.cos(a) * r;
                pts[i * 2 + 1] = cy + Math.sin(a) * r;
            }
            poligono(pts, color);
        }

        /** Corazón por su curva implícita clásica, relleno. */
        void corazon(double cx, double cy, double escala, int color) {
            pintar(cx - escala * 1.25, cy - escala * 1.35,
                    cx + escala * 1.25, cy + escala * 1.35, color, (px, py) -> {
                double x = (px - cx) / escala;
                double y = -(py - cy) / escala + 0.12;
                double t = x * x + y * y - 1;
                return t * t * t - x * x * y * y * y <= 0;
            });
        }

        /** Destello de cuatro puntas (un + con centro). */
        void destello(double cx, double cy, double r, int color) {
            linea(cx - r, cy, cx + r, cy, 0.95, color);
            linea(cx, cy - r, cx, cy + r, 0.95, color);
            circulo(cx, cy, 0.55, color);
        }

        /** Apaga todo lo que quede fuera del círculo (recorte). */
        void fueraDeCirculo(double cx, double cy, double r) {
            for (int j = 0; j < alto; j++) {
                double y = (j + 0.5 - oy) / u;
                for (int i = 0; i < ancho; i++) {
                    double x = (i + 0.5 - ox) / u;
                    if (Math.hypot(x - cx, y - cy) > r + 0.35) {
                        pixeles[j * ancho + i] = 0;
                    }
                }
            }
        }

        private static double distanciaSegmento(double px, double py,
                                                double x1, double y1,
                                                double x2, double y2) {
            double dx = x2 - x1, dy = y2 - y1;
            double largo2 = dx * dx + dy * dy;
            double t = largo2 == 0 ? 0
                    : Math.max(0, Math.min(1,
                            ((px - x1) * dx + (py - y1) * dy) / largo2));
            return Math.hypot(px - (x1 + t * dx), py - (y1 + t * dy));
        }
    }
}
