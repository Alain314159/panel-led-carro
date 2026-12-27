package zorvanx.panelled;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;

import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Calendar;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Panel LED Carro: controla un panel LED flexible tipo iPixel Color por
 * Bluetooth, sin internet ni cuentas. Protocolo de pypixelcolor (MIT).
 *
 * v1.2: la conexión se recupera sola de un error 133 (reintentos completos
 * con esperas crecientes, identidad de conexión en cada callback,
 * descubrimiento antes que MTU, FA02/FA03 en cualquier servicio), envíos
 * serializados en una cola, ACK interpretado por código, contraseña del
 * panel, mensajes guardados, vista previa, reloj, arcoíris y espejo.
 */
public class MainActivity extends Activity {

    private static final UUID ESCRITURA = UUID.fromString("0000fa02-0000-1000-8000-00805f9b34fb");
    private static final UUID NOTIFICACIONES = UUID.fromString("0000fa03-0000-1000-8000-00805f9b34fb");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final int CODIGO_PERMISOS = 1;
    private static final int MAX_INTENTOS_MANUAL = 5;
    private static final int MAX_INTENTOS_AUTO = 3;
    private static final long[] ESPERAS_MS = {1000, 2000, 4000, 8000};

    private static final String[] NOMBRES_COLOR = {
            "Rojo", "Verde", "Azul", "Amarillo", "Cian", "Magenta", "Blanco", "Naranja",
            "Arcoíris por letra", "Arcoíris del panel"};
    private static final int[] VALORES_COLOR = {
            0xFF0000, 0x00FF00, 0x0066FF, 0xFFFF00, 0x00FFFF, 0xFF00FF, 0xFFFFFF, 0xFF8000,
            0xFFFFFF, 0xFFFFFF};
    private static final String[] NOMBRES_EFECTO = {
            "Desplazamiento a la izquierda", "Fijo", "Desplazamiento a la derecha",
            "Parpadeo", "Respiración", "Nieve", "Láser"};
    private static final int[] VALORES_EFECTO = {
            Protocolo.EFECTO_IZQUIERDA, Protocolo.EFECTO_FIJO, Protocolo.EFECTO_DERECHA,
            Protocolo.EFECTO_PARPADEO, Protocolo.EFECTO_RESPIRACION,
            Protocolo.EFECTO_NIEVE, Protocolo.EFECTO_LASER};
    private static final String[] TAMANOS = {
            "Automático (detectar del panel)", "16 de alto × 64", "16 de alto × 96",
            "16 de alto × 128", "32 de alto × 128"};
    private static final int[] ANCHOS_TAMANO = {64, 64, 96, 128, 128};

    private final Handler principal = new Handler(Looper.getMainLooper());
    private final ExecutorService colaEnvios = Executors.newSingleThreadExecutor();
    private BluetoothAdapter adaptador;
    private BluetoothLeScanner escaner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic caracteristicaEscritura;
    private volatile int tamanoTrozo = 20;
    private volatile boolean conectado = false;
    private volatile boolean conexionEnCurso = false;
    private volatile boolean descubrimientoHecho = false;
    private volatile boolean descriptorListo = false;
    private volatile boolean mtuPendiente = false;
    private volatile int intentosDescubrir = 0;
    private volatile String pasoConexion = "";
    private volatile int generacion = 0;
    private volatile int generacionEscaneo = 0;
    private volatile int intentoConexion = 0;
    private volatile int maxIntentosEpisodio = MAX_INTENTOS_MANUAL;
    private volatile int episodiosReconectar = 0;
    private volatile boolean pararTodo = false;
    private volatile boolean buscando = false;
    private volatile boolean escaneoDirigido = false;
    private volatile long inicioIntentoMs = 0;
    private BluetoothDevice dispositivoObjetivo;
    private String nombreObjetivo;
    private final List<Runnable> temporizadores = new ArrayList<>();
    private volatile int altoDetectado = 16;
    private volatile int anchoDetectado = 64;
    private volatile int altoPanelDetectado = 16;
    private volatile boolean tamanoDetectado = false;
    private volatile boolean panelProtegido = false;
    private String ultimoTextoProbado = "";
    private volatile boolean envioEnCurso = false;

    private volatile CountDownLatch esperaEscritura;
    private volatile CountDownLatch esperaAck;
    private volatile CountDownLatch esperaInfo;
    private volatile byte[] ultimaRespuestaInfo;
    private volatile int estadoUltimaEscritura = BluetoothGatt.GATT_SUCCESS;
    private volatile int codigoAckRecibido = -99;

    private TextView estado;
    private TextView indicador;
    private EditText campoTexto;
    private VistaPreviaPanel vistaPrevia;
    private TextView notaVistaPrevia;
    private int indiceColor = 0;
    private int indiceEfecto = 0;
    private int indiceTamano = 0;
    private int ranuraEnviar = 0;
    private int ranuraCrear = 0;
    private int indiceMostrar = 0;
    private int indiceReloj = 0;
    private int seccionActual = 0;
    private boolean restaurando = false;
    private LinearLayout[] secciones;
    private ScrollView[] desplazamientos;
    private Button[] botonesPestana;
    private Button[] chipsColor;
    private Button[] chipsEfecto;
    private Button[] chipsRanura;
    private Button[] chipsRanuraCrear;
    private Button[] chipsMostrar;
    private Button[] chipsTamano;
    private Button[] chipsReloj;
    private Button[] chipsColorDibujo;
    private final Button[] botonesEnLista = new Button[Mensajes.TOTAL];
    private Switch casillaEspejo;
    private Switch casillaFondo;
    private Switch casillaFecha;
    private Switch casillaOrientacion;
    private Switch casillaEnviarAlConectar;
    private Button botonDia;
    private Button botonNoche;
    private Button botonOlvidar;
    private SeekBar barraDia;
    private SeekBar barraNoche;
    private TextView etiquetaDia;
    private TextView etiquetaNoche;
    private int brilloDia = 85;
    private int brilloNoche = 15;
    // Lista en bucle
    private ListaMixta lista = ListaMixta.desdeTexto("",
            ListaReproduccion.SEGUNDOS_DEFECTO);
    private TextView etiquetaLista;
    private TextView etiquetaSegundosLista;
    private SeekBar barraSegundosLista;
    private Button botonListaIniciar;
    private Button botonListaPausar;
    private Button botonListaParar;
    private Runnable temporizadorLista;
    private volatile int generacionLista = 0;
    // Crear: imagen y dibujo
    private VistaPreviaPanel vistaPreviaCrear;
    private TextView notaCrear;
    private VistaDibujo vistaDibujo;
    private Dibujo dibujo = new Dibujo(64, 16);
    private Button botonLapiz;
    private Button botonBorrador;
    private Button botonCubo;
    private Button botonEnviarImagen;
    private Button botonEnviarDibujo;
    private int[] imagenPixeles;
    private int imagenAncho;
    private int imagenAlto;
    private String ultimoContenidoProbado = "";
    private byte[] gifBytes;
    private int gifAncho;
    private int gifAlto;
    // GIF + texto (1.4)
    private EditText campoTextoGif;
    private Button[] chipsPlantilla;
    private Button[] chipsAnimacion;
    private Button[] chipsFuenteGif;
    private Button[] chipsColorGif;
    private Button[] chipsMovimientoGif;
    private Button[] chipsLadoGif;
    private Button[] chipsAnchoZona;
    private SeekBar barraVelocidadGif;
    private TextView etiquetaVelocidadGif;
    private TextView notaGif;
    private Button botonEnviarGifTexto;
    private String animacionElegida = "taxi";
    private String plantillaElegida = "taxi-libre";
    private int colorTextoGif = 0xFFFF00;
    private int indiceMovimientoGif = 1;
    private int ladoAnimacionGif = 0;
    private int anchoZonaGif = 32;
    private boolean fuenteUsuarioGif = false;
    private int[] imagenOrigenPixeles;
    private int imagenOrigenAncho;
    private int imagenOrigenAlto;
    private List<int[]> gifOrigenFotogramas;
    private int gifOrigenAncho;
    private int gifOrigenAlto;
    private int gifOrigenRetardoMs = 100;
    private final Map<String, ArchivoSesion> contenidosSesion = new HashMap<>();
    private int contadorSesion = 0;

    private static final class ArchivoSesion {
        final byte[] archivo;
        final boolean gif;
        final String que;
        ArchivoSesion(byte[] archivo, boolean gif, String que) {
            this.archivo = archivo;
            this.gif = gif;
            this.que = que;
        }
    }
    private static final int CODIGO_IMAGEN = 2;
    private SeekBar barraVelocidad;
    private TextView etiquetaVelocidad;
    private SeekBar barraBrillo;
    private TextView etiquetaBrillo;
    private Button botonBuscar;
    private Button botonDesconectar;
    private Button botonEnviar;
    private final Button[] botonesMensaje = new Button[Mensajes.TOTAL];
    private ListView listaDispositivos;
    private ArrayAdapter<String> adaptadorLista;
    private final List<BluetoothDevice> dispositivos = new ArrayList<>();
    private SharedPreferences preferencias;
    private Mensajes.Almacen almacenMensajes;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferencias = getSharedPreferences("panel", MODE_PRIVATE);
        almacenMensajes = new Mensajes.Almacen() {
            @Override public String leer(String clave, String defecto) {
                return preferencias.getString(clave, defecto);
            }
            @Override public void escribir(String clave, String valor) {
                preferencias.edit().putString(clave, valor).apply();
            }
            @Override public void borrar(String clave) {
                preferencias.edit().remove(clave).apply();
            }
        };
        BluetoothManager gestor = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        adaptador = (gestor != null) ? gestor.getAdapter() : null;
        getWindow().setStatusBarColor(COLOR_FONDO);
        getWindow().setNavigationBarColor(Color.rgb(16, 21, 29));
        lista = ListaMixta.desdeTexto(
                preferencias.getString("lista_orden", ""),
                preferencias.getInt("lista_segundos", ListaReproduccion.SEGUNDOS_DEFECTO));
        dibujo = Dibujo.desdeTexto(preferencias.getString("dibujo_guardado", null), 64, 16);
        brilloDia = acotar(preferencias.getInt("brillo_dia", 85), 100);
        brilloNoche = acotar(preferencias.getInt("brillo_noche", 15), 100);
        construirInterfaz();
        restaurarPreferencias();
        refrescarMensajes();
        actualizarVistaPrevia();
        actualizarIndicador();
        if (adaptador == null) {
            ponerEstado("Este teléfono no tiene Bluetooth. La app no puede funcionar.");
        } else if (preferencias.getString("direccion_panel", null) != null
                && tienePermisos() && adaptador.isEnabled()) {
            ponerEstado("Buscando tu panel guardado para conectar solo…");
            principal.postDelayed(() -> buscarPanel(true), 600);
        } else {
            ponerEstado("Enciende el panel y toca «Buscar panel».\n"
                    + "El panel suele llamarse LED_BLE_…");
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        guardarPreferencias();
    }

    @Override
    protected void onDestroy() {
        pararTodo = true;
        generacionLista++;
        if (temporizadorLista != null) {
            principal.removeCallbacks(temporizadorLista);
        }
        generacion++;
        generacionEscaneo++;
        cancelarTemporizadores();
        detenerBusqueda();
        colaEnvios.shutdownNow();
        if (gatt != null) {
            try {
                gatt.disconnect();
            } catch (Exception ignorado) {
                // Se cierra igual.
            }
            gatt.close();
            gatt = null;
        }
        super.onDestroy();
    }

    // ---------- Interfaz (1.3: tema oscuro tipo tablero) ----------

    private static final int COLOR_FONDO = Color.rgb(11, 14, 19);
    private static final int COLOR_TARJETA = Color.rgb(23, 30, 41);
    private static final int COLOR_TARJETA_2 = Color.rgb(31, 40, 54);
    private static final int COLOR_BORDE = Color.rgb(43, 54, 72);
    private static final int COLOR_TEXTO = Color.rgb(242, 245, 249);
    private static final int COLOR_SUAVE = Color.rgb(169, 182, 198);
    private static final int COLOR_ACENTO = Color.rgb(255, 176, 32);
    private static final int COLOR_ACENTO_2 = Color.rgb(34, 211, 238);
    private static final int COLOR_OK = Color.rgb(52, 211, 153);
    private static final int COLOR_AVISO = Color.rgb(251, 191, 36);

    private int dp(int valor) {
        return Math.round(valor * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable fondo(int color, int radioDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radioDp));
        return d;
    }

    private GradientDrawable fondoBorde(int color, int radioDp, int borde) {
        GradientDrawable d = fondo(color, radioDp);
        d.setStroke(Math.max(1, dp(1)), borde);
        return d;
    }

    private void ponerIcono(Button boton, int recurso, int color) {
        try {
            android.graphics.drawable.Drawable icono = getDrawable(recurso);
            if (icono != null) {
                icono = icono.mutate();
                icono.setTint(color);
                int lado = dp(22);
                icono.setBounds(0, 0, lado, lado);
                boton.setCompoundDrawables(icono, null, null, null);
                boton.setCompoundDrawablePadding(dp(8));
            }
        } catch (Exception ignorado) {
            // Sin icono se sigue con texto.
        }
    }

    private TextView etiqueta(String texto) {
        TextView t = new TextView(this);
        t.setText(texto);
        t.setTextSize(13);
        t.setTextColor(COLOR_SUAVE);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, dp(14), 0, dp(6));
        return t;
    }

    private TextView nota(String texto) {
        TextView t = new TextView(this);
        t.setText(texto);
        t.setTextSize(12.5f);
        t.setTextColor(COLOR_SUAVE);
        t.setPadding(0, dp(4), 0, 0);
        return t;
    }

    private TextView tituloTarjeta(String texto, int icono) {
        TextView t = new TextView(this);
        t.setText(texto);
        t.setTextSize(16);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextColor(COLOR_TEXTO);
        try {
            android.graphics.drawable.Drawable d = getDrawable(icono);
            if (d != null) {
                d = d.mutate();
                d.setTint(COLOR_ACENTO);
                d.setBounds(0, 0, dp(20), dp(20));
                t.setCompoundDrawables(d, null, null, null);
                t.setCompoundDrawablePadding(dp(8));
            }
        } catch (Exception ignorado) {
            // Solo texto.
        }
        t.setPadding(0, 0, 0, dp(4));
        return t;
    }

    private LinearLayout tarjeta() {
        LinearLayout tarjeta = new LinearLayout(this);
        tarjeta.setOrientation(LinearLayout.VERTICAL);
        tarjeta.setBackground(fondoBorde(COLOR_TARJETA, 20, COLOR_BORDE));
        tarjeta.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        tarjeta.setLayoutParams(params);
        return tarjeta;
    }

    private Button botonBase(String texto, int icono) {
        Button b = new Button(this);
        b.setText(texto);
        b.setAllCaps(false);
        b.setTextSize(15.5f);
        b.setMinHeight(dp(54));
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        b.setStateListAnimator(null);
        if (icono != 0) {
            ponerIcono(b, icono, COLOR_TEXTO);
        }
        return b;
    }

    private Button botonPrimario(String texto, int icono) {
        Button b = botonBase(texto, icono);
        b.setBackground(fondo(COLOR_ACENTO, 16));
        b.setTextColor(Color.rgb(26, 18, 0));
        if (icono != 0) {
            ponerIcono(b, icono, Color.rgb(26, 18, 0));
        }
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return b;
    }

    private Button botonSecundario(String texto, int icono) {
        Button b = botonBase(texto, icono);
        b.setBackground(fondoBorde(COLOR_TARJETA_2, 16, COLOR_BORDE));
        b.setTextColor(COLOR_TEXTO);
        return b;
    }

    private Button botonPeligro(String texto, int icono) {
        Button b = botonBase(texto, icono);
        b.setBackground(fondoBorde(Color.rgb(52, 22, 32), 16,
                Color.rgb(120, 40, 58)));
        b.setTextColor(Color.rgb(255, 170, 180));
        return b;
    }

    /** Chip seleccionable (color, efecto, tamaño, ranura…). */
    private Button chip(String texto) {
        Button b = new Button(this);
        b.setText(texto);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setMinHeight(dp(46));
        b.setMinWidth(0);
        b.setPadding(dp(14), dp(6), dp(14), dp(6));
        b.setStateListAnimator(null);
        pintarChip(b, false);
        return b;
    }

    private void pintarChip(Button b, boolean elegido) {
        if (elegido) {
            b.setBackground(fondoBorde(Color.rgb(43, 33, 8), 999, COLOR_ACENTO));
            b.setTextColor(Color.rgb(255, 176, 32));
            b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        } else {
            b.setBackground(fondoBorde(COLOR_TARJETA_2, 999, COLOR_BORDE));
            b.setTextColor(COLOR_TEXTO);
            b.setTypeface(android.graphics.Typeface.DEFAULT);
        }
    }

    private LinearLayout filaChips(Button[] chips) {
        // Filas de chips que se reparten en varias líneas a mano (sin librerías):
        // se agrupan de 3 en 3, suficiente para los textos cortos de la app.
        LinearLayout contenedor = new LinearLayout(this);
        contenedor.setOrientation(LinearLayout.VERTICAL);
        LinearLayout filaActual = null;
        for (int i = 0; i < chips.length; i++) {
            if (i % 3 == 0) {
                filaActual = new LinearLayout(this);
                filaActual.setOrientation(LinearLayout.HORIZONTAL);
                contenedor.addView(filaActual);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            params.setMargins(dp(3), dp(3), dp(3), dp(3));
            filaActual.addView(chips[i], params);
        }
        return contenedor;
    }

    private Switch interruptor(String texto) {
        Switch s = new Switch(this);
        s.setText(texto);
        s.setTextSize(15);
        s.setTextColor(COLOR_TEXTO);
        s.setMinHeight(dp(52));
        s.setPadding(0, dp(4), 0, dp(4));
        int[][] estados = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new android.content.res.ColorStateList(estados,
                new int[]{COLOR_ACENTO, Color.rgb(124, 138, 158)}));
        s.setTrackTintList(new android.content.res.ColorStateList(estados,
                new int[]{Color.rgb(90, 64, 10), COLOR_BORDE}));
        return s;
    }

    private SeekBar barra() {
        SeekBar b = new SeekBar(this);
        b.setMax(100);
        b.setMinimumHeight(dp(48));
        b.setProgressTintList(android.content.res.ColorStateList.valueOf(COLOR_ACENTO));
        b.setThumbTintList(android.content.res.ColorStateList.valueOf(COLOR_ACENTO));
        b.setProgressBackgroundTintList(
                android.content.res.ColorStateList.valueOf(COLOR_BORDE));
        return b;
    }

    private LinearLayout fila(View... vistas) {
        LinearLayout fila = new LinearLayout(this);
        fila.setOrientation(LinearLayout.HORIZONTAL);
        for (View v : vistas) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            params.setMargins(dp(3), dp(3), dp(3), dp(3));
            fila.addView(v, params);
        }
        return fila;
    }

    private void construirInterfaz() {
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(COLOR_FONDO);

        // ----- Cabecera fija: título, estado de conexión y buscar -----
        LinearLayout cabecera = new LinearLayout(this);
        cabecera.setOrientation(LinearLayout.VERTICAL);
        cabecera.setPadding(dp(16), dp(14), dp(16), dp(4));

        LinearLayout filaTitulo = new LinearLayout(this);
        filaTitulo.setOrientation(LinearLayout.HORIZONTAL);
        filaTitulo.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView titulo = new TextView(this);
        titulo.setText("Panel LED Carro");
        titulo.setTextSize(22);
        titulo.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        titulo.setTextColor(COLOR_TEXTO);
        filaTitulo.addView(titulo, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView version = new TextView(this);
        version.setText("1.3");
        version.setTextSize(12);
        version.setTextColor(COLOR_SUAVE);
        version.setBackground(fondoBorde(COLOR_TARJETA_2, 999, COLOR_BORDE));
        version.setPadding(dp(10), dp(3), dp(10), dp(3));
        filaTitulo.addView(version);
        cabecera.addView(filaTitulo);

        indicador = new TextView(this);
        indicador.setTextSize(14.5f);
        indicador.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        indicador.setPadding(dp(14), dp(9), dp(14), dp(9));
        LinearLayout.LayoutParams paramsIndicador = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        paramsIndicador.topMargin = dp(10);
        cabecera.addView(indicador, paramsIndicador);

        estado = new TextView(this);
        estado.setTextSize(13.5f);
        estado.setTextColor(COLOR_SUAVE);
        estado.setTextIsSelectable(true);
        estado.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        estado.setPadding(dp(2), dp(6), dp(2), dp(2));
        cabecera.addView(estado);

        botonBuscar = botonPrimario("Buscar panel", R.drawable.ic_search);
        botonBuscar.setContentDescription("Buscar el panel LED por Bluetooth");
        botonBuscar.setOnClickListener(v -> {
            mostrarSeccion(3);
            buscarPanel(false);
        });
        botonDesconectar = botonSecundario("Desconectar", R.drawable.ic_wifi_off);
        botonDesconectar.setOnClickListener(v -> desconectarAMano());
        cabecera.addView(fila(botonBuscar, botonDesconectar));
        raiz.addView(cabecera);

        // ----- Secciones con pestañas -----
        android.widget.FrameLayout marco = new android.widget.FrameLayout(this);
        secciones = new LinearLayout[4];
        String[] nombresPestana = {"Mensaje", "Guardados", "Crear", "Ajustes"};
        for (int i = 0; i < 4; i++) {
            ScrollView desplazamiento = new ScrollView(this);
            desplazamiento.setFillViewport(true);
            LinearLayout seccion = new LinearLayout(this);
            seccion.setOrientation(LinearLayout.VERTICAL);
            seccion.setPadding(dp(16), dp(2), dp(16), dp(20));
            desplazamiento.addView(seccion);
            desplazamiento.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            marco.addView(desplazamiento, new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
            secciones[i] = seccion;
            desplazamiento.setContentDescription("Sección " + nombresPestana[i]);
            if (desplazamientos == null) {
                desplazamientos = new ScrollView[4];
            }
            desplazamientos[i] = desplazamiento;
        }
        raiz.addView(marco, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        construirSeccionMensaje(secciones[0]);
        construirSeccionGuardados(secciones[1]);
        construirSeccionCrear(secciones[2]);
        construirSeccionAjustes(secciones[3]);

        // ----- Barra inferior de pestañas -----
        LinearLayout barraPestanas = new LinearLayout(this);
        barraPestanas.setOrientation(LinearLayout.HORIZONTAL);
        barraPestanas.setBackgroundColor(Color.rgb(16, 21, 29));
        barraPestanas.setPadding(dp(6), dp(6), dp(6), dp(8));
        int[] iconosPestana = {R.drawable.ic_message_square, R.drawable.ic_bookmark,
                R.drawable.ic_palette, R.drawable.ic_settings};
        botonesPestana = new Button[4];
        for (int i = 0; i < 4; i++) {
            final int indice = i;
            Button b = new Button(this);
            b.setText(nombresPestana[i]);
            b.setAllCaps(false);
            b.setTextSize(12.5f);
            b.setMinHeight(dp(58));
            b.setStateListAnimator(null);
            try {
                android.graphics.drawable.Drawable icono = getDrawable(iconosPestana[i]);
                if (icono != null) {
                    icono = icono.mutate();
                    icono.setBounds(0, 0, dp(23), dp(23));
                    b.setCompoundDrawables(null, icono, null, null);
                    b.setCompoundDrawablePadding(dp(2));
                }
            } catch (Exception ignorado) {
                // Solo texto.
            }
            b.setContentDescription("Pestaña " + nombresPestana[i]);
            b.setOnClickListener(v -> mostrarSeccion(indice));
            botonesPestana[i] = b;
            barraPestanas.addView(b, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        raiz.addView(barraPestanas);
        setContentView(raiz);
        mostrarSeccion(0);

        campoTexto.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                actualizarVistaPrevia();
            }
        });
    }

    private void mostrarSeccion(int indice) {
        seccionActual = indice;
        for (int i = 0; i < 4; i++) {
            desplazamientos[i].setVisibility(i == indice ? View.VISIBLE : View.GONE);
            boolean elegida = i == indice;
            botonesPestana[i].setBackground(elegida
                    ? fondoBorde(Color.rgb(43, 33, 8), 16, COLOR_ACENTO)
                    : fondo(Color.TRANSPARENT, 16));
            botonesPestana[i].setTextColor(elegida
                    ? Color.rgb(255, 176, 32) : COLOR_SUAVE);
            android.graphics.drawable.Drawable[] iconos =
                    botonesPestana[i].getCompoundDrawables();
            if (iconos[1] != null) {
                iconos[1].setTint(elegida ? COLOR_ACENTO : COLOR_SUAVE);
            }
        }
    }

    private void construirSeccionMensaje(LinearLayout seccion) {
        LinearLayout tarjetaPrevia = tarjeta();
        tarjetaPrevia.addView(tituloTarjeta("Tu panel", R.drawable.ic_zap));
        vistaPrevia = new VistaPreviaPanel(this);
        vistaPrevia.setContentDescription("Vista previa en píxeles del texto");
        tarjetaPrevia.addView(vistaPrevia, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        notaVistaPrevia = nota("");
        tarjetaPrevia.addView(notaVistaPrevia);
        tarjetaPrevia.addView(nota("Toca la previa para pausar el desplazamiento. "
                + "El brillo y la velocidad reales se ven en el panel."));
        seccion.addView(tarjetaPrevia);

        LinearLayout tarjetaTexto = tarjeta();
        tarjetaTexto.addView(tituloTarjeta("Mensaje", R.drawable.ic_type));
        campoTexto = new EditText(this);
        campoTexto.setHint("Ej.: TAXI LIBRE");
        campoTexto.setHintTextColor(COLOR_SUAVE);
        campoTexto.setTextColor(COLOR_TEXTO);
        campoTexto.setTextSize(18);
        campoTexto.setSingleLine(true);
        campoTexto.setMinHeight(dp(58));
        campoTexto.setBackground(fondoBorde(COLOR_TARJETA_2, 14, COLOR_BORDE));
        campoTexto.setPadding(dp(14), dp(8), dp(14), dp(8));
        tarjetaTexto.addView(campoTexto);

        tarjetaTexto.addView(etiqueta("Color"));
        chipsColor = new Button[NOMBRES_COLOR.length];
        for (int i = 0; i < NOMBRES_COLOR.length; i++) {
            final int indice = i;
            String nombre = NOMBRES_COLOR[i]
                    .replace("Arcoíris por letra", "Arcoíris")
                    .replace("Arcoíris del panel", "Arcoíris panel");
            chipsColor[i] = chip((i < 8 ? "● " : "◐ ") + nombre);
            chipsColor[i].setContentDescription("Color " + NOMBRES_COLOR[i]);
            chipsColor[i].setOnClickListener(v -> {
                indiceColor = indice;
                pintarChipsColor();
                actualizarVistaPrevia();
            });
        }
        tarjetaTexto.addView(filaChips(chipsColor));

        tarjetaTexto.addView(etiqueta("Efecto"));
        String[] efectosCortos = {"← Izquierda", "Fijo", "Derecha →", "Parpadeo",
                "Respiración", "Nieve", "Láser"};
        chipsEfecto = new Button[efectosCortos.length];
        for (int i = 0; i < efectosCortos.length; i++) {
            final int indice = i;
            chipsEfecto[i] = chip(efectosCortos[i]);
            chipsEfecto[i].setContentDescription("Efecto " + NOMBRES_EFECTO[i]);
            chipsEfecto[i].setOnClickListener(v -> {
                indiceEfecto = indice;
                pintarChipsEfecto();
                actualizarVistaPrevia();
            });
        }
        tarjetaTexto.addView(filaChips(chipsEfecto));

        etiquetaVelocidad = etiqueta("Velocidad: 80");
        tarjetaTexto.addView(etiquetaVelocidad);
        barraVelocidad = barra();
        barraVelocidad.setProgress(80);
        barraVelocidad.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean usuario) {
                etiquetaVelocidad.setText("Velocidad: " + p + " (0 lento, 100 rápido)");
                if (vistaPrevia != null) {
                    vistaPrevia.setVelocidad(p);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        tarjetaTexto.addView(barraVelocidad);

        casillaEspejo = interruptor("Espejo para parabrisas (legible desde fuera)");
        tarjetaTexto.addView(casillaEspejo);
        casillaFondo = interruptor("Fondo rojo de alerta");
        tarjetaTexto.addView(casillaFondo);

        tarjetaTexto.addView(etiqueta("Guardar en el control remoto"));
        chipsRanura = new Button[10];
        chipsRanura[0] = chip("Solo mostrar");
        for (int i = 1; i <= 9; i++) {
            chipsRanura[i] = chip("Ranura " + i);
        }
        for (int i = 0; i < chipsRanura.length; i++) {
            final int indice = i;
            chipsRanura[i].setOnClickListener(v -> {
                ranuraEnviar = indice;
                pintarChipsRanura();
            });
        }
        tarjetaTexto.addView(filaChips(chipsRanura));
        tarjetaTexto.addView(nota("«Solo mostrar» no graba nada. Guardar en una "
                + "ranura pide confirmación antes."));
        seccion.addView(tarjetaTexto);

        botonEnviar = botonPrimario("Enviar texto al panel", R.drawable.ic_send);
        botonEnviar.setTextSize(18);
        botonEnviar.setMinHeight(dp(64));
        botonEnviar.setOnClickListener(v -> enviarTexto());
        LinearLayout.LayoutParams paramsEnviar = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        paramsEnviar.topMargin = dp(14);
        seccion.addView(botonEnviar, paramsEnviar);

        LinearLayout tarjetaBrillo = tarjeta();
        tarjetaBrillo.addView(tituloTarjeta("Brillo y encendido", R.drawable.ic_sun));
        etiquetaBrillo = etiqueta("Brillo: 60");
        tarjetaBrillo.addView(etiquetaBrillo);
        barraBrillo = barra();
        barraBrillo.setProgress(60);
        barraBrillo.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean usuario) {
                etiquetaBrillo.setText("Brillo: " + p
                        + (p == 0 ? " (parece apagado)" : ""));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                ponerBrillo(s.getProgress());
            }
        });
        tarjetaBrillo.addView(barraBrillo);
        botonDia = botonSecundario("Día", R.drawable.ic_sun);
        botonDia.setOnClickListener(v -> ponerBrillo(brilloDia));
        botonNoche = botonSecundario("Noche", R.drawable.ic_moon);
        botonNoche.setOnClickListener(v -> ponerBrillo(brilloNoche));
        Button botonApagarPanel = botonSecundario("Apagar", R.drawable.ic_power);
        botonApagarPanel.setOnClickListener(v -> {
            if (exigirConexion()) {
                pararLista("Lista parada: panel apagado.");
                enviarComando(Protocolo.encendido(false), "Panel apagado");
            }
        });
        tarjetaBrillo.addView(fila(botonDia, botonNoche, botonApagarPanel));
        Button botonEncender = botonSecundario("Encender panel", R.drawable.ic_zap);
        botonEncender.setOnClickListener(v -> {
            if (exigirConexion()) {
                enviarComando(Protocolo.encendido(true), "Panel encendido");
            }
        });
        tarjetaBrillo.addView(botonEncender);
        seccion.addView(tarjetaBrillo);
    }

    private void pintarChipsColor() {
        for (int i = 0; i < chipsColor.length; i++) {
            pintarChip(chipsColor[i], i == indiceColor);
            if (i < 8) {
                chipsColor[i].setTextColor(i == indiceColor
                        ? Color.rgb(255, 176, 32)
                        : (0xFF000000 | (VALORES_COLOR[i] == 0x0066FF
                                ? 0x2E7DFF : VALORES_COLOR[i])));
            }
        }
    }

    private void pintarChipsEfecto() {
        for (int i = 0; i < chipsEfecto.length; i++) {
            pintarChip(chipsEfecto[i], i == indiceEfecto);
        }
    }

    private void pintarChipsRanura() {
        for (int i = 0; i < chipsRanura.length; i++) {
            pintarChip(chipsRanura[i], i == ranuraEnviar);
        }
    }

    private void construirSeccionGuardados(LinearLayout seccion) {
        LinearLayout tarjetaLista = tarjeta();
        tarjetaLista.addView(tituloTarjeta("Lista en bucle", R.drawable.ic_list_music));
        tarjetaLista.addView(nota("Marca mensajes con «En lista» o añade GIF + texto, "
                + "animaciones, imágenes y dibujos desde Crear: se mostrarán "
                + "uno tras otro hasta que pares."));
        etiquetaLista = nota("");
        etiquetaLista.setTextColor(COLOR_TEXTO);
        etiquetaLista.setTextSize(14);
        tarjetaLista.addView(etiquetaLista);
        etiquetaSegundosLista = etiqueta("Tiempo por elemento: 6 s");
        tarjetaLista.addView(etiquetaSegundosLista);
        barraSegundosLista = barra();
        barraSegundosLista.setMax(ListaReproduccion.SEGUNDOS_MAX
                - ListaReproduccion.SEGUNDOS_MIN);
        barraSegundosLista.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean usuario) {
                int segundos = p + ListaReproduccion.SEGUNDOS_MIN;
                etiquetaSegundosLista.setText("Tiempo por elemento: " + segundos + " s");
                if (lista != null) {
                    lista.setSegundos(segundos);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                guardarPreferencias();
            }
        });
        tarjetaLista.addView(barraSegundosLista);
        botonListaIniciar = botonPrimario("Iniciar lista", R.drawable.ic_play);
        botonListaIniciar.setOnClickListener(v -> iniciarLista());
        botonListaPausar = botonSecundario("Pausar", R.drawable.ic_pause);
        botonListaPausar.setOnClickListener(v -> pausarOSeguirLista());
        botonListaParar = botonSecundario("Parar", R.drawable.ic_square);
        botonListaParar.setOnClickListener(v -> pararLista("Lista parada."));
        tarjetaLista.addView(fila(botonListaIniciar, botonListaPausar, botonListaParar));
        Button botonListaVaciar = botonSecundario("Vaciar lista",
                R.drawable.ic_trash);
        botonListaVaciar.setOnClickListener(v -> {
            pararLista(null);
            lista.vaciar();
            guardarPreferencias();
            refrescarLista();
            ponerEstado("Lista vaciada.");
        });
        tarjetaLista.addView(botonListaVaciar);
        seccion.addView(tarjetaLista);

        LinearLayout tarjetaMensajes = tarjeta();
        tarjetaMensajes.addView(tituloTarjeta("Mensajes guardados",
                R.drawable.ic_bookmark));
        tarjetaMensajes.addView(nota("Toca un mensaje para mostrarlo ahora sin "
                + "grabarlo. «Ranura» lo deja en ese botón del control remoto."));
        for (int i = 1; i <= Mensajes.TOTAL; i++) {
            final int numero = i;
            Button botonMensaje = botonSecundario("", R.drawable.ic_send);
            botonMensaje.setGravity(android.view.Gravity.START
                    | android.view.Gravity.CENTER_VERTICAL);
            botonMensaje.setOnClickListener(v -> mostrarMensajeGuardado(numero));
            botonesMensaje[i - 1] = botonMensaje;
            LinearLayout.LayoutParams paramsMensaje = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            paramsMensaje.topMargin = dp(10);
            tarjetaMensajes.addView(botonMensaje, paramsMensaje);
            Button botonEditar = botonSecundario("Editar", R.drawable.ic_pencil);
            botonEditar.setMinHeight(dp(48));
            botonEditar.setOnClickListener(v -> editarMensaje(numero));
            Button botonEnLista = chip("En lista");
            botonEnLista.setContentDescription("Incluir el mensaje " + numero
                    + " en la lista en bucle");
            botonEnLista.setOnClickListener(v -> alternarEnLista(numero));
            botonesEnLista[i - 1] = botonEnLista;
            Button botonGuardarRanura = botonSecundario("Ranura " + numero,
                    R.drawable.ic_save);
            botonGuardarRanura.setMinHeight(dp(48));
            botonGuardarRanura.setOnClickListener(v -> guardarMensajeEnRanura(numero));
            tarjetaMensajes.addView(fila(botonEditar, botonEnLista, botonGuardarRanura));
        }
        seccion.addView(tarjetaMensajes);

        LinearLayout tarjetaRanuras = tarjeta();
        tarjetaRanuras.addView(tituloTarjeta("Mostrar una ranura guardada",
                R.drawable.ic_eye));
        chipsMostrar = new Button[9];
        for (int i = 0; i < 9; i++) {
            final int indice = i;
            chipsMostrar[i] = chip(String.valueOf(i + 1));
            chipsMostrar[i].setContentDescription("Ranura " + (i + 1));
            chipsMostrar[i].setOnClickListener(v -> {
                indiceMostrar = indice;
                pintarChipsMostrar();
            });
        }
        tarjetaRanuras.addView(filaChips(chipsMostrar));
        Button botonMostrar = botonSecundario("Mostrar ranura", R.drawable.ic_eye);
        botonMostrar.setOnClickListener(v -> {
            if (exigirConexion()) {
                pararLista(null);
                mostrarRanura(indiceMostrar + 1);
            }
        });
        tarjetaRanuras.addView(botonMostrar);
        seccion.addView(tarjetaRanuras);
    }

    private void pintarChipsMostrar() {
        for (int i = 0; i < chipsMostrar.length; i++) {
            pintarChip(chipsMostrar[i], i == indiceMostrar);
        }
    }

    private void construirSeccionCrear(LinearLayout seccion) {
        LinearLayout tarjetaPrevia = tarjeta();
        tarjetaPrevia.addView(tituloTarjeta("Vista previa", R.drawable.ic_eye));
        vistaPreviaCrear = new VistaPreviaPanel(this);
        vistaPreviaCrear.setContentDescription("Vista previa de la imagen o el dibujo");
        tarjetaPrevia.addView(vistaPreviaCrear, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        notaCrear = nota("Elige una imagen o dibuja abajo: aquí se ve tal como "
                + "saldrá en el panel.");
        tarjetaPrevia.addView(notaCrear);
        seccion.addView(tarjetaPrevia);

        construirTarjetaGifTexto(seccion);

        LinearLayout tarjetaImagen = tarjeta();
        tarjetaImagen.addView(tituloTarjeta("Imagen o GIF", R.drawable.ic_image));
        tarjetaImagen.addView(nota("Una foto se recorta y se reduce al tamaño "
                + "del panel. Un GIF de cualquier tamaño sirve para el editor "
                + "GIF + texto de arriba; para enviarlo solo y animado debe "
                + "tener ya el tamaño del panel."));
        Button botonElegir = botonSecundario("Elegir imagen o GIF",
                R.drawable.ic_folder_open);
        botonElegir.setOnClickListener(v -> elegirImagen());
        tarjetaImagen.addView(botonElegir);
        botonEnviarImagen = botonPrimario("Enviar imagen al panel",
                R.drawable.ic_send);
        botonEnviarImagen.setOnClickListener(v -> enviarImagen());
        tarjetaImagen.addView(botonEnviarImagen);
        Button botonImagenALista = botonSecundario("Añadir imagen a la lista",
                R.drawable.ic_list_music);
        botonImagenALista.setOnClickListener(v -> anadirImagenALista());
        tarjetaImagen.addView(botonImagenALista);
        seccion.addView(tarjetaImagen);

        LinearLayout tarjetaDibujo = tarjeta();
        tarjetaDibujo.addView(tituloTarjeta("Dibujar", R.drawable.ic_palette));
        vistaDibujo = new VistaDibujo(this);
        vistaDibujo.setDibujo(dibujo);
        vistaDibujo.setOyente(() -> {
            guardarDibujo();
            vistaPreviaCrear.mostrarPixeles(dibujo.pixeles(),
                    dibujo.ancho(), dibujo.alto());
            notaCrear.setText("Dibujo " + dibujo.ancho() + "×" + dibujo.alto()
                    + ". Se guarda solo en la app.");
        });
        tarjetaDibujo.addView(vistaDibujo, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        tarjetaDibujo.addView(etiqueta("Color del lápiz"));
        int[] coloresDibujo = {0xFF0000, 0xFF8000, 0xFFFF00, 0x00FF00,
                0x00FFFF, 0x0066FF, 0xFF00FF, 0xFFFFFF};
        String[] nombresDibujo = {"Rojo", "Naranja", "Amarillo", "Verde",
                "Cian", "Azul", "Magenta", "Blanco"};
        chipsColorDibujo = new Button[coloresDibujo.length];
        for (int i = 0; i < coloresDibujo.length; i++) {
            final int indice = i;
            final int color = coloresDibujo[i];
            chipsColorDibujo[i] = chip("● " + nombresDibujo[i]);
            chipsColorDibujo[i].setContentDescription("Lápiz " + nombresDibujo[i]);
            chipsColorDibujo[i].setOnClickListener(v -> {
                vistaDibujo.setColorActual(color);
                pintarChipsDibujo(indice);
                pintarHerramientas();
            });
        }
        tarjetaDibujo.addView(filaChips(chipsColorDibujo));

        botonLapiz = botonSecundario("Lápiz", R.drawable.ic_pencil);
        botonLapiz.setOnClickListener(v -> {
            vistaDibujo.setHerramienta(VistaDibujo.HERRAMIENTA_LAPIZ);
            pintarHerramientas();
        });
        botonBorrador = botonSecundario("Borrador", R.drawable.ic_eraser);
        botonBorrador.setOnClickListener(v -> {
            vistaDibujo.setHerramienta(VistaDibujo.HERRAMIENTA_BORRADOR);
            pintarHerramientas();
        });
        botonCubo = botonSecundario("Rellenar", R.drawable.ic_paint_bucket);
        botonCubo.setOnClickListener(v -> {
            vistaDibujo.setHerramienta(VistaDibujo.HERRAMIENTA_CUBO);
            pintarHerramientas();
        });
        tarjetaDibujo.addView(fila(botonLapiz, botonBorrador, botonCubo));
        Button botonDeshacer = botonSecundario("Deshacer", R.drawable.ic_rotate_ccw);
        botonDeshacer.setOnClickListener(v -> {
            if (dibujo.deshacer()) {
                vistaDibujo.refrescar();
                guardarDibujo();
                vistaPreviaCrear.mostrarPixeles(dibujo.pixeles(),
                        dibujo.ancho(), dibujo.alto());
            } else {
                avisar("Nada que deshacer");
            }
        });
        Button botonLimpiar = botonPeligro("Limpiar", R.drawable.ic_trash);
        botonLimpiar.setOnClickListener(v -> {
            dibujo.limpiar();
            vistaDibujo.refrescar();
            guardarDibujo();
            vistaPreviaCrear.mostrarPixeles(dibujo.pixeles(),
                    dibujo.ancho(), dibujo.alto());
        });
        tarjetaDibujo.addView(fila(botonDeshacer, botonLimpiar));
        botonEnviarDibujo = botonPrimario("Enviar dibujo al panel",
                R.drawable.ic_send);
        botonEnviarDibujo.setOnClickListener(v -> enviarDibujo());
        tarjetaDibujo.addView(botonEnviarDibujo);
        Button botonDibujoALista = botonSecundario("Añadir dibujo a la lista",
                R.drawable.ic_list_music);
        botonDibujoALista.setOnClickListener(v -> anadirDibujoALista());
        tarjetaDibujo.addView(botonDibujoALista);
        seccion.addView(tarjetaDibujo);

        LinearLayout tarjetaRanuraCrear = tarjeta();
        tarjetaRanuraCrear.addView(tituloTarjeta("Guardar en el control remoto",
                R.drawable.ic_save));
        tarjetaRanuraCrear.addView(nota("Vale para el GIF + texto, la imagen y el dibujo. "
                + "«Solo mostrar» no graba nada; guardar pide confirmación."));
        chipsRanuraCrear = new Button[10];
        chipsRanuraCrear[0] = chip("Solo mostrar");
        for (int i = 1; i <= 9; i++) {
            chipsRanuraCrear[i] = chip("Ranura " + i);
        }
        for (int i = 0; i < chipsRanuraCrear.length; i++) {
            final int indice = i;
            chipsRanuraCrear[i].setOnClickListener(v -> {
                ranuraCrear = indice;
                pintarChipsRanuraCrear();
            });
        }
        tarjetaRanuraCrear.addView(filaChips(chipsRanuraCrear));
        seccion.addView(tarjetaRanuraCrear);
    }

    private void pintarChipsDibujo(int elegido) {
        for (int i = 0; i < chipsColorDibujo.length; i++) {
            pintarChip(chipsColorDibujo[i], i == elegido);
        }
    }

    private void pintarHerramientas() {
        int h = vistaDibujo.herramienta();
        botonLapiz.setBackground(h == VistaDibujo.HERRAMIENTA_LAPIZ
                ? fondoBorde(Color.rgb(43, 33, 8), 16, COLOR_ACENTO)
                : fondoBorde(COLOR_TARJETA_2, 16, COLOR_BORDE));
        botonBorrador.setBackground(h == VistaDibujo.HERRAMIENTA_BORRADOR
                ? fondoBorde(Color.rgb(43, 33, 8), 16, COLOR_ACENTO)
                : fondoBorde(COLOR_TARJETA_2, 16, COLOR_BORDE));
        botonCubo.setBackground(h == VistaDibujo.HERRAMIENTA_CUBO
                ? fondoBorde(Color.rgb(43, 33, 8), 16, COLOR_ACENTO)
                : fondoBorde(COLOR_TARJETA_2, 16, COLOR_BORDE));
    }

    private void pintarChipsRanuraCrear() {
        for (int i = 0; i < chipsRanuraCrear.length; i++) {
            pintarChip(chipsRanuraCrear[i], i == ranuraCrear);
        }
    }

    private void construirSeccionAjustes(LinearLayout seccion) {
        LinearLayout tarjetaConexion = tarjeta();
        tarjetaConexion.addView(tituloTarjeta("Paneles encontrados",
                R.drawable.ic_bluetooth));
        listaDispositivos = new ListView(this);
        listaDispositivos.setBackground(fondoBorde(COLOR_TARJETA_2, 14, COLOR_BORDE));
        listaDispositivos.setDividerHeight(0);
        adaptadorLista = new ArrayAdapter<String>(this,
                android.R.layout.simple_list_item_1) {
            @Override
            public View getView(int posicion, View vista, android.view.ViewGroup padre) {
                TextView t = (TextView) super.getView(posicion, vista, padre);
                t.setTextColor(COLOR_TEXTO);
                t.setTextSize(14.5f);
                t.setPadding(dp(14), dp(12), dp(14), dp(12));
                t.setBackgroundColor(Color.TRANSPARENT);
                return t;
            }
        };
        listaDispositivos.setAdapter(adaptadorLista);
        listaDispositivos.setOnItemClickListener((padre, vista, posicion, id) -> {
            if (posicion < dispositivos.size() && !conexionEnCurso && !conectado) {
                iniciarConexion(dispositivos.get(posicion), MAX_INTENTOS_MANUAL, false);
            }
        });
        tarjetaConexion.addView(listaDispositivos, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(132)));
        tarjetaConexion.addView(nota("Toca «Buscar panel» arriba y luego el "
                + "panel en esta lista (LED_BLE_…)."));
        botonOlvidar = botonPeligro("Olvidar panel guardado", R.drawable.ic_trash);
        botonOlvidar.setOnClickListener(v -> olvidarPanel());
        tarjetaConexion.addView(botonOlvidar);
        seccion.addView(tarjetaConexion);

        LinearLayout tarjetaTamano = tarjeta();
        tarjetaTamano.addView(tituloTarjeta("Tamaño del panel",
                R.drawable.ic_sliders_horizontal));
        chipsTamano = new Button[TAMANOS.length];
        String[] tamanosCortos = {"Automático", "16×64", "16×96", "16×128", "32×128"};
        for (int i = 0; i < TAMANOS.length; i++) {
            final int indice = i;
            chipsTamano[i] = chip(tamanosCortos[i]);
            chipsTamano[i].setContentDescription("Tamaño " + TAMANOS[i]);
            chipsTamano[i].setOnClickListener(v -> {
                indiceTamano = indice;
                pintarChipsTamano();
                actualizarVistaPrevia();
                ajustarDibujoAlPanel();
                guardarPreferencias();
            });
        }
        tarjetaTamano.addView(filaChips(chipsTamano));
        tarjetaTamano.addView(nota("Automático pregunta el tamaño al panel al "
                + "conectar. Si el texto sale a mitad, repetido o torcido, prueba "
                + "otro: lo que manda es el alto (16 o 32)."));
        casillaOrientacion = interruptor("Girar el panel 180° (montado al revés)");
        casillaOrientacion.setOnCheckedChangeListener((b, marcado) -> {
            guardarPreferencias();
            if (conectado) {
                enviarComando(Protocolo.orientacion(marcado ? 2 : 0),
                        marcado ? "Panel girado 180°" : "Panel en su orientación normal");
            } else {
                ponerEstado("Orientación guardada: se aplicará al conectar.");
            }
        });
        tarjetaTamano.addView(casillaOrientacion);
        seccion.addView(tarjetaTamano);

        LinearLayout tarjetaBrillo = tarjeta();
        tarjetaBrillo.addView(tituloTarjeta("Brillo Día y Noche",
                R.drawable.ic_sun_dim));
        etiquetaDia = etiqueta("Día: 85");
        tarjetaBrillo.addView(etiquetaDia);
        barraDia = barra();
        barraDia.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean usuario) {
                brilloDia = p;
                etiquetaDia.setText("Día: " + p);
                refrescarBotonesDiaNoche();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                guardarPreferencias();
            }
        });
        tarjetaBrillo.addView(barraDia);
        etiquetaNoche = etiqueta("Noche: 15");
        tarjetaBrillo.addView(etiquetaNoche);
        barraNoche = barra();
        barraNoche.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean usuario) {
                brilloNoche = p;
                etiquetaNoche.setText("Noche: " + p);
                refrescarBotonesDiaNoche();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                guardarPreferencias();
            }
        });
        tarjetaBrillo.addView(barraNoche);
        tarjetaBrillo.addView(nota("Estos niveles usan los botones Día y Noche "
                + "de la pestaña Mensaje."));
        seccion.addView(tarjetaBrillo);

        LinearLayout tarjetaReloj = tarjeta();
        tarjetaReloj.addView(tituloTarjeta("Reloj en el panel", R.drawable.ic_clock));
        chipsReloj = new Button[9];
        for (int i = 0; i <= 8; i++) {
            final int indice = i;
            chipsReloj[i] = chip("Estilo " + i);
            chipsReloj[i].setOnClickListener(v -> {
                indiceReloj = indice;
                pintarChipsReloj();
                guardarPreferencias();
            });
        }
        tarjetaReloj.addView(filaChips(chipsReloj));
        casillaFecha = interruptor("Mostrar también la fecha");
        tarjetaReloj.addView(casillaFecha);
        Button botonReloj = botonSecundario("Poner el reloj", R.drawable.ic_clock);
        botonReloj.setOnClickListener(v -> ponerReloj());
        tarjetaReloj.addView(botonReloj);
        seccion.addView(tarjetaReloj);

        LinearLayout tarjetaExtra = tarjeta();
        tarjetaExtra.addView(tituloTarjeta("Al conectar", R.drawable.ic_refresh_cw));
        casillaEnviarAlConectar = interruptor(
                "Enviar el texto de la pestaña Mensaje al conectar");
        casillaEnviarAlConectar.setOnCheckedChangeListener((b, marcado) ->
                guardarPreferencias());
        tarjetaExtra.addView(casillaEnviarAlConectar);
        tarjetaExtra.addView(nota("Apagado por defecto: nada se envía solo al "
                + "conectar o reconectar si no lo activas."));
        seccion.addView(tarjetaExtra);

        LinearLayout tarjetaCopia = tarjeta();
        tarjetaCopia.addView(tituloTarjeta("Copia de tus mensajes",
                R.drawable.ic_save));
        tarjetaCopia.addView(nota("Exporta tus 9 mensajes y tu lista como "
                + "texto para guardarlos o pasarlos a otro teléfono. "
                + "Importar los restaura pegando ese texto."));
        Button botonExportar = botonSecundario("Exportar copia",
                R.drawable.ic_folder_open);
        botonExportar.setOnClickListener(v -> exportarCopia());
        Button botonImportar = botonSecundario("Importar copia",
                R.drawable.ic_save);
        botonImportar.setOnClickListener(v -> importarCopia());
        tarjetaCopia.addView(fila(botonExportar, botonImportar));
        seccion.addView(tarjetaCopia);

        LinearLayout tarjetaAyuda = tarjeta();
        tarjetaAyuda.addView(tituloTarjeta("Ayuda", R.drawable.ic_info));
        tarjetaAyuda.addView(nota("Alimenta el panel con USB de 5V/2A. Solo admite "
                + "un teléfono conectado: si la app oficial u otro teléfono están "
                + "conectados a él, esta app no podrá entrar. Si la conexión "
                + "falla, la app reintenta sola varias veces; el mensaje de arriba "
                + "dice el paso, el código y el intento.\n\n"
                + "Guardar en las ranuras 1-9 del panel siempre pide confirmación: "
                + "según el proyecto de código abierto, guardar datos dañados "
                + "puede dejar el panel reiniciándose en bucle. Envía primero sin "
                + "guardar y comprueba que sale bien.\n\n"
                + "Sin internet, sin cuentas y sin rastreo. Iconos Lucide (MIT), "
                + "protocolo de pypixelcolor (MIT), fuente GNU Unifont (OFL)."));
        seccion.addView(tarjetaAyuda);
    }

    private void pintarChipsTamano() {
        for (int i = 0; i < chipsTamano.length; i++) {
            pintarChip(chipsTamano[i], i == indiceTamano);
        }
    }

    private void pintarChipsReloj() {
        for (int i = 0; i < chipsReloj.length; i++) {
            pintarChip(chipsReloj[i], i == indiceReloj);
        }
    }

    private void refrescarBotonesDiaNoche() {
        if (botonDia != null) {
            botonDia.setText("Día (" + brilloDia + ")");
        }
        if (botonNoche != null) {
            botonNoche.setText("Noche (" + brilloNoche + ")");
        }
    }

    private int acotar(int valor, int maximo) {
        return Math.max(0, Math.min(maximo, valor));
    }

    private void restaurarPreferencias() {
        restaurando = true;
        campoTexto.setText(preferencias.getString("texto", "TAXI LIBRE"));
        indiceColor = acotar(preferencias.getInt("color", 0), NOMBRES_COLOR.length - 1);
        indiceEfecto = acotar(preferencias.getInt("efecto", 0), NOMBRES_EFECTO.length - 1);
        indiceTamano = acotar(preferencias.getInt("tamano", 0), TAMANOS.length - 1);
        indiceReloj = acotar(preferencias.getInt("reloj_estilo", 0), 8);
        casillaEspejo.setChecked(preferencias.getBoolean("espejo", false));
        casillaFondo.setChecked(preferencias.getBoolean("fondo", false));
        casillaFecha.setChecked(preferencias.getBoolean("reloj_fecha", false));
        casillaOrientacion.setChecked(preferencias.getBoolean("orientacion_180", false));
        casillaEnviarAlConectar.setChecked(
                preferencias.getBoolean("enviar_al_conectar", false));
        int velocidad = acotar(preferencias.getInt("velocidad", 80), 100);
        barraVelocidad.setProgress(velocidad);
        etiquetaVelocidad.setText("Velocidad: " + velocidad + " (0 lento, 100 rápido)");
        int brillo = acotar(preferencias.getInt("brillo", 60), 100);
        barraBrillo.setProgress(brillo);
        etiquetaBrillo.setText("Brillo: " + brillo);
        barraDia.setProgress(brilloDia);
        etiquetaDia.setText("Día: " + brilloDia);
        barraNoche.setProgress(brilloNoche);
        etiquetaNoche.setText("Noche: " + brilloNoche);
        refrescarBotonesDiaNoche();
        barraSegundosLista.setProgress(lista.segundos() - ListaReproduccion.SEGUNDOS_MIN);
        etiquetaSegundosLista.setText("Tiempo por elemento: " + lista.segundos() + " s");
        pintarChipsColor();
        pintarChipsEfecto();
        pintarChipsRanura();
        pintarChipsRanuraCrear();
        pintarChipsMostrar();
        pintarChipsTamano();
        pintarChipsReloj();
        pintarChipsDibujo(0);
        pintarHerramientas();
        campoTextoGif.setText(preferencias.getString("texto_gif", "TAXI LIBRE"));
        animacionElegida = preferencias.getString("animacion_gif", "taxi");
        if (Animaciones.porId(animacionElegida) == null) {
            animacionElegida = "taxi";
        }
        plantillaElegida = preferencias.getString("plantilla_gif", "taxi-libre");
        colorTextoGif = preferencias.getInt("color_gif", 0xFFFF00);
        indiceMovimientoGif = acotar(
                preferencias.getInt("movimiento_gif", 1),
                MOVIMIENTOS_GIF.length - 1);
        ladoAnimacionGif = acotar(preferencias.getInt("lado_gif", 0), 1);
        anchoZonaGif = preferencias.getInt("ancho_zona_gif", 32);
        barraVelocidadGif.setProgress(
                acotar(preferencias.getInt("velocidad_gif", 0), 3));
        etiquetaVelocidadGif.setText("Velocidad del texto: "
                + (barraVelocidadGif.getProgress() + 1));
        pintarChipsGif();
        refrescarLista();
        actualizarPreviaGif();
        restaurando = false;
    }

    private void guardarPreferencias() {
        if (restaurando || preferencias == null || campoTexto == null) {
            return;
        }
        preferencias.edit()
                .putString("texto", campoTexto.getText().toString())
                .putInt("color", indiceColor)
                .putInt("efecto", indiceEfecto)
                .putInt("tamano", indiceTamano)
                .putInt("reloj_estilo", indiceReloj)
                .putBoolean("espejo", casillaEspejo.isChecked())
                .putBoolean("fondo", casillaFondo.isChecked())
                .putBoolean("reloj_fecha", casillaFecha.isChecked())
                .putBoolean("orientacion_180", casillaOrientacion.isChecked())
                .putBoolean("enviar_al_conectar", casillaEnviarAlConectar.isChecked())
                .putInt("velocidad", barraVelocidad.getProgress())
                .putInt("brillo", barraBrillo.getProgress())
                .putInt("brillo_dia", brilloDia)
                .putInt("brillo_noche", brilloNoche)
                .putString("lista_orden", lista.aTexto())
                .putInt("lista_segundos", lista.segundos())
                .putString("texto_gif", campoTextoGif != null
                        ? campoTextoGif.getText().toString() : "TAXI LIBRE")
                .putString("animacion_gif", animacionElegida)
                .putString("plantilla_gif", plantillaElegida)
                .putInt("color_gif", colorTextoGif)
                .putInt("movimiento_gif", indiceMovimientoGif)
                .putInt("lado_gif", ladoAnimacionGif)
                .putInt("ancho_zona_gif", anchoZonaGif)
                .putInt("velocidad_gif", barraVelocidadGif != null
                        ? barraVelocidadGif.getProgress() : 0)
                .apply();
    }

    private void ponerEstado(String mensaje) {
        principal.post(() -> estado.setText(mensaje));
    }

    private void avisar(String mensaje) {
        principal.post(() -> Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show());
    }

    private void actualizarIndicador() {
        principal.post(() -> {
            if (conectado) {
                indicador.setText("● Panel conectado"
                        + (nombreObjetivo != null ? ": " + nombreObjetivo : "")
                        + (tamanoDetectado ? " · " + anchoDetectado + "×" + altoPanelDetectado : ""));
                indicador.setBackground(fondoBorde(Color.rgb(18, 46, 38), 14, COLOR_OK));
                indicador.setTextColor(Color.rgb(167, 243, 208));
            } else if (conexionEnCurso) {
                indicador.setText("● Conectando… intento " + intentoConexion
                        + " de " + maxIntentosEpisodio);
                indicador.setBackground(fondoBorde(Color.rgb(52, 40, 14), 14, COLOR_AVISO));
                indicador.setTextColor(Color.rgb(253, 230, 138));
            } else if (buscando) {
                indicador.setText("● Buscando panel…");
                indicador.setBackground(fondoBorde(Color.rgb(52, 40, 14), 14, COLOR_AVISO));
                indicador.setTextColor(Color.rgb(253, 230, 138));
            } else {
                indicador.setText("○ Panel sin conectar");
                indicador.setBackground(fondoBorde(COLOR_TARJETA, 14, COLOR_BORDE));
                indicador.setTextColor(COLOR_SUAVE);
            }
            botonBuscar.setEnabled(!conexionEnCurso && !buscando);
            botonDesconectar.setEnabled(conectado || conexionEnCurso);
            listaDispositivos.setEnabled(!conexionEnCurso && !conectado);
        });
    }

    private int altoElegido() {
        int posicion = indiceTamano;
        if (posicion >= 1 && posicion <= 3) {
            return 16;
        }
        if (posicion == 4) {
            return 32;
        }
        return altoDetectado;
    }

    private int anchoPanelElegido() {
        int posicion = indiceTamano;
        if (posicion == 0) {
            return tamanoDetectado ? anchoDetectado : 64;
        }
        return ANCHOS_TAMANO[posicion];
    }

    private int altoPanelElegido() {
        int posicion = indiceTamano;
        if (posicion == 0) {
            return tamanoDetectado ? altoPanelDetectado : 16;
        }
        return posicion == 4 ? 32 : 16;
    }

    private void actualizarVistaPrevia() {
        if (vistaPrevia == null || campoTexto == null) {
            return;
        }
        String texto = limpiarTexto(campoTexto.getText().toString());
        int efecto = VALORES_EFECTO[acotar(indiceEfecto, VALORES_EFECTO.length - 1)];
        vistaPrevia.mostrar(texto, VALORES_COLOR[indiceColor], efecto,
                barraVelocidad.getProgress(), anchoPanelElegido(), altoPanelElegido(),
                altoElegido());
        StringBuilder nota = new StringBuilder();
        if (texto.isEmpty()) {
            nota.append("Escribe un texto para verlo aquí.");
        } else if (vistaPrevia.cabe()) {
            nota.append("Cabe en el panel: ").append(vistaPrevia.anchoTexto())
                    .append(" de ").append(anchoPanelElegido()).append(" puntos.");
        } else if (efecto == Protocolo.EFECTO_IZQUIERDA
                || efecto == Protocolo.EFECTO_DERECHA) {
            nota.append("No cabe entero (").append(vistaPrevia.anchoTexto())
                    .append(" puntos): se desplazará, como en la previa.");
        } else {
            nota.append("Ojo: no cabe entero (").append(vistaPrevia.anchoTexto())
                    .append(" de ").append(anchoPanelElegido())
                    .append(" puntos) y con este efecto puede cortarse.");
        }
        if (vistaPrevia.sustituidos() > 0) {
            nota.append(" ").append(vistaPrevia.sustituidos())
                    .append(" carácter(es) saldrán como «?».");
        }
        if (!tamanoDetectado && indiceTamano == 0) {
            nota.append(" Tamaño supuesto 64×16 hasta conectar.");
        }
        notaVistaPrevia.setText(nota.toString());
    }

    /** Limpia comillas tipográficas, saltos y espacios dobles. */
    private String limpiarTexto(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replace('“', '"').replace('”', '"')
                .replace('‘', '\'').replace('’', '\'')
                .replace('–', '-').replace('—', '-')
                .replaceAll("\\s+", " ").trim();
    }

    // ---------- Permisos y búsqueda ----------

    private String[] permisosNecesarios() {
        if (Build.VERSION.SDK_INT >= 31) {
            return new String[]{Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT};
        }
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }

    private boolean tienePermisos() {
        for (String permiso : permisosNecesarios()) {
            if (checkSelfPermission(permiso) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int codigo, String[] permisos, int[] resultados) {
        super.onRequestPermissionsResult(codigo, permisos, resultados);
        if (codigo == CODIGO_PERMISOS) {
            if (tienePermisos()) {
                buscarPanel(false);
            } else {
                ponerEstado("Sin el permiso de Bluetooth la app no puede buscar el panel.\n"
                        + "Toca «Buscar panel» y acepta el permiso, o actívalo en "
                        + "Ajustes > Aplicaciones > Panel LED Carro > Permisos.");
            }
        }
    }

    private void buscarPanel(boolean dirigido) {
        if (adaptador == null) {
            ponerEstado("Este teléfono no tiene Bluetooth.");
            return;
        }
        if (conectado || conexionEnCurso) {
            ponerEstado("Ya hay una conexión en curso o el panel está conectado. "
                    + "Toca «Desconectar» si quieres buscar otro.");
            return;
        }
        if (!tienePermisos()) {
            requestPermissions(permisosNecesarios(), CODIGO_PERMISOS);
            return;
        }
        if (!adaptador.isEnabled()) {
            ponerEstado("El Bluetooth está apagado. Actívalo y vuelve a tocar «Buscar panel».");
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            return;
        }
        if (Build.VERSION.SDK_INT < 31) {
            LocationManager ubicacion =
                    (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            boolean gpsActivo = ubicacion != null
                    && (ubicacion.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    || ubicacion.isProviderEnabled(LocationManager.NETWORK_PROVIDER));
            if (!gpsActivo) {
                ponerEstado("En este Android hay que activar la Ubicación (GPS) para "
                        + "buscar dispositivos Bluetooth. Actívala y vuelve a buscar.");
                startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                return;
            }
        }
        pararTodo = false;
        escaneoDirigido = dirigido;
        buscando = true;
        dispositivos.clear();
        adaptadorLista.clear();
        adaptadorLista.notifyDataSetChanged();
        escaner = adaptador.getBluetoothLeScanner();
        if (escaner == null) {
            buscando = false;
            ponerEstado("No se pudo iniciar la búsqueda Bluetooth. Apaga y enciende el Bluetooth.");
            actualizarIndicador();
            return;
        }
        ponerEstado(dirigido
                ? "Buscando tu panel guardado…"
                : "Buscando… enciende el panel y acércalo al teléfono. "
                  + "Toca su nombre cuando aparezca (LED_BLE_…).");
        actualizarIndicador();
        ScanSettings ajustes = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build();
        try {
            escaner.startScan(null, ajustes, escaneoCallback);
        } catch (SecurityException e) {
            buscando = false;
            ponerEstado("Falta el permiso de Bluetooth. Acéptalo y vuelve a buscar.");
            actualizarIndicador();
            return;
        }
        final int miEscaneo = ++generacionEscaneo;
        programar(() -> {
            if (miEscaneo != generacionEscaneo || !buscando) {
                return;
            }
            detenerBusqueda();
            buscando = false;
            actualizarIndicador();
            if (escaneoDirigido && !conectado && !conexionEnCurso) {
                ponerEstado("No apareció tu panel guardado. Revisa que esté encendido "
                        + "con 5V/2A y cerca, y toca «Buscar panel».");
            } else if (dispositivos.isEmpty()) {
                ponerEstado("No apareció ningún panel. Revisa: panel encendido con "
                        + "5V/2A, cerca del teléfono, y que la app oficial u otro "
                        + "teléfono no estén conectados a él. Luego busca otra vez.");
            } else if (!conectado && !conexionEnCurso) {
                ponerEstado("Toca el panel en la lista para conectar.");
            }
        }, dirigido ? 8000 : 12000);
    }

    private void detenerBusqueda() {
        if (escaner != null && adaptador != null && adaptador.isEnabled()) {
            try {
                escaner.stopScan(escaneoCallback);
            } catch (Exception ignorado) {
                // Ya estaba detenido
            }
        }
    }

    private final ScanCallback escaneoCallback = new ScanCallback() {
        @Override
        public void onScanResult(int tipoCallback, ScanResult resultado) {
            BluetoothDevice dispositivo = resultado.getDevice();
            String nombre = null;
            try {
                nombre = dispositivo.getName();
            } catch (SecurityException ignorado) {
                // Sin permiso de nombre: se muestra la dirección
            }
            if (nombre == null && resultado.getScanRecord() != null) {
                nombre = resultado.getScanRecord().getDeviceName();
            }
            final String nombreFinal = (nombre != null) ? nombre : "(sin nombre)";
            final int senal = resultado.getRssi();
            principal.post(() -> {
                if (!buscando) {
                    return;
                }
                // Autoconexión: si es el panel guardado, conectar sin tocar nada.
                if (escaneoDirigido) {
                    String direccionGuardada = preferencias.getString("direccion_panel", null);
                    String nombreGuardado = preferencias.getString("nombre_panel", null);
                    if ((direccionGuardada != null
                            && direccionGuardada.equals(dispositivo.getAddress()))
                            || (nombreGuardado != null && nombreGuardado.equals(nombreFinal))) {
                        iniciarConexion(dispositivo, MAX_INTENTOS_AUTO, false);
                        return;
                    }
                }
                String etiqueta = (nombreFinal.startsWith("LED_BLE") ? "★ " : "")
                        + nombreFinal + "  ·  " + dispositivo.getAddress()
                        + "  ·  señal " + senal
                        + (nombreFinal.startsWith("LED_BLE") ? "  ← tu panel" : "");
                for (int i = 0; i < dispositivos.size(); i++) {
                    if (dispositivos.get(i).getAddress().equals(dispositivo.getAddress())) {
                        dispositivos.set(i, dispositivo);
                        adaptadorLista.remove(adaptadorLista.getItem(i));
                        adaptadorLista.insert(etiqueta, i);
                        adaptadorLista.notifyDataSetChanged();
                        return;
                    }
                }
                if (nombreFinal.startsWith("LED_BLE")) {
                    dispositivos.add(0, dispositivo);
                    adaptadorLista.insert(etiqueta, 0);
                } else {
                    dispositivos.add(dispositivo);
                    adaptadorLista.add(etiqueta);
                }
                adaptadorLista.notifyDataSetChanged();
            });
        }

        @Override
        public void onScanFailed(int codigoError) {
            buscando = false;
            ponerEstado("La búsqueda Bluetooth falló (código " + codigoError
                    + "). Espera unos segundos, o apaga y enciende el Bluetooth, "
                    + "e inténtalo otra vez.");
            actualizarIndicador();
        }
    };

    // ---------- Conexión con reintentos ----------
    // Lecciones de la auditoría del 133: parar el escaneo y esperar 500 ms
    // antes de connectGatt; descubrir servicios ANTES de pedir MTU; una
    // sola operación GATT en vuelo; identidad (g == gatt) y generación en
    // cada callback y temporizador; reintentar la conexión COMPLETA con
    // esperas crecientes; refresh() de caché solo en el tercer intento;
    // FA02/FA03 en cualquier servicio (el servicio puede ser 000000fa).

    private void programar(Runnable tarea, long esperaMs) {
        // Se guarda el envoltorio posteado para que cancelarTemporizadores
        // lo retire de verdad (antes cancelaba la tarea original: no hacía nada).
        final Runnable[] envoltorio = new Runnable[1];
        envoltorio[0] = () -> {
            temporizadores.remove(envoltorio[0]);
            tarea.run();
        };
        temporizadores.add(envoltorio[0]);
        principal.postDelayed(envoltorio[0], esperaMs);
    }

    private void cancelarTemporizadores() {
        for (Runnable tarea : new ArrayList<>(temporizadores)) {
            principal.removeCallbacks(tarea);
        }
        temporizadores.clear();
    }

    private void iniciarConexion(BluetoothDevice dispositivo, int maxIntentos,
                                 boolean esReconexion) {
        detenerBusqueda();
        buscando = false;
        generacionEscaneo++;
        pararTodo = false;
        dispositivoObjetivo = dispositivo;
        try {
            nombreObjetivo = dispositivo.getName();
        } catch (SecurityException e) {
            nombreObjetivo = null;
        }
        if (nombreObjetivo == null) {
            nombreObjetivo = dispositivo.getAddress();
        }
        maxIntentosEpisodio = maxIntentos;
        intentoConexion = 1;
        if (!esReconexion) {
            episodiosReconectar = 0;
        }
        final int miGeneracion = ++generacion;
        conexionEnCurso = true;
        conectado = false;
        ponerEstado("Conectando con " + nombreObjetivo + "…");
        actualizarIndicador();
        // Respiro tras parar el escaneo: conectar en el mismo instante es
        // un disparador conocido del 133 en Xiaomi/MIUI.
        programar(() -> {
            if (miGeneracion == generacion && conexionEnCurso && !pararTodo) {
                intentarConexion(miGeneracion);
            }
        }, 500);
    }

    private void limpiarGatt(boolean refrescarCache) {
        if (gatt == null) {
            return;
        }
        BluetoothGatt viejo = gatt;
        gatt = null;
        caracteristicaEscritura = null;
        if (refrescarCache) {
            try {
                Method refresh = viejo.getClass().getMethod("refresh");
                refresh.invoke(viejo);
            } catch (Exception ignorado) {
                // Método oculto: si no está, se sigue sin él.
            }
        }
        try {
            viejo.disconnect();
        } catch (Exception ignorado) {
            // Se cierra igual.
        }
        viejo.close();
    }

    private void intentarConexion(int miGeneracion) {
        if (miGeneracion != generacion || pararTodo || dispositivoObjetivo == null) {
            return;
        }
        limpiarGatt(intentoConexion == 3);
        descubrimientoHecho = false;
        descriptorListo = false;
        mtuPendiente = false;
        intentosDescubrir = 0;
        tamanoTrozo = 20;
        pasoConexion = "crear el enlace Bluetooth";
        inicioIntentoMs = SystemClock.elapsedRealtime();
        ponerEstado("Conectando con " + nombreObjetivo + "… intento "
                + intentoConexion + " de " + maxIntentosEpisodio);
        actualizarIndicador();
        programar(() -> {
            if (miGeneracion == generacion && conexionEnCurso && !conectado) {
                falloConexion(miGeneracion, pasoConexion, 0, "sin respuesta en 15 s");
            }
        }, 15000);
        try {
            gatt = dispositivoObjetivo.connectGatt(this, false, gattCallback,
                    BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, principal);
        } catch (SecurityException e) {
            conexionEnCurso = false;
            cancelarTemporizadores();
            ponerEstado("Falta el permiso de Bluetooth para conectar. Acéptalo y busca otra vez.");
            actualizarIndicador();
            return;
        }
        if (gatt == null) {
            falloConexion(miGeneracion, pasoConexion, 0, "Android no creó la conexión");
        }
    }

    /** Un intento falló: reintentar la conexión entera o rendirse con datos. */
    private void falloConexion(int miGeneracion, String paso, int codigo, String detalle) {
        if (miGeneracion != generacion || pararTodo) {
            return;
        }
        long segundos = (SystemClock.elapsedRealtime() - inicioIntentoMs) / 1000;
        limpiarGatt(false);
        conectado = false;
        String causa = (codigo != 0 ? "código " + codigo : detalle)
                + ", a los " + segundos + " s";
        if (intentoConexion < maxIntentosEpisodio) {
            long espera = ESPERAS_MS[Math.min(intentoConexion - 1, ESPERAS_MS.length - 1)];
            ponerEstado("Intento " + intentoConexion + " de " + maxIntentosEpisodio
                    + " falló en: " + paso + " (" + causa + ").\n"
                    + "Reintentando solo en " + (espera / 1000) + " s… no toques nada.");
            intentoConexion++;
            actualizarIndicador();
            programar(() -> intentarConexion(miGeneracion), espera);
        } else {
            conexionEnCurso = false;
            cancelarTemporizadores();
            ponerEstado("No se pudo conectar tras " + maxIntentosEpisodio + " intentos. "
                    + "Último fallo en: " + paso + " (" + causa + ").\n"
                    + "Revisa: panel encendido con 5V/2A y cerca; que la app oficial "
                    + "u otro teléfono no estén conectados a él; apaga el panel unos "
                    + "segundos, enciéndelo y toca «Buscar panel». Si repite, copia "
                    + "este mensaje entero y pásamelo.");
            actualizarIndicador();
        }
    }

    private void desconectarAMano() {
        pararLista(null);
        pararTodo = true;
        generacionLista++;
        if (temporizadorLista != null) {
            principal.removeCallbacks(temporizadorLista);
        }
        generacion++;
        generacionEscaneo++;
        cancelarTemporizadores();
        detenerBusqueda();
        buscando = false;
        conexionEnCurso = false;
        conectado = false;
        limpiarGatt(false);
        despertarEsperas();
        ponerEstado("Desconectado. Toca «Buscar panel» cuando quieras conectar.");
        actualizarIndicador();
    }

    private void descubrirServicios(BluetoothGatt g, int miGeneracion) {
        if (descubrimientoHecho || !conexionEnCurso || miGeneracion != generacion) {
            return;
        }
        pasoConexion = "buscar los servicios del panel";
        intentosDescubrir++;
        boolean iniciado = false;
        try {
            iniciado = g.discoverServices();
        } catch (SecurityException e) {
            ponerEstado("Falta el permiso de Bluetooth.");
            return;
        }
        ponerEstado("Enlace creado. Buscando los servicios del panel… intento "
                + intentoConexion + " de " + maxIntentosEpisodio);
        if (!iniciado) {
            if (intentosDescubrir < 4) {
                programar(() -> descubrirServicios(g, miGeneracion), 900);
            } else {
                falloConexion(miGeneracion, pasoConexion, 0,
                        "Android no dejó buscar los servicios");
            }
        }
    }

    private void pedirMtuOCompletar(BluetoothGatt g, int miGeneracion) {
        // MTU fuera del camino crítico: desde el tercer intento ni se pide.
        if (intentoConexion >= 3) {
            completarConexion(g, miGeneracion);
            return;
        }
        pasoConexion = "negociar el tamaño de paquete";
        boolean pedido = false;
        try {
            pedido = g.requestMtu(247);
        } catch (SecurityException ignorado) {
            // Sin MTU se sigue con trozos de 20.
        }
        if (!pedido) {
            completarConexion(g, miGeneracion);
            return;
        }
        mtuPendiente = true;
        programar(() -> {
            if (mtuPendiente && miGeneracion == generacion && conexionEnCurso) {
                mtuPendiente = false;
                completarConexion(g, miGeneracion);
            }
        }, 1500);
    }

    private void completarConexion(BluetoothGatt g, int miGeneracion) {
        if (conectado || !conexionEnCurso || miGeneracion != generacion || g != gatt) {
            return;
        }
        conectado = true;
        conexionEnCurso = false;
        episodiosReconectar = 0;
        cancelarTemporizadores();
        if (dispositivoObjetivo != null) {
            preferencias.edit()
                    .putString("direccion_panel", dispositivoObjetivo.getAddress())
                    .putString("nombre_panel", nombreObjetivo)
                    .apply();
        }
        ponerEstado("Panel conectado. Detectando su tamaño…");
        actualizarIndicador();
        encolarInfoYBrillo();
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int estadoConexion, int nuevoEstado) {
            if (g != gatt) {
                g.close();
                return;
            }
            final int miGeneracion = generacion;
            if (nuevoEstado == BluetoothProfile.STATE_CONNECTED) {
                ponerEstado("Enlace creado. Preparando el panel… intento "
                        + intentoConexion + " de " + maxIntentosEpisodio);
                programar(() -> {
                    if (miGeneracion == generacion && conexionEnCurso
                            && !descubrimientoHecho && g == gatt) {
                        descubrirServicios(g, miGeneracion);
                    }
                }, 700);
            } else if (nuevoEstado == BluetoothProfile.STATE_DISCONNECTED) {
                boolean estabaConectado = conectado;
                boolean estabaEnCurso = conexionEnCurso;
                conectado = false;
                despertarEsperas();
                if (pararTodo) {
                    conexionEnCurso = false;
                    limpiarGatt(false);
                    actualizarIndicador();
                    return;
                }
                if (estabaEnCurso) {
                    falloConexion(miGeneracion, pasoConexion, estadoConexion,
                            "el panel cortó la conexión");
                } else if (estabaConectado) {
                    pararLista(null);
                    limpiarGatt(false);
                    if (episodiosReconectar < 3 && dispositivoObjetivo != null) {
                        episodiosReconectar++;
                        long espera = episodiosReconectar == 1 ? 2000
                                : episodiosReconectar == 2 ? 6000 : 15000;
                        ponerEstado("Se cayó la conexión (código " + estadoConexion
                                + "). Reconectando solo en " + (espera / 1000)
                                + " s… Toca «Desconectar» para parar.");
                        actualizarIndicador();
                        BluetoothDevice objetivo = dispositivoObjetivo;
                        programar(() -> {
                            if (!pararTodo && !conectado && !conexionEnCurso) {
                                iniciarConexion(objetivo, MAX_INTENTOS_AUTO, true);
                            }
                        }, espera);
                    } else {
                        ponerEstado("Panel desconectado (código " + estadoConexion
                                + "). Enciéndelo y toca «Buscar panel».");
                        actualizarIndicador();
                    }
                }
            }
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int estadoMtu) {
            if (g != gatt) {
                return;
            }
            if (estadoMtu == BluetoothGatt.GATT_SUCCESS && mtu > 23) {
                tamanoTrozo = Math.min(mtu - 3, 244);
            }
            if (mtuPendiente && conexionEnCurso) {
                mtuPendiente = false;
                completarConexion(g, generacion);
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int estadoServicios) {
            if (g != gatt) {
                return;
            }
            final int miGeneracion = generacion;
            if (estadoServicios != BluetoothGatt.GATT_SUCCESS) {
                if (intentosDescubrir < 4) {
                    ponerEstado("No se pudieron leer los servicios (código "
                            + estadoServicios + "). Reintentando…");
                    programar(() -> descubrirServicios(g, miGeneracion), 900);
                } else {
                    falloConexion(miGeneracion, pasoConexion, estadoServicios,
                            "no se pudieron leer los servicios");
                }
                return;
            }
            descubrimientoHecho = true;
            // FA02/FA03 en cualquier servicio: el servicio puede ser
            // 000000fa y no 0000fa01 según el modelo.
            BluetoothGattCharacteristic escritura = null;
            BluetoothGattCharacteristic notificaciones = null;
            StringBuilder serviciosVistos = new StringBuilder();
            for (BluetoothGattService servicio : g.getServices()) {
                serviciosVistos.append(servicio.getUuid().toString().substring(4, 8))
                        .append(' ');
                if (escritura == null) {
                    escritura = servicio.getCharacteristic(ESCRITURA);
                }
                if (notificaciones == null) {
                    notificaciones = servicio.getCharacteristic(NOTIFICACIONES);
                }
            }
            if (escritura == null || notificaciones == null) {
                conexionEnCurso = false;
                cancelarTemporizadores();
                limpiarGatt(false);
                ponerEstado("Ese dispositivo no es un panel LED de este tipo: no tiene "
                        + "las características FA02/FA03. Servicios que trae: "
                        + serviciosVistos + "\nBusca el que se llame LED_BLE_… "
                        + "Si era ese, cópiame este mensaje entero.");
                actualizarIndicador();
                return;
            }
            caracteristicaEscritura = escritura;
            pasoConexion = "activar las respuestas del panel";
            ponerEstado("Servicios encontrados. Activando las respuestas del panel…");
            try {
                g.setCharacteristicNotification(notificaciones, true);
                BluetoothGattDescriptor descriptor = notificaciones.getDescriptor(CCCD);
                if (descriptor == null) {
                    descriptorListo = true;
                    pedirMtuOCompletar(g, miGeneracion);
                    return;
                }
                boolean iniciado;
                if (Build.VERSION.SDK_INT >= 33) {
                    iniciado = g.writeDescriptor(descriptor,
                            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                            == BluetoothGatt.GATT_SUCCESS;
                } else {
                    descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    iniciado = g.writeDescriptor(descriptor);
                }
                if (!iniciado) {
                    descriptorListo = true;
                    pedirMtuOCompletar(g, miGeneracion);
                    return;
                }
            } catch (SecurityException e) {
                ponerEstado("Falta el permiso de Bluetooth.");
                return;
            }
            programar(() -> {
                if (!descriptorListo && miGeneracion == generacion && conexionEnCurso) {
                    descriptorListo = true;
                    pedirMtuOCompletar(g, miGeneracion);
                }
            }, 2500);
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor descriptor,
                                      int estadoDescriptor) {
            if (g != gatt || descriptorListo) {
                return;
            }
            descriptorListo = true;
            pedirMtuOCompletar(g, generacion);
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g,
                                          BluetoothGattCharacteristic caracteristica,
                                          int estadoEscritura) {
            if (g != gatt) {
                return;
            }
            estadoUltimaEscritura = estadoEscritura;
            CountDownLatch espera = esperaEscritura;
            if (espera != null) {
                espera.countDown();
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g,
                                            BluetoothGattCharacteristic caracteristica,
                                            byte[] valor) {
            if (g == gatt) {
                recibirNotificacion(valor);
            }
        }

        @SuppressWarnings("deprecation")
        @Override
        public void onCharacteristicChanged(BluetoothGatt g,
                                            BluetoothGattCharacteristic caracteristica) {
            if (g == gatt && Build.VERSION.SDK_INT < 33) {
                recibirNotificacion(caracteristica.getValue());
            }
        }
    };

    private void despertarEsperas() {
        CountDownLatch e1 = esperaEscritura;
        if (e1 != null) e1.countDown();
        CountDownLatch e2 = esperaAck;
        if (e2 != null) e2.countDown();
        CountDownLatch e3 = esperaInfo;
        if (e3 != null) e3.countDown();
    }

    private void recibirNotificacion(byte[] valor) {
        int codigo = Protocolo.codigoAck(valor);
        if (codigo >= 0) {
            codigoAckRecibido = codigo;
            CountDownLatch espera = esperaAck;
            if (espera != null) {
                espera.countDown();
            }
        } else if (Protocolo.esRespuestaInfo(valor)) {
            ultimaRespuestaInfo = valor;
            CountDownLatch espera = esperaInfo;
            if (espera != null) {
                espera.countDown();
            }
        }
    }

    private boolean exigirConexion() {
        if (!conectado || caracteristicaEscritura == null) {
            ponerEstado("Primero conecta el panel: toca «Buscar panel» y luego su nombre en la lista.");
            avisar("El panel no está conectado");
            return false;
        }
        return true;
    }

    // ---------- Envío serializado ----------
    // Todo lo que se escribe al panel pasa por una cola de un hilo: nunca
    // se intercalan trozos de dos paquetes ni se cruzan los ACK.

    private void encolar(Runnable tarea) {
        try {
            colaEnvios.execute(() -> {
                try {
                    tarea.run();
                } catch (Exception e) {
                    ponerEstado("Algo falló al enviar: " + e.getMessage()
                            + ". Si el panel sigue conectado, reintenta.");
                }
            });
        } catch (Exception ignorado) {
            // Cola cerrada al destruir la actividad.
        }
    }

    /** Escribe un paquete por trozos esperando cada escritura. Hilo de la cola. */
    private boolean escribirPaquete(byte[] paquete) {
        BluetoothGatt g = gatt;
        BluetoothGattCharacteristic caracteristica = caracteristicaEscritura;
        if (g == null || caracteristica == null || !conectado) {
            return false;
        }
        for (byte[] trozo : Protocolo.trocear(paquete, Math.max(20, tamanoTrozo))) {
            boolean iniciado = false;
            for (int intento = 0; intento < 6 && !iniciado; intento++) {
                esperaEscritura = new CountDownLatch(1);
                estadoUltimaEscritura = BluetoothGatt.GATT_SUCCESS;
                try {
                    if (Build.VERSION.SDK_INT >= 33) {
                        int resultado = g.writeCharacteristic(caracteristica, trozo,
                                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                        iniciado = (resultado == BluetoothGatt.GATT_SUCCESS);
                    } else {
                        caracteristica.setWriteType(
                                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                        caracteristica.setValue(trozo);
                        iniciado = g.writeCharacteristic(caracteristica);
                    }
                } catch (SecurityException e) {
                    return false;
                }
                if (!iniciado) {
                    try {
                        Thread.sleep(350);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            }
            if (!iniciado) {
                return false;
            }
            try {
                if (!esperaEscritura.await(5, TimeUnit.SECONDS)) {
                    return false;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
            if (!conectado || estadoUltimaEscritura != BluetoothGatt.GATT_SUCCESS) {
                return false;
            }
        }
        return true;
    }

    /**
     * Envía ventanas esperando ACK por código: 1 = ventana aceptada,
     * 3 = hecho, 0 = CRC mal (retransmitir una vez), 2 = rechazado.
     * Devuelve el código final, o -1 si no confirmó.
     */
    private int enviarVentanas(List<byte[]> ventanas, int segundosEspera) {
        for (int retransmision = 0; retransmision < 2; retransmision++) {
            int codigoFinal = -1;
            boolean crcMal = false;
            for (int i = 0; i < ventanas.size(); i++) {
                esperaAck = new CountDownLatch(1);
                codigoAckRecibido = -99;
                if (!escribirPaquete(ventanas.get(i))) {
                    return -1;
                }
                boolean llego;
                try {
                    llego = esperaAck.await(segundosEspera, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return -1;
                }
                if (!llego) {
                    return -1;
                }
                codigoFinal = codigoAckRecibido;
                if (codigoFinal == 0) {
                    crcMal = true;
                    break;
                }
                if (codigoFinal == 2) {
                    return 2;
                }
            }
            if (!crcMal) {
                return codigoFinal;
            }
            // CRC mal: retransmitir el paquete entero una vez.
        }
        return 0;
    }

    /** Comando corto: éxito con ACK 1 o 3. Hilo de la cola. */
    private int enviarComandoYEsperar(byte[] paquete) {
        List<byte[]> una = new ArrayList<>();
        una.add(paquete);
        return enviarVentanas(una, 4);
    }

    private void enviarComando(byte[] paquete, String mensajeOk) {
        guardarPreferencias();
        encolar(() -> {
            int codigo = enviarComandoYEsperar(paquete);
            if (codigo == 1 || codigo == 3) {
                ponerEstado(mensajeOk + ".");
            } else if (codigo == 0 || codigo == 2) {
                ponerEstado("El panel rechazó el comando (código " + codigo
                        + "). Si tiene contraseña, desconecta y vuelve a conectar "
                        + "para que la app te la pida.");
            } else {
                ponerEstado("Se envió, pero el panel no confirmó. Si no hizo caso, "
                        + "revisa que siga encendido y cerca, y reintenta.");
            }
        });
    }

    private void mostrarRanura(int numero) {
        encolar(() -> {
            // Tras enviar sin guardar, el panel ignora mostrar ranura hasta
            // salir del modo DIY y esperar ~1 s.
            enviarComandoYEsperar(Protocolo.salirModoDiy());
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            int codigo = enviarComandoYEsperar(Protocolo.mostrarRanura(numero));
            if (codigo == 1 || codigo == 3) {
                ponerEstado("Mostrando la ranura " + numero
                        + ". Si sale otra, es que esa ranura está vacía y el panel "
                        + "cicla las guardadas.");
            } else {
                ponerEstado("El panel no confirmó mostrar la ranura " + numero + ".");
            }
        });
    }

    private void ponerBrillo(int nivel) {
        barraBrillo.setProgress(nivel);
        etiquetaBrillo.setText("Brillo: " + nivel + (nivel == 0 ? " (parece apagado)" : ""));
        guardarPreferencias();
        if (!conectado) {
            ponerEstado("Brillo guardado a " + nivel
                    + ": se aplicará en cuanto el panel conecte.");
            return;
        }
        enviarComando(Protocolo.brillo(nivel), "Brillo puesto a " + nivel);
    }

    private void ponerReloj() {
        if (!exigirConexion()) {
            return;
        }
        guardarPreferencias();
        Calendar ahora = Calendar.getInstance();
        int diaSemana = ahora.get(Calendar.DAY_OF_WEEK);
        int lunes1 = diaSemana == Calendar.SUNDAY ? 7 : diaSemana - 1;
        byte[] comando = Protocolo.reloj(
                indiceReloj, true, casillaFecha.isChecked(),
                ahora.get(Calendar.YEAR), ahora.get(Calendar.MONTH) + 1,
                ahora.get(Calendar.DAY_OF_MONTH), lunes1);
        enviarComando(comando, "Reloj puesto en el panel");
    }

    private void encolarInfoYBrillo() {
        encolar(() -> {
            Calendar ahora = Calendar.getInstance();
            byte[] comando = Protocolo.pedirInfo(
                    ahora.get(Calendar.HOUR_OF_DAY),
                    ahora.get(Calendar.MINUTE),
                    ahora.get(Calendar.SECOND));
            esperaInfo = new CountDownLatch(1);
            ultimaRespuestaInfo = null;
            boolean escrito = escribirPaquete(comando);
            boolean respondio = false;
            if (escrito) {
                try {
                    respondio = esperaInfo.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] respuesta = ultimaRespuestaInfo;
            int[] info = respondio ? Protocolo.interpretarInfo(respuesta) : null;
            panelProtegido = respondio && Protocolo.tieneContrasena(respuesta);
            if (info != null) {
                anchoDetectado = info[0];
                altoPanelDetectado = info[1];
                altoDetectado = (info[1] >= 32) ? 32 : 16;
                tamanoDetectado = true;
                ponerEstado("Panel conectado: " + info[0] + "×" + info[1]
                        + (panelProtegido ? " · con contraseña" : "")
                        + ".\nEscribe tu texto y toca «Enviar texto al panel».");
            } else {
                anchoDetectado = 64;
                altoPanelDetectado = 16;
                altoDetectado = 16;
                tamanoDetectado = false;
                ponerEstado("Panel conectado, pero no dijo su tamaño. "
                        + "Se supondrá 64×16; si el texto sale a mitad, repetido o "
                        + "torcido, cambia el tamaño en Ajustes.");
            }
            actualizarIndicador();
            principal.post(this::actualizarVistaPrevia);
            principal.post(this::ajustarDibujoAlPanel);
            if (panelProtegido) {
                principal.post(this::pedirContrasena);
            } else {
                enviarComandoYEsperar(Protocolo.brillo(barraBrillo.getProgress()));
                aplicarExtrasAlConectar();
            }
        });
    }

    private void pedirContrasena() {
        EditText campo = new EditText(this);
        campo.setHint("6 dígitos");
        campo.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        campo.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("Este panel tiene contraseña")
                .setMessage("Sin la contraseña el panel descarta todo en silencio. "
                        + "La de fábrica suele ser 123456. Hay que darla en cada conexión.")
                .setView(campo)
                .setPositiveButton("Verificar", (d, w) -> {
                    String clave = campo.getText().toString().trim();
                    if (clave.length() != 6 || !clave.matches("\\d{6}")) {
                        avisar("La contraseña son 6 dígitos");
                        ponerEstado("Panel conectado pero bloqueado: falta la "
                                + "contraseña de 6 dígitos. Desconecta y vuelve a "
                                + "conectar para que la app te la pida otra vez.");
                        return;
                    }
                    encolar(() -> {
                        int codigo = enviarComandoYEsperar(
                                Protocolo.verificarContrasena(clave));
                        if (codigo == 1 || codigo == 3) {
                            panelProtegido = false;
                            ponerEstado("Contraseña aceptada. Panel listo.");
                            enviarComandoYEsperar(
                                    Protocolo.brillo(barraBrillo.getProgress()));
                            aplicarExtrasAlConectar();
                        } else {
                            ponerEstado("El panel no aceptó esa contraseña (código "
                                    + codigo + "). Prueba la de fábrica 123456 o la "
                                    + "que pusieras en la app oficial.");
                        }
                    });
                })
                .setNegativeButton("Ahora no", (d, w) -> ponerEstado(
                        "Panel conectado pero bloqueado: sin contraseña descartará "
                        + "los textos. Desconecta y vuelve a conectar para darla."))
                .show();
    }

    // ---------- Enviar texto y mensajes guardados ----------

    private void enviarTexto() {
        if (!exigirConexion()) {
            return;
        }
        pararLista(null);
        String texto = limpiarTexto(campoTexto.getText().toString());
        if (texto.isEmpty()) {
            avisar("Escribe primero el texto");
            return;
        }
        if (texto.length() > 100) {
            avisar("El texto es muy largo: máximo 100 caracteres");
            return;
        }
        int ranura = ranuraEnviar;
        if (ranura > 0) {
            confirmarGuardarEnRanura(texto, ranura,
                    () -> enviarTextoConfirmado(texto, ranura));
        } else {
            enviarTextoConfirmado(texto, 0);
        }
    }

    private void confirmarGuardarEnRanura(String texto, int ranura, Runnable alConfirmar) {
        boolean probado = ultimoTextoProbado.equals(texto + "|" + altoElegido());
        String aviso = "Vas a guardar «" + texto + "» en la ranura " + ranura
                + " del panel, para llamarlo con el botón " + ranura + " del control. "
                + "Sobrescribe lo que hubiera ahí y no se puede deshacer desde esta app.\n\n"
                + "Aviso del proyecto de código abierto: guardar en ranuras con "
                + "datos dañados puede dejar el panel reiniciándose en bucle. "
                + (probado
                    ? "Este texto exacto ya se envió bien sin guardar, que es lo recomendado."
                    : "Lo recomendado es enviar primero SIN guardar y comprobar "
                      + "que este texto sale bien.")
                + "\n\n¿Guardar de verdad?";
        AlertDialog.Builder dialogo = new AlertDialog.Builder(this)
                .setTitle("Guardar en la ranura " + ranura)
                .setMessage(aviso)
                .setPositiveButton("Sí, guardar", (d, w) -> alConfirmar.run())
                .setNegativeButton("No", null);
        if (!probado) {
            dialogo.setNeutralButton("Enviar sin guardar primero",
                    (d, w) -> enviarTextoConfirmado(texto, 0));
        }
        dialogo.show();
    }

    private void enviarTextoConfirmado(String texto, int ranura) {
        if (envioEnCurso) {
            avisar("Espera a que termine el envío anterior");
            return;
        }
        guardarPreferencias();
        int efecto = VALORES_EFECTO[acotar(indiceEfecto, VALORES_EFECTO.length - 1)];
        int color = VALORES_COLOR[indiceColor];
        int arcoiris = indiceColor == 9 ? 1 : 0;
        int[] colores = indiceColor == 8 ? Protocolo.coloresArcoiris(texto.length()) : null;
        int fondo = casillaFondo.isChecked() ? 0xFF0000 : -1;
        boolean espejo = casillaEspejo.isChecked();
        int velocidad = barraVelocidad.getProgress();
        int alto = altoElegido();
        envioEnCurso = true;
        botonEnviar.setEnabled(false);
        ponerEstado("Enviando «" + texto + "»…");
        encolar(() -> {
            try {
                Protocolo.TextoCodificado codificado = Protocolo.codificarTexto(
                        texto, efecto, velocidad, color, alto, ranura,
                        arcoiris, colores, fondo, espejo);
                int codigo = enviarVentanas(codificado.ventanas, 8);
                String notaSustituidos = (codificado.sustituidos > 0)
                        ? "\nOjo: " + codificado.sustituidos + " carácter(es) no existen "
                          + "en la fuente del panel y salieron como «?»."
                        : "";
                if (codigo == 3) {
                    if (ranura == 0) {
                        ultimoTextoProbado = texto + "|" + alto;
                    }
                    ponerEstado((ranura > 0
                            ? "Guardado en la ranura " + ranura + " y mostrado en el panel."
                            : "Texto enviado. Debe estar viéndose en el panel.")
                            + notaSustituidos);
                } else if (codigo == 1) {
                    ponerEstado("El panel aceptó el texto pero no confirmó el final. "
                            + "Mira si salió en el panel." + notaSustituidos);
                } else if (codigo == 0 || codigo == 2) {
                    ponerEstado("El panel rechazó el texto (código " + codigo
                            + "). Si tiene contraseña, desconecta y vuelve a conectar "
                            + "para darla." + notaSustituidos);
                } else {
                    ponerEstado("El panel no confirmó la recepción. Mira si el texto "
                            + "salió; si no, acércalo, revisa la alimentación 5V/2A "
                            + "y reintenta." + notaSustituidos);
                }
            } catch (IllegalArgumentException e) {
                ponerEstado("No se pudo preparar el texto: " + e.getMessage());
            } finally {
                envioEnCurso = false;
                principal.post(() -> botonEnviar.setEnabled(true));
            }
        });
    }

    private void refrescarMensajes() {
        for (int i = 1; i <= Mensajes.TOTAL; i++) {
            String texto = Mensajes.leer(almacenMensajes, i);
            botonesMensaje[i - 1].setText(i + " · " + texto
                    + (Mensajes.esEjemplo(i, texto) ? " (ejemplo)" : ""));
            botonesMensaje[i - 1].setContentDescription(
                    "Mostrar ahora el mensaje " + i + ": " + texto);
        }
        refrescarLista();
    }

    private void mostrarMensajeGuardado(int numero) {
        if (!exigirConexion()) {
            return;
        }
        pararLista(null);
        String texto = Mensajes.leer(almacenMensajes, numero);
        campoTexto.setText(texto);
        enviarTextoConfirmado(texto, 0);
    }

    private void guardarMensajeEnRanura(int numero) {
        if (!exigirConexion()) {
            return;
        }
        pararLista(null);
        String texto = Mensajes.leer(almacenMensajes, numero);
        confirmarGuardarEnRanura(texto, numero,
                () -> enviarTextoConfirmado(texto, numero));
    }

    private void editarMensaje(int numero) {
        EditText campo = new EditText(this);
        campo.setSingleLine(true);
        campo.setText(Mensajes.leer(almacenMensajes, numero));
        campo.setSelection(campo.getText().length());
        TextView contador = new TextView(this);
        contador.setPadding(dp(20), dp(4), dp(20), 0);
        Runnable actualizarContador = () -> {
            String limpio = Mensajes.limpiar(campo.getText().toString());
            StringBuilder texto = new StringBuilder(limpio.length()
                    + "/" + Mensajes.MAX_CARACTERES);
            String aviso = Mensajes.avisoLongitud(limpio, anchoPanelElegido(),
                    altoElegido(),
                    VALORES_EFECTO[indiceEfecto]
                            == Protocolo.EFECTO_FIJO);
            if (aviso != null) {
                texto.append("\n").append(aviso);
            }
            int noSoportados = Mensajes.noSoportados(limpio, altoElegido());
            if (noSoportados > 0) {
                texto.append("\n").append(noSoportados)
                        .append(" carácter(es) saldrán como «?».");
            }
            contador.setText(texto.toString());
        };
        campo.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                actualizarContador.run();
            }
        });
        actualizarContador.run();
        LinearLayout contenedor = new LinearLayout(this);
        contenedor.setOrientation(LinearLayout.VERTICAL);
        contenedor.addView(campo);
        contenedor.addView(contador);
        new AlertDialog.Builder(this)
                .setTitle("Mensaje " + numero + " (botón " + numero + " del control)")
                .setView(contenedor)
                .setPositiveButton("Guardar en la app", (d, w) -> {
                    try {
                        Mensajes.guardar(almacenMensajes, numero,
                                campo.getText().toString());
                        refrescarMensajes();
                        ponerEstado("Mensaje " + numero + " guardado en la app. "
                                + "Para dejarlo en el botón del control, toca "
                                + "«Ranura " + numero + "» con el panel conectado.");
                    } catch (IllegalArgumentException e) {
                        avisar(e.getMessage());
                    }
                })
                .setNeutralButton("Restablecer ejemplo", (d, w) -> {
                    Mensajes.restablecer(almacenMensajes, numero);
                    refrescarMensajes();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }
    // ---------- Lista en bucle mezclada (1.4) ----------
    // Rota mensajes guardados, GIF + texto, animaciones de biblioteca,
    // imágenes y dibujos. Mensajes/animaciones/GIF+texto de biblioteca se
    // guardan en preferencias; imagen y dibujo del usuario viven en sesión.

    private String describirElemento(ListaMixta.Elemento elemento) {
        if (elemento == null) {
            return "";
        }
        switch (elemento.tipo()) {
            case MENSAJE:
                return "mensaje " + elemento.numeroMensaje() + " «"
                        + Mensajes.leer(almacenMensajes,
                                elemento.numeroMensaje()) + "»";
            case ANIMACION:
                return "animación «" + nombreAnimacion(elemento.id()) + "»";
            case GIF_TEXTO: {
                Plantillas.Plantilla plantilla = Plantillas.porId(elemento.id());
                String texto = elemento.texto() != null ? elemento.texto()
                        : plantilla != null ? plantilla.texto : "";
                return "GIF + texto «" + texto + "»";
            }
            case IMAGEN: {
                ArchivoSesion sesion = contenidosSesion.get(elemento.id());
                return sesion != null ? sesion.que : "imagen de la sesión";
            }
            case DIBUJO:
            default:
                return "el dibujo";
        }
    }

    private void alternarEnLista(int numero) {
        if (lista.sonando()) {
            pararLista("Lista parada: cambiaste los mensajes de la lista.");
        }
        boolean dentro = lista.alternarMensaje(numero);
        guardarPreferencias();
        refrescarLista();
        ponerEstado(dentro
                ? "Mensaje " + numero + " añadido a la lista (posición "
                  + lista.posicionDeMensaje(numero) + ")."
                : "Mensaje " + numero + " fuera de la lista.");
    }

    private void refrescarLista() {
        if (etiquetaLista == null) {
            return;
        }
        principal.post(() -> {
            for (int i = 1; i <= Mensajes.TOTAL; i++) {
                int posicion = lista.posicionDeMensaje(i);
                botonesEnLista[i - 1].setText(posicion > 0
                        ? "En lista · " + posicion : "En lista");
                pintarChip(botonesEnLista[i - 1], posicion > 0);
            }
            if (lista.sonando()) {
                etiquetaLista.setText((lista.pausada() ? "⏸ Pausada" : "▶ Sonando")
                        + ": " + describirElemento(lista.actual()) + " ("
                        + (lista.posicionActual() + 1) + " de " + lista.total()
                        + ", cada " + lista.segundosActual() + " s)");
            } else if (lista.vacia()) {
                etiquetaLista.setText("La lista está vacía: marca mensajes con "
                        + "«En lista» o añade GIF + texto desde Crear.");
            } else {
                StringBuilder sb = new StringBuilder("En la lista, en orden: ");
                List<ListaMixta.Elemento> elementos = lista.elementos();
                for (int i = 0; i < elementos.size(); i++) {
                    if (i > 0) {
                        sb.append(" → ");
                    }
                    sb.append(describirElemento(elementos.get(i)));
                }
                if (lista.hayDeSesion()) {
                    sb.append("\nLa imagen/dibujo de la lista vive solo en "
                            + "esta sesión de la app.");
                }
                etiquetaLista.setText(sb.toString());
            }
            botonListaIniciar.setEnabled(!lista.sonando() && !lista.vacia());
            botonListaPausar.setEnabled(lista.sonando());
            botonListaPausar.setText(lista.pausada() ? "Seguir" : "Pausar");
            botonListaParar.setEnabled(lista.sonando());
        });
    }

    private void iniciarLista() {
        if (!exigirConexion()) {
            return;
        }
        if (lista.vacia()) {
            avisar("Marca primero algún mensaje con «En lista» o añade "
                    + "algo desde Crear");
            return;
        }
        if (envioEnCurso) {
            avisar("Espera a que termine el envío anterior");
            return;
        }
        generacionLista++;
        lista.iniciar();
        refrescarLista();
        enviarActualLista();
    }

    private void enviarActualLista() {
        if (envioEnCurso) {
            final int generacionEspera = generacionLista;
            principal.postDelayed(() -> {
                if (generacionEspera == generacionLista && lista.sonando()
                        && !lista.pausada()) {
                    enviarActualLista();
                }
            }, 800);
            return;
        }
        final int miGeneracion = generacionLista;
        final ListaMixta.Elemento elemento = lista.actual();
        if (elemento == null || !conectado) {
            pararLista("Lista parada: el panel no está conectado.");
            return;
        }
        final String descripcion = describirElemento(elemento);
        // Datos de texto capturados en el hilo principal, como en la 1.3.
        final int efecto = VALORES_EFECTO[acotar(indiceEfecto,
                VALORES_EFECTO.length - 1)];
        final int color = VALORES_COLOR[acotar(indiceColor,
                VALORES_COLOR.length - 1)];
        final int indiceColorCapturado = indiceColor;
        final int fondo = casillaFondo.isChecked() ? 0xFF0000 : -1;
        final boolean espejo = casillaEspejo.isChecked();
        final int velocidad = barraVelocidad.getProgress();
        final int alto = altoElegido();
        envioEnCurso = true;
        ponerEstado("Lista en bucle: " + descripcion + " ("
                + (lista.posicionActual() + 1) + " de " + lista.total() + ").");
        refrescarLista();
        encolar(() -> {
            int codigo;
            try {
                List<byte[]> ventanas;
                int esperaSegundos;
                switch (elemento.tipo()) {
                    case MENSAJE: {
                        String texto = Mensajes.leer(almacenMensajes,
                                elemento.numeroMensaje());
                        int arcoiris = indiceColorCapturado == 9 ? 1 : 0;
                        int[] colores = indiceColorCapturado == 8
                                ? Protocolo.coloresArcoiris(texto.length())
                                : null;
                        ventanas = Protocolo.codificarTexto(texto, efecto,
                                velocidad, color, alto, 0, arcoiris, colores,
                                fondo, espejo).ventanas;
                        esperaSegundos = 8;
                        break;
                    }
                    case ANIMACION:
                        ventanas = Protocolo.codificarImagen(
                                gifAnimacionCompleta(elemento.id()), true, 0);
                        esperaSegundos = 15;
                        break;
                    case GIF_TEXTO:
                        ventanas = Protocolo.codificarImagen(
                                gifTextoDesdeElemento(elemento), true, 0);
                        esperaSegundos = 15;
                        break;
                    case IMAGEN:
                    case DIBUJO:
                    default: {
                        ArchivoSesion sesion =
                                contenidosSesion.get(elemento.id());
                        if (sesion == null) {
                            codigo = -3;
                            ventanas = null;
                            esperaSegundos = 0;
                        } else {
                            ventanas = Protocolo.codificarImagen(
                                    sesion.archivo, sesion.gif, 0);
                            esperaSegundos = 15;
                        }
                        break;
                    }
                }
                codigo = ventanas != null
                        ? enviarVentanas(ventanas, esperaSegundos) : -3;
            } catch (IllegalArgumentException e) {
                codigo = -2;
            }
            envioEnCurso = false;
            final int codigoFinal = codigo;
            principal.post(() -> {
                if (miGeneracion != generacionLista || !lista.sonando()) {
                    return;
                }
                if (codigoFinal != 3 && codigoFinal != 1) {
                    pararLista("Lista parada: el panel no confirmó "
                            + descripcion + " (código " + codigoFinal + ").");
                    return;
                }
                if (lista.pausada()) {
                    refrescarLista();
                    return;
                }
                programarSiguienteLista(miGeneracion);
            });
        });
    }

    private void programarSiguienteLista(int miGeneracion) {
        if (temporizadorLista != null) {
            principal.removeCallbacks(temporizadorLista);
        }
        temporizadorLista = () -> {
            if (miGeneracion != generacionLista || !lista.sonando()
                    || lista.pausada()) {
                return;
            }
            if (!conectado) {
                pararLista("Lista parada: se cayó la conexión.");
                return;
            }
            lista.siguiente();
            enviarActualLista();
        };
        principal.postDelayed(temporizadorLista,
                lista.segundosActual() * 1000L);
    }

    private void pausarOSeguirLista() {
        if (!lista.sonando()) {
            return;
        }
        if (lista.pausada()) {
            if (!exigirConexion()) {
                return;
            }
            lista.seguir();
            refrescarLista();
            enviarActualLista();
        } else {
            lista.pausar();
            generacionLista++;
            if (temporizadorLista != null) {
                principal.removeCallbacks(temporizadorLista);
            }
            ponerEstado("Lista pausada en "
                    + describirElemento(lista.actual())
                    + ". Toca «Seguir» para continuar.");
            refrescarLista();
        }
    }

    /** Para la lista limpio. motivo null = sin tocar el mensaje de estado. */
    private void pararLista(String motivo) {
        boolean sonaba = lista != null && lista.sonando();
        generacionLista++;
        if (temporizadorLista != null) {
            principal.removeCallbacks(temporizadorLista);
            temporizadorLista = null;
        }
        if (lista != null) {
            lista.parar();
        }
        if (sonaba && motivo != null) {
            ponerEstado(motivo);
        }
        refrescarLista();
    }

    // ---------- Crear: imagen, GIF y dibujo (1.3) ----------

    private void elegirImagen() {
        Intent intento = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intento.addCategory(Intent.CATEGORY_OPENABLE);
        intento.setType("image/*");
        try {
            startActivityForResult(intento, CODIGO_IMAGEN);
        } catch (Exception e) {
            avisar("No hay selector de archivos en este teléfono");
        }
    }

    @Override
    protected void onActivityResult(int codigo, int resultado, Intent datos) {
        super.onActivityResult(codigo, resultado, datos);
        if (codigo != CODIGO_IMAGEN || resultado != RESULT_OK
                || datos == null || datos.getData() == null) {
            return;
        }
        final Uri uri = datos.getData();
        ponerEstado("Leyendo la imagen elegida…");
        new Thread(() -> {
            try {
                byte[] bytes;
                try (InputStream entrada = getContentResolver().openInputStream(uri);
                     ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
                    if (entrada == null) {
                        throw new IllegalStateException("No se pudo abrir");
                    }
                    byte[] bufer = new byte[16384];
                    int leidos;
                    while ((leidos = entrada.read(bufer)) > 0) {
                        salida.write(bufer, 0, leidos);
                        if (salida.size() > 3 * 1024 * 1024) {
                            throw new IllegalStateException(
                                    "La imagen pasa de 3 MB: elige una más pequeña");
                        }
                    }
                    bytes = salida.toByteArray();
                }
                principal.post(() -> procesarImagenElegida(bytes));
            } catch (Exception e) {
                ponerEstado("No se pudo leer la imagen: " + e.getMessage());
            }
        }).start();
    }

    private void procesarImagenElegida(byte[] bytes) {
        int anchoPanel = anchoPanelElegido();
        int altoPanel = altoPanelElegido();
        gifBytes = null;
        imagenPixeles = null;
        if (ImagenPanel.esGif(bytes) && bytes.length > 10) {
            gifAncho = (bytes[6] & 0xFF) | ((bytes[7] & 0xFF) << 8);
            gifAlto = (bytes[8] & 0xFF) | ((bytes[9] & 0xFF) << 8);
            gifBytes = bytes;
        }
        Bitmap mapa = decodificarReducido(bytes, 512);
        if (mapa == null) {
            ponerEstado("Ese archivo no se pudo decodificar como imagen.");
            gifBytes = null;
            return;
        }
        mapa = aplicarRotacionExif(mapa, bytes);
        int[] pixeles = new int[mapa.getWidth() * mapa.getHeight()];
        mapa.getPixels(pixeles, 0, mapa.getWidth(), 0, 0,
                mapa.getWidth(), mapa.getHeight());
        imagenOrigenPixeles = pixeles;
        imagenOrigenAncho = mapa.getWidth();
        imagenOrigenAlto = mapa.getHeight();
        if (gifBytes != null) {
            decodificarGifOrigen(bytes);
        } else {
            gifOrigenFotogramas = null;
        }
        imagenPixeles = ImagenPanel.convertir(pixeles, mapa.getWidth(),
                mapa.getHeight(), anchoPanel, altoPanel);
        imagenAncho = anchoPanel;
        imagenAlto = altoPanel;
        vistaPreviaCrear.mostrarPixeles(imagenPixeles, anchoPanel, altoPanel);
        if (gifBytes != null && gifAncho == anchoPanel && gifAlto == altoPanel
                && bytes.length > 256 * 1024) {
            notaCrear.setText("GIF animado de " + gifAncho + "×" + gifAlto
                    + " pero pesa " + (bytes.length / 1024) + " KB: demasiado "
                    + "para enviarlo tal cual con seguridad. Se enviará el "
                    + "primer fotograma como imagen.");
            ponerEstado("GIF demasiado grande para enviar tal cual: irá el "
                    + "primer fotograma.");
        } else if (gifBytes != null && gifAncho == anchoPanel && gifAlto == altoPanel) {
            notaCrear.setText("GIF animado de " + gifAncho + "×" + gifAlto
                    + ", justo el tamaño del panel: se enviará tal cual y el "
                    + "panel lo animará. La previa es el primer fotograma.");
            ponerEstado("GIF listo para enviar (" + (bytes.length / 1024) + " KB).");
        } else if (gifBytes != null) {
            notaCrear.setText("GIF de " + gifAncho + "×" + gifAlto + " y tu panel "
                    + "es " + anchoPanel + "×" + altoPanel + ": al enviarlo se "
                    + "redimensionará solo y seguirá animado. También sirve "
                    + "para el editor GIF + texto.");
            ponerEstado("GIF listo: se redimensionará al panel al enviarlo.");
        } else {
            notaCrear.setText("Foto recortada y reducida a " + anchoPanel + "×"
                    + altoPanel + " puntos, como se ve en la previa.");
            ponerEstado("Imagen lista para enviar.");
        }
        if (fuenteUsuarioGif) {
            actualizarPreviaGif();
            ponerEstado(gifOrigenFotogramas != null
                    ? "Tu GIF ya está en el editor GIF + texto de arriba."
                    : "Tu imagen ya está en el editor GIF + texto de arriba.");
        }
    }

    private Bitmap decodificarReducido(byte[] bytes, int ladoMaximo) {
        BitmapFactory.Options opciones = new BitmapFactory.Options();
        opciones.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opciones);
        if (opciones.outWidth < 1 || opciones.outHeight < 1) {
            return null;
        }
        int muestra = 1;
        while (opciones.outWidth / (muestra * 2) >= ladoMaximo
                || opciones.outHeight / (muestra * 2) >= ladoMaximo) {
            muestra *= 2;
        }
        opciones.inJustDecodeBounds = false;
        opciones.inSampleSize = muestra;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opciones);
    }

    private Bitmap aplicarRotacionExif(Bitmap mapa, byte[] bytes) {
        try {
            ExifInterface exif = new ExifInterface(
                    new java.io.ByteArrayInputStream(bytes));
            int orientacion = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL);
            int grados = orientacion == ExifInterface.ORIENTATION_ROTATE_90 ? 90
                    : orientacion == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : orientacion == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            if (grados == 0) {
                return mapa;
            }
            Matrix matriz = new Matrix();
            matriz.postRotate(grados);
            return Bitmap.createBitmap(mapa, 0, 0, mapa.getWidth(),
                    mapa.getHeight(), matriz, true);
        } catch (Exception ignorado) {
            return mapa;
        }
    }

    private byte[] pngDesdePixeles(int[] pixeles, int ancho, int alto) {
        if (pixeles == null || pixeles.length != ancho * alto) {
            throw new IllegalArgumentException("Píxeles no coinciden con el tamaño");
        }
        int[] argb = new int[pixeles.length];
        for (int i = 0; i < pixeles.length; i++) {
            argb[i] = 0xFF000000 | pixeles[i];
        }
        Bitmap mapa = Bitmap.createBitmap(argb, ancho, alto,
                Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        mapa.compress(Bitmap.CompressFormat.PNG, 100, salida);
        return salida.toByteArray();
    }

    private void enviarImagen() {
        if (!exigirConexion()) {
            return;
        }
        boolean gifUtil = gifBytes != null && gifAncho == anchoPanelElegido()
                && gifAlto == altoPanelElegido()
                && gifBytes.length <= 256 * 1024;
        if (!gifUtil && gifOrigenFotogramas != null
                && !gifOrigenFotogramas.isEmpty()) {
            // GIF de otro tamaño: se redimensiona fotograma a fotograma
            // al tamaño del panel y se envía animado igual.
            ponerEstado("Redimensionando tu GIF al tamaño del panel…");
            new Thread(() -> {
                try {
                    int ancho = anchoPanelElegido();
                    int alto = altoPanelElegido();
                    List<int[]> fotogramas = new ArrayList<>();
                    for (int[] fotograma : gifOrigenFotogramas) {
                        fotogramas.add(ImagenPanel.convertir(fotograma,
                                gifOrigenAncho, gifOrigenAlto, ancho, alto));
                    }
                    int[] retardos = new int[fotogramas.size()];
                    java.util.Arrays.fill(retardos,
                            Math.max(5, gifOrigenRetardoMs / 10));
                    byte[] gif = CodificadorGif.codificar(fotogramas, ancho,
                            alto, retardos);
                    principal.post(() -> {
                        if (ranuraCrear > 0) {
                            confirmarGuardarGenerico("el GIF redimensionado",
                                    ranuraCrear, gif,
                                    () -> enviarBytesImagen(gif, true,
                                            ranuraCrear,
                                            "el GIF redimensionado"));
                        } else {
                            enviarBytesImagen(gif, true, 0,
                                    "el GIF redimensionado");
                        }
                    });
                } catch (IllegalArgumentException e) {
                    ponerEstado("No se pudo redimensionar el GIF: "
                            + e.getMessage());
                }
            }).start();
            return;
        }
        if (!gifUtil && imagenPixeles == null) {
            avisar("Elige primero una imagen o un GIF");
            return;
        }
        if (!gifUtil && (imagenAncho != anchoPanelElegido()
                || imagenAlto != altoPanelElegido())) {
            avisar("El tamaño del panel cambió desde que elegiste la imagen: "
                    + "vuelve a elegirla");
            ponerEstado("La imagen se preparó para " + imagenAncho + "×"
                    + imagenAlto + " y ahora el tamaño es "
                    + anchoPanelElegido() + "×" + altoPanelElegido()
                    + ". Vuelve a elegirla para prepararla al tamaño nuevo.");
            return;
        }
        final byte[] archivo = gifUtil ? gifBytes
                : pngDesdePixeles(imagenPixeles, imagenAncho, imagenAlto);
        final boolean esGif = gifUtil;
        final String que = esGif ? "el GIF animado" : "la imagen";
        if (ranuraCrear > 0) {
            confirmarGuardarGenerico(que, ranuraCrear, archivo,
                    () -> enviarBytesImagen(archivo, esGif, ranuraCrear, que));
        } else {
            enviarBytesImagen(archivo, esGif, 0, que);
        }
    }

    private void enviarDibujo() {
        if (!exigirConexion()) {
            return;
        }
        if (dibujo.vacio()) {
            avisar("Dibuja algo primero");
            return;
        }
        ajustarDibujoAlPanel();
        final byte[] archivo = pngDesdePixeles(dibujo.pixeles(),
                dibujo.ancho(), dibujo.alto());
        if (ranuraCrear > 0) {
            confirmarGuardarGenerico("el dibujo", ranuraCrear, archivo,
                    () -> enviarBytesImagen(archivo, false, ranuraCrear, "el dibujo"));
        } else {
            enviarBytesImagen(archivo, false, 0, "el dibujo");
        }
    }

    private void enviarBytesImagen(byte[] archivo, boolean gif, int ranura,
                                   String que) {
        boolean listaSonaba = lista.sonando();
        pararLista(null);
        if (envioEnCurso) {
            avisar(listaSonaba
                    ? "Lista parada: toca otra vez para enviar"
                    : "Espera a que termine el envío anterior");
            return;
        }
        envioEnCurso = true;
        botonEnviarImagen.setEnabled(false);
        botonEnviarDibujo.setEnabled(false);
        if (botonEnviarGifTexto != null) {
            botonEnviarGifTexto.setEnabled(false);
        }
        ponerEstado("Enviando " + que + " (" + Math.max(1, archivo.length / 1024)
                + " KB)…");
        encolar(() -> {
            try {
                int codigo = enviarVentanas(
                        Protocolo.codificarImagen(archivo, gif, ranura), 15);
                if (codigo == 3) {
                    if (ranura == 0) {
                        ultimoContenidoProbado = que + "|" + archivo.length
                                + "|" + java.util.Arrays.hashCode(archivo);
                    }
                    ponerEstado(ranura > 0
                            ? "Guardado en la ranura " + ranura + " y mostrado: "
                              + que + "."
                            : "Enviado: debe estar viéndose " + que + " en el panel.");
                } else if (codigo == 1) {
                    ponerEstado("El panel aceptó " + que
                            + " pero no confirmó el final. Mira si salió.");
                } else if (codigo == 0 || codigo == 2) {
                    ponerEstado("El panel rechazó " + que + " (código " + codigo
                            + "). Si tiene contraseña, desconecta y vuelve a "
                            + "conectar para darla.");
                } else {
                    ponerEstado("El panel no confirmó la recepción de " + que
                            + ". Mira si salió; si no, acércalo y reintenta.");
                }
            } finally {
                envioEnCurso = false;
                principal.post(() -> {
                    botonEnviarImagen.setEnabled(true);
                    botonEnviarDibujo.setEnabled(true);
                    if (botonEnviarGifTexto != null) {
                        botonEnviarGifTexto.setEnabled(true);
                    }
                });
            }
        });
    }

    private void confirmarGuardarGenerico(String que, int ranura, byte[] archivo,
                                          Runnable alConfirmar) {
        boolean probado = ultimoContenidoProbado.equals(que + "|" + archivo.length
                + "|" + java.util.Arrays.hashCode(archivo));
        new AlertDialog.Builder(this)
                .setTitle("Guardar en la ranura " + ranura)
                .setMessage("Vas a guardar " + que + " en la ranura " + ranura
                        + " del panel, para llamarlo con el botón " + ranura
                        + " del control. Sobrescribe lo que hubiera ahí y no se "
                        + "puede deshacer desde esta app.\n\n"
                        + "Aviso del proyecto de código abierto: guardar en "
                        + "ranuras con datos dañados puede dejar el panel "
                        + "reiniciándose en bucle. "
                        + (probado
                            ? "Esto exacto ya se envió bien sin guardar, "
                              + "que es lo recomendado."
                            : "Lo recomendado es enviar primero SIN guardar "
                              + "y comprobar que sale bien.")
                        + "\n\n¿Guardar de verdad?")
                .setPositiveButton("Sí, guardar", (d, w) -> alConfirmar.run())
                .setNegativeButton("No", null)
                .show();
    }

    private void guardarDibujo() {
        preferencias.edit().putString("dibujo_guardado", dibujo.aTexto()).apply();
    }

    private void ajustarDibujoAlPanel() {
        int ancho = anchoPanelElegido();
        int alto = altoPanelElegido();
        if (dibujo.ancho() != ancho || dibujo.alto() != alto) {
            boolean pierde = false;
            for (int y = 0; y < dibujo.alto() && !pierde; y++) {
                for (int x = 0; x < dibujo.ancho(); x++) {
                    if ((x >= ancho || y >= alto) && dibujo.colorEn(x, y) != 0) {
                        pierde = true;
                        break;
                    }
                }
            }
            dibujo.redimensionar(ancho, alto);
            if (pierde) {
                ponerEstado("Ojo: el dibujo se recortó a " + ancho + "×" + alto
                        + " (tamaño del panel) y se perdió lo que quedaba fuera.");
            }
            vistaDibujo.refrescar();
            guardarDibujo();
        }
    }


    // ---------- GIF + texto y biblioteca (1.4) ----------
    // Como los contenidos de fábrica: animación a un lado y texto al otro
    // moviéndose. No hay formato nativo multi-área verificable en el
    // protocolo abierto, así que la app compone un GIF del tamaño exacto
    // del panel (CompositorGifTexto + CodificadorGif) y lo envía con el
    // marco GIF de siempre.

    private static final String[] NOMBRES_MOVIMIENTO_GIF = {
            "Fijo", "Arriba → abajo", "Abajo → arriba",
            "Izquierda → derecha", "Derecha → izquierda (marquesina)",
            "Rebote", "Parpadeo"};
    private static final CompositorGifTexto.Movimiento[] MOVIMIENTOS_GIF = {
            CompositorGifTexto.Movimiento.FIJO,
            CompositorGifTexto.Movimiento.ARRIBA_ABAJO,
            CompositorGifTexto.Movimiento.ABAJO_ARRIBA,
            CompositorGifTexto.Movimiento.IZQUIERDA_DERECHA,
            CompositorGifTexto.Movimiento.DERECHA_IZQUIERDA,
            CompositorGifTexto.Movimiento.REBOTE,
            CompositorGifTexto.Movimiento.PARPADEO};
    private static final int[] ANCHOS_ZONA_GIF = {16, 24, 32, 48};

    private void construirTarjetaGifTexto(LinearLayout seccion) {
        LinearLayout tarjeta = tarjeta();
        tarjeta.addView(tituloTarjeta("GIF + texto", R.drawable.ic_zap));
        tarjeta.addView(nota("Como los que traía el panel: una animación a un "
                + "lado y tu texto al otro, moviéndose. La vista previa de "
                + "arriba se anima tal como saldrá."));

        tarjeta.addView(etiqueta("Plantillas listas"));
        chipsPlantilla = new Button[Plantillas.TODAS.length];
        for (int i = 0; i < Plantillas.TODAS.length; i++) {
            final Plantillas.Plantilla plantilla = Plantillas.TODAS[i];
            chipsPlantilla[i] = chip(plantilla.nombre);
            chipsPlantilla[i].setContentDescription(
                    "Plantilla " + plantilla.nombre);
            chipsPlantilla[i].setOnClickListener(v -> aplicarPlantilla(plantilla));
        }
        tarjeta.addView(filaChips(chipsPlantilla));

        tarjeta.addView(etiqueta("Animación"));
        chipsFuenteGif = new Button[2];
        chipsFuenteGif[0] = chip("Biblioteca");
        chipsFuenteGif[1] = chip("Mi GIF o imagen");
        chipsFuenteGif[0].setOnClickListener(v -> {
            fuenteUsuarioGif = false;
            pintarChipsGif();
            actualizarPreviaGif();
        });
        chipsFuenteGif[1].setOnClickListener(v -> {
            fuenteUsuarioGif = true;
            pintarChipsGif();
            if (imagenOrigenPixeles == null && gifOrigenFotogramas == null) {
                ponerEstado("Elige primero tu GIF o imagen en la tarjeta "
                        + "«Imagen o GIF» de abajo; luego vuelve aquí.");
            }
            actualizarPreviaGif();
        });
        tarjeta.addView(filaChips(chipsFuenteGif));

        chipsAnimacion = new Button[Animaciones.TODAS.length];
        for (int i = 0; i < Animaciones.TODAS.length; i++) {
            final Animaciones.Animacion animacion = Animaciones.TODAS[i];
            chipsAnimacion[i] = chip(animacion.nombre);
            chipsAnimacion[i].setContentDescription(
                    "Animación " + animacion.nombre);
            chipsAnimacion[i].setOnClickListener(v -> {
                animacionElegida = animacion.id;
                fuenteUsuarioGif = false;
                pintarChipsGif();
                actualizarPreviaGif();
            });
        }
        tarjeta.addView(filaChips(chipsAnimacion));

        tarjeta.addView(etiqueta("Texto"));
        campoTextoGif = new EditText(this);
        campoTextoGif.setHint("Ej.: TAXI LIBRE");
        campoTextoGif.setHintTextColor(COLOR_SUAVE);
        campoTextoGif.setTextColor(COLOR_TEXTO);
        campoTextoGif.setTextSize(18);
        campoTextoGif.setSingleLine(true);
        campoTextoGif.setMinHeight(dp(58));
        campoTextoGif.setBackground(fondoBorde(COLOR_TARJETA_2, 14, COLOR_BORDE));
        campoTextoGif.setPadding(dp(14), dp(8), dp(14), dp(8));
        campoTextoGif.setText("TAXI LIBRE");
        campoTextoGif.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (!restaurando) {
                    actualizarPreviaGif();
                }
            }
        });
        tarjeta.addView(campoTextoGif);

        tarjeta.addView(etiqueta("Color del texto"));
        chipsColorGif = new Button[8];
        for (int i = 0; i < 8; i++) {
            final int color = VALORES_COLOR[i];
            chipsColorGif[i] = chip("● " + NOMBRES_COLOR[i]);
            chipsColorGif[i].setContentDescription(
                    "Color del texto GIF " + NOMBRES_COLOR[i]);
            chipsColorGif[i].setOnClickListener(v -> {
                colorTextoGif = color;
                pintarChipsGif();
                actualizarPreviaGif();
            });
        }
        tarjeta.addView(filaChips(chipsColorGif));

        tarjeta.addView(etiqueta("Movimiento del texto"));
        chipsMovimientoGif = new Button[NOMBRES_MOVIMIENTO_GIF.length];
        for (int i = 0; i < NOMBRES_MOVIMIENTO_GIF.length; i++) {
            final int indice = i;
            chipsMovimientoGif[i] = chip(NOMBRES_MOVIMIENTO_GIF[i]);
            chipsMovimientoGif[i].setOnClickListener(v -> {
                indiceMovimientoGif = indice;
                pintarChipsGif();
                actualizarPreviaGif();
            });
        }
        tarjeta.addView(filaChips(chipsMovimientoGif));

        tarjeta.addView(etiqueta("Lado de la animación y su ancho"));
        chipsLadoGif = new Button[2];
        chipsLadoGif[0] = chip("Animación a la izquierda");
        chipsLadoGif[1] = chip("Animación a la derecha");
        chipsLadoGif[0].setOnClickListener(v -> {
            ladoAnimacionGif = 0;
            pintarChipsGif();
            actualizarPreviaGif();
        });
        chipsLadoGif[1].setOnClickListener(v -> {
            ladoAnimacionGif = 1;
            pintarChipsGif();
            actualizarPreviaGif();
        });
        tarjeta.addView(filaChips(chipsLadoGif));
        chipsAnchoZona = new Button[ANCHOS_ZONA_GIF.length];
        for (int i = 0; i < ANCHOS_ZONA_GIF.length; i++) {
            final int ancho = ANCHOS_ZONA_GIF[i];
            chipsAnchoZona[i] = chip(ancho + " puntos");
            chipsAnchoZona[i].setOnClickListener(v -> {
                anchoZonaGif = ancho;
                pintarChipsGif();
                actualizarPreviaGif();
            });
        }
        tarjeta.addView(filaChips(chipsAnchoZona));

        etiquetaVelocidadGif = etiqueta("Velocidad del texto: 1");
        tarjeta.addView(etiquetaVelocidadGif);
        barraVelocidadGif = barra();
        barraVelocidadGif.setMax(3);
        barraVelocidadGif.setProgress(0);
        barraVelocidadGif.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean usuario) {
                etiquetaVelocidadGif.setText(
                        "Velocidad del texto: " + (p + 1));
                if (usuario) {
                    actualizarPreviaGif();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                guardarPreferencias();
            }
        });
        tarjeta.addView(barraVelocidadGif);

        notaGif = nota("");
        tarjeta.addView(notaGif);

        botonEnviarGifTexto = botonPrimario("Enviar GIF + texto al panel",
                R.drawable.ic_send);
        botonEnviarGifTexto.setOnClickListener(v -> enviarGifTexto());
        tarjeta.addView(botonEnviarGifTexto);
        Button botonAnadirGifLista = botonSecundario("Añadir a la lista",
                R.drawable.ic_list_music);
        botonAnadirGifLista.setOnClickListener(v -> anadirGifTextoALista());
        Button botonSoloAnimacion = botonSecundario("Solo la animación",
                R.drawable.ic_play);
        botonSoloAnimacion.setOnClickListener(v -> enviarSoloAnimacion());
        tarjeta.addView(fila(botonAnadirGifLista, botonSoloAnimacion));
        seccion.addView(tarjeta);
    }

    private void pintarChipsGif() {
        if (chipsAnimacion == null) {
            return;
        }
        for (int i = 0; i < chipsAnimacion.length; i++) {
            pintarChip(chipsAnimacion[i], !fuenteUsuarioGif
                    && Animaciones.TODAS[i].id.equals(animacionElegida));
        }
        pintarChip(chipsFuenteGif[0], !fuenteUsuarioGif);
        pintarChip(chipsFuenteGif[1], fuenteUsuarioGif);
        for (int i = 0; i < chipsColorGif.length; i++) {
            pintarChip(chipsColorGif[i], VALORES_COLOR[i] == colorTextoGif);
        }
        for (int i = 0; i < chipsMovimientoGif.length; i++) {
            pintarChip(chipsMovimientoGif[i], i == indiceMovimientoGif);
        }
        pintarChip(chipsLadoGif[0], ladoAnimacionGif == 0);
        pintarChip(chipsLadoGif[1], ladoAnimacionGif == 1);
        for (int i = 0; i < chipsAnchoZona.length; i++) {
            pintarChip(chipsAnchoZona[i], ANCHOS_ZONA_GIF[i] == anchoZonaGif);
        }
        for (int i = 0; i < chipsPlantilla.length; i++) {
            pintarChip(chipsPlantilla[i],
                    Plantillas.TODAS[i].id.equals(plantillaElegida));
        }
    }

    private void aplicarPlantilla(Plantillas.Plantilla plantilla) {
        plantillaElegida = plantilla.id;
        animacionElegida = plantilla.animacionId;
        fuenteUsuarioGif = false;
        colorTextoGif = plantilla.colorTexto;
        campoTextoGif.setText(plantilla.texto);
        switch (plantilla.movimiento) {
            case FIJO: indiceMovimientoGif = 0; break;
            case PARPADEO: indiceMovimientoGif = 6; break;
            case IZQUIERDA: indiceMovimientoGif = 4; break;
            case DERECHA: indiceMovimientoGif = 3; break;
            default: indiceMovimientoGif = 1; break;
        }
        pintarChipsGif();
        actualizarPreviaGif();
        ponerEstado("Plantilla «" + plantilla.nombre + "» puesta. "
                + "Toca «Enviar GIF + texto al panel».");
    }

    /** Fotogramas de la zona de animación según la fuente elegida. */
    private List<int[]> fotogramasZonaGif(int anchoZona, int altoPanel,
                                          boolean deUsuario, String animacionId) {
        List<int[]> zona = new ArrayList<>();
        if (deUsuario && gifOrigenFotogramas != null
                && !gifOrigenFotogramas.isEmpty()) {
            for (int[] fotograma : gifOrigenFotogramas) {
                zona.add(ImagenPanel.convertir(fotograma, gifOrigenAncho,
                        gifOrigenAlto, anchoZona, altoPanel));
            }
        } else if (deUsuario && imagenOrigenPixeles != null) {
            zona.add(ImagenPanel.convertir(imagenOrigenPixeles,
                    imagenOrigenAncho, imagenOrigenAlto, anchoZona, altoPanel));
        } else {
            int[][] fotogramas = Animaciones.fotogramas(
                    animacionId, anchoZona, altoPanel);
            for (int[] fotograma : fotogramas) {
                zona.add(fotograma);
            }
        }
        return zona;
    }

    private CompositorGifTexto.Config configGifTexto(String texto,
            String animacionId, int color, int indiceMovimiento, int lado,
            int anchoZona, int velocidad, boolean deUsuario) {
        int anchoPanel = anchoPanelElegido();
        int altoPanel = altoPanelElegido();
        int zona = Math.max(8, Math.min(anchoZona, anchoPanel - 16));
        List<int[]> fotogramas = fotogramasZonaGif(zona, altoPanel,
                deUsuario, animacionId);
        int retardoCs = deUsuario ? Math.max(5, gifOrigenRetardoMs / 10)
                : Math.max(5, Animaciones.retardoMs(animacionId) / 10);
        return new CompositorGifTexto.Config.Builder(anchoPanel, altoPanel)
                .animacion(fotogramas, zona, altoPanel)
                .ladoAnimacion(lado == 1
                        ? CompositorGifTexto.Lado.DERECHA
                        : CompositorGifTexto.Lado.IZQUIERDA)
                .texto(texto)
                .colorTexto(color)
                .movimiento(MOVIMIENTOS_GIF[acotar(indiceMovimiento,
                        MOVIMIENTOS_GIF.length - 1)])
                .velocidad(Math.max(1, velocidad))
                .retardoCs(retardoCs)
                .build();
    }

    private CompositorGifTexto.Config configGifTextoActual() {
        return configGifTexto(
                limpiarTexto(campoTextoGif.getText().toString()),
                animacionElegida, colorTextoGif, indiceMovimientoGif,
                ladoAnimacionGif, anchoZonaGif,
                barraVelocidadGif.getProgress() + 1, fuenteUsuarioGif);
    }

    private void actualizarPreviaGif() {
        if (campoTextoGif == null || vistaPreviaCrear == null) {
            return;
        }
        try {
            CompositorGifTexto.Composicion composicion =
                    CompositorGifTexto.componer(configGifTextoActual());
            List<int[]> fotogramas = composicion.fotogramas;
            int[] retardos = composicion.retardosCs;
            if (fotogramas.size() > 160) {
                int salto = (fotogramas.size() + 159) / 160;
                List<int[]> pocos = new ArrayList<>();
                int[] retardosPocos = new int[(fotogramas.size() + salto - 1)
                        / salto];
                for (int i = 0, j = 0; i < fotogramas.size(); i += salto, j++) {
                    pocos.add(fotogramas.get(i));
                    retardosPocos[j] = retardos[i] * salto;
                }
                fotogramas = pocos;
                retardos = retardosPocos;
            }
            vistaPreviaCrear.mostrarAnimacion(fotogramas, retardos,
                    composicion.ancho, composicion.alto);
            String fuente = fuenteUsuarioGif
                    ? (gifOrigenFotogramas != null
                        ? "tu GIF" : "tu imagen")
                    : "animación «" + nombreAnimacion(animacionElegida) + "»";
            notaGif.setText("Previa animada: " + fuente + " de "
                    + Math.min(anchoZonaGif, anchoPanelElegido() - 16)
                    + " puntos a la "
                    + (ladoAnimacionGif == 1 ? "derecha" : "izquierda")
                    + " y el texto «"
                    + limpiarTexto(campoTextoGif.getText().toString())
                    + "» " + NOMBRES_MOVIMIENTO_GIF[indiceMovimientoGif]
                    .toLowerCase(java.util.Locale.ROOT)
                    + ". Toca la previa para pausarla.");
            notaCrear.setText("Así saldrá el GIF + texto en el panel ("
                    + composicion.ancho + "×" + composicion.alto + ").");
        } catch (IllegalArgumentException e) {
            notaGif.setText("No se pudo componer: " + e.getMessage());
        }
    }

    private String nombreAnimacion(String id) {
        Animaciones.Animacion animacion = Animaciones.porId(id);
        return animacion != null ? animacion.nombre : id;
    }

    private void enviarGifTexto() {
        if (!exigirConexion()) {
            return;
        }
        String texto = limpiarTexto(campoTextoGif.getText().toString());
        if (texto.isEmpty()) {
            avisar("Escribe el texto que va junto a la animación");
            return;
        }
        if (fuenteUsuarioGif && imagenOrigenPixeles == null
                && gifOrigenFotogramas == null) {
            avisar("Elige primero tu GIF o imagen abajo");
            return;
        }
        guardarPreferencias();
        ponerEstado("Componiendo el GIF + texto…");
        new Thread(() -> {
            try {
                CompositorGifTexto.Resultado resultado =
                        CompositorGifTexto.generarGif(configGifTextoActual());
                principal.post(() -> {
                    if (resultado.reducido) {
                        ponerEstado(resultado.aviso);
                    }
                    if (ranuraCrear > 0) {
                        confirmarGuardarGenerico("el GIF + texto",
                                ranuraCrear, resultado.gif,
                                () -> enviarBytesImagen(resultado.gif, true,
                                        ranuraCrear, "el GIF + texto"));
                    } else {
                        enviarBytesImagen(resultado.gif, true, 0,
                                "el GIF + texto");
                    }
                });
            } catch (IllegalArgumentException e) {
                ponerEstado("No se pudo componer el GIF + texto: "
                        + e.getMessage());
            }
        }).start();
    }

    private void enviarSoloAnimacion() {
        if (!exigirConexion()) {
            return;
        }
        String id = animacionElegida;
        new Thread(() -> {
            try {
                byte[] gif = gifAnimacionCompleta(id);
                principal.post(() -> {
                    if (ranuraCrear > 0) {
                        confirmarGuardarGenerico("la animación «"
                                        + nombreAnimacion(id) + "»",
                                ranuraCrear, gif,
                                () -> enviarBytesImagen(gif, true, ranuraCrear,
                                        "la animación"));
                    } else {
                        enviarBytesImagen(gif, true, 0, "la animación «"
                                + nombreAnimacion(id) + "»");
                    }
                });
            } catch (IllegalArgumentException e) {
                ponerEstado("No se pudo preparar la animación: "
                        + e.getMessage());
            }
        }).start();
    }

    /** GIF de una animación de biblioteca a panel completo. */
    private byte[] gifAnimacionCompleta(String id) {
        int ancho = anchoPanelElegido();
        int alto = altoPanelElegido();
        int[][] fotogramas = Animaciones.fotogramas(id, ancho, alto);
        List<int[]> lista = new ArrayList<>();
        for (int[] fotograma : fotogramas) {
            lista.add(fotograma);
        }
        int[] retardos = new int[lista.size()];
        java.util.Arrays.fill(retardos,
                Math.max(5, Animaciones.retardoMs(id) / 10));
        return CodificadorGif.codificar(lista, ancho, alto, retardos);
    }

    /** GIF+texto de una plantilla (o del editor codificado en el id). */
    private byte[] gifTextoDesdeElemento(ListaMixta.Elemento elemento) {
        String id = elemento.id();
        Plantillas.Plantilla plantilla = Plantillas.porId(id);
        if (plantilla != null) {
            String texto = elemento.texto() != null
                    ? elemento.texto() : plantilla.texto;
            int movimiento;
            switch (plantilla.movimiento) {
                case FIJO: movimiento = 0; break;
                case PARPADEO: movimiento = 6; break;
                case IZQUIERDA: movimiento = 4; break;
                case DERECHA: movimiento = 3; break;
                default: movimiento = 1; break;
            }
            return CompositorGifTexto.generarGif(configGifTexto(texto,
                    plantilla.animacionId, plantilla.colorTexto, movimiento,
                    0, 32, 1, false)).gif;
        }
        // Id del editor: animacion.colorHex.movimiento.lado.ancho.velocidad
        String[] partes = id.split("\\.");
        String animacionId = partes[0];
        int color = 0xFFFF00;
        int movimiento = 1;
        int lado = 0;
        int ancho = 32;
        int velocidad = 1;
        try {
            if (partes.length >= 6) {
                color = Integer.parseInt(partes[1], 16);
                movimiento = Integer.parseInt(partes[2]);
                lado = Integer.parseInt(partes[3]);
                ancho = Integer.parseInt(partes[4]);
                velocidad = Integer.parseInt(partes[5]);
            }
        } catch (NumberFormatException ignorado) {
            // Id viejo o raro: valores por defecto.
        }
        String texto = elemento.texto() != null ? elemento.texto() : "";
        return CompositorGifTexto.generarGif(configGifTexto(texto,
                animacionId, color, movimiento, lado, ancho, velocidad,
                false)).gif;
    }

    private void anadirGifTextoALista() {
        String texto = limpiarTexto(campoTextoGif.getText().toString());
        if (texto.isEmpty()) {
            avisar("Escribe el texto que va junto a la animación");
            return;
        }
        if (lista.sonando()) {
            pararLista("Lista parada: cambiaste la lista.");
        }
        if (fuenteUsuarioGif) {
            if (imagenOrigenPixeles == null && gifOrigenFotogramas == null) {
                avisar("Elige primero tu GIF o imagen abajo");
                return;
            }
            ponerEstado("Componiendo el GIF + texto para la lista…");
            new Thread(() -> {
                try {
                    CompositorGifTexto.Resultado resultado =
                            CompositorGifTexto.generarGif(
                                    configGifTextoActual());
                    principal.post(() -> {
                        String idSesion = guardarEnSesion(resultado.gif, true,
                                "el GIF + texto «" + texto + "»");
                        lista.anadir(ListaMixta.Elemento.imagen(idSesion));
                        guardarPreferencias();
                        refrescarLista();
                        ponerEstado("GIF + texto «" + texto + "» añadido a "
                                + "la lista (posición " + lista.total()
                                + "). Como lleva tu imagen, vive solo en "
                                + "esta sesión de la app.");
                    });
                } catch (IllegalArgumentException e) {
                    ponerEstado("No se pudo componer: " + e.getMessage());
                }
            }).start();
            return;
        }
        String id;
        if (plantillaElegida != null
                && Plantillas.porId(plantillaElegida) != null
                && Plantillas.porId(plantillaElegida).texto.equals(texto)
                && Plantillas.porId(plantillaElegida).animacionId
                        .equals(animacionElegida)) {
            id = plantillaElegida;
        } else {
            id = animacionElegida + "."
                    + Integer.toHexString(colorTextoGif) + "."
                    + indiceMovimientoGif + "." + ladoAnimacionGif + "."
                    + anchoZonaGif + "."
                    + (barraVelocidadGif.getProgress() + 1);
        }
        lista.anadir(ListaMixta.Elemento.gifTexto(id, texto));
        guardarPreferencias();
        refrescarLista();
        ponerEstado("GIF + texto «" + texto + "» añadido a la lista "
                + "(posición " + lista.total() + "). Ve a Guardados e "
                + "inicia la lista cuando quieras.");
    }

    private String guardarEnSesion(byte[] archivo, boolean gif, String que) {
        String id = "s" + (++contadorSesion);
        contenidosSesion.put(id, new ArchivoSesion(archivo, gif, que));
        return id;
    }

    private void anadirImagenALista() {
        boolean gifUtil = gifBytes != null && gifAncho == anchoPanelElegido()
                && gifAlto == altoPanelElegido()
                && gifBytes.length <= 256 * 1024;
        if (!gifUtil && imagenPixeles == null) {
            avisar("Elige primero una imagen o un GIF");
            return;
        }
        if (lista.sonando()) {
            pararLista("Lista parada: cambiaste la lista.");
        }
        byte[] archivo = gifUtil ? gifBytes
                : pngDesdePixeles(imagenPixeles, imagenAncho, imagenAlto);
        String que = gifUtil ? "el GIF animado" : "la imagen";
        String idSesion = guardarEnSesion(archivo, gifUtil, que);
        lista.anadir(ListaMixta.Elemento.imagen(idSesion));
        guardarPreferencias();
        refrescarLista();
        ponerEstado("Añadido a la lista: " + que + " (posición "
                + lista.total() + "). Vive solo en esta sesión.");
    }

    private void anadirDibujoALista() {
        if (dibujo.vacio()) {
            avisar("Dibuja algo primero");
            return;
        }
        if (lista.sonando()) {
            pararLista("Lista parada: cambiaste la lista.");
        }
        ajustarDibujoAlPanel();
        byte[] archivo = pngDesdePixeles(dibujo.pixeles(),
                dibujo.ancho(), dibujo.alto());
        String idSesion = guardarEnSesion(archivo, false, "el dibujo");
        lista.anadir(ListaMixta.Elemento.dibujo(idSesion));
        guardarPreferencias();
        refrescarLista();
        ponerEstado("Dibujo añadido a la lista (posición " + lista.total()
                + "). Vive solo en esta sesión.");
    }

    private void anadirAnimacionALista() {
        if (lista.sonando()) {
            pararLista("Lista parada: cambiaste la lista.");
        }
        lista.anadir(ListaMixta.Elemento.animacion(animacionElegida));
        guardarPreferencias();
        refrescarLista();
        ponerEstado("Animación «" + nombreAnimacion(animacionElegida)
                + "» añadida a la lista (posición " + lista.total() + ").");
    }

    /** Decodifica los fotogramas de un GIF del usuario (máx. 24). */
    @SuppressWarnings("deprecation")
    private void decodificarGifOrigen(byte[] bytes) {
        gifOrigenFotogramas = null;
        gifOrigenRetardoMs = 100;
        try {
            android.graphics.Movie pelicula =
                    android.graphics.Movie.decodeByteArray(bytes, 0,
                            bytes.length);
            if (pelicula == null || pelicula.width() < 1
                    || pelicula.height() < 1) {
                return;
            }
            int duracion = pelicula.duration();
            if (duracion <= 0) {
                duracion = 1000;
            }
            int paso = Math.max(50, duracion / 24);
            gifOrigenRetardoMs = paso;
            int ancho = Math.min(256, pelicula.width());
            int alto = Math.max(1, Math.round(
                    (float) pelicula.height() * ancho / pelicula.width()));
            alto = Math.min(256, alto);
            List<int[]> fotogramas = new ArrayList<>();
            for (int t = 0; t < duracion && fotogramas.size() < 24; t += paso) {
                Bitmap mapa = Bitmap.createBitmap(ancho, alto,
                        Bitmap.Config.ARGB_8888);
                Canvas lienzo = new Canvas(mapa);
                lienzo.scale((float) ancho / pelicula.width(),
                        (float) alto / pelicula.height());
                pelicula.setTime(t);
                pelicula.draw(lienzo, 0, 0);
                int[] pixeles = new int[ancho * alto];
                mapa.getPixels(pixeles, 0, ancho, 0, 0, ancho, alto);
                fotogramas.add(pixeles);
                mapa.recycle();
            }
            if (!fotogramas.isEmpty()) {
                gifOrigenFotogramas = fotogramas;
                gifOrigenAncho = ancho;
                gifOrigenAlto = alto;
            }
        } catch (Exception ignorado) {
            gifOrigenFotogramas = null;
        }
    }

    // ---------- Copia exportable (1.4) ----------

    private void exportarCopia() {
        StringBuilder sb = new StringBuilder();
        sb.append("PanelLED-Carro copia v1\n");
        for (int i = 1; i <= Mensajes.TOTAL; i++) {
            sb.append(i).append('=')
                    .append(Mensajes.leer(almacenMensajes, i)).append('\n');
        }
        sb.append("lista=").append(lista.aTexto()).append('\n');
        sb.append("segundos=").append(lista.segundos()).append('\n');
        Intent intento = new Intent(Intent.ACTION_SEND);
        intento.setType("text/plain");
        intento.putExtra(Intent.EXTRA_SUBJECT, "Copia PanelLED-Carro");
        intento.putExtra(Intent.EXTRA_TEXT, sb.toString());
        try {
            startActivity(Intent.createChooser(intento, "Guardar copia"));
        } catch (Exception e) {
            avisar("No hay app para compartir en este teléfono");
        }
    }

    private void importarCopia() {
        EditText campo = new EditText(this);
        campo.setHint("Pega aquí la copia exportada");
        campo.setMinLines(6);
        new AlertDialog.Builder(this)
                .setTitle("Importar copia")
                .setMessage("Sustituye tus mensajes y tu lista por los de "
                        + "la copia pegada.")
                .setView(campo)
                .setPositiveButton("Importar", (d, w) -> {
                    int importados = 0;
                    for (String linea : campo.getText().toString()
                            .split("\n")) {
                        int igual = linea.indexOf('=');
                        if (igual < 1) {
                            continue;
                        }
                        String clave = linea.substring(0, igual).trim();
                        String valor = linea.substring(igual + 1).trim();
                        try {
                            int numero = Integer.parseInt(clave);
                            if (numero >= 1 && numero <= Mensajes.TOTAL
                                    && !valor.isEmpty()) {
                                Mensajes.guardar(almacenMensajes, numero,
                                        valor);
                                importados++;
                            }
                        } catch (NumberFormatException e) {
                            if (clave.equals("lista")) {
                                pararLista(null);
                                lista = ListaMixta.desdeTexto(valor,
                                        lista.segundos());
                            } else if (clave.equals("segundos")) {
                                try {
                                    lista.setSegundos(
                                            Integer.parseInt(valor));
                                } catch (NumberFormatException ignorado) {
                                    // Segundos corruptos: se quedan los de antes.
                                }
                            }
                        } catch (IllegalArgumentException ignorado) {
                            // Mensaje inválido en la copia: se salta.
                        }
                    }
                    guardarPreferencias();
                    refrescarMensajes();
                    barraSegundosLista.setProgress(lista.segundos()
                            - ListaReproduccion.SEGUNDOS_MIN);
                    ponerEstado(importados > 0
                            ? "Copia importada: " + importados
                              + " mensajes y la lista restaurados."
                            : "No se encontró ningún mensaje en ese texto. "
                              + "Pega la copia completa exportada.");
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // ---------- Ajustes nuevos (1.3) ----------

    private void olvidarPanel() {
        String nombre = preferencias.getString("nombre_panel", null);
        if (nombre == null
                && preferencias.getString("direccion_panel", null) == null) {
            avisar("No hay ningún panel guardado");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Olvidar panel guardado")
                .setMessage("La app dejará de conectar sola con «"
                        + (nombre != null ? nombre : "el panel guardado")
                        + "». Podrás buscarlo y conectarlo a mano cuando quieras, "
                        + "y al conectar se volverá a guardar.")
                .setPositiveButton("Olvidar", (d, w) -> {
                    // Cortar conexión/reconexión pendiente para que no se
                    // vuelva a guardar la dirección al reconectar solo.
                    if (conectado || conexionEnCurso || buscando) {
                        desconectarAMano();
                    }
                    preferencias.edit().remove("direccion_panel")
                            .remove("nombre_panel").apply();
                    ponerEstado("Panel olvidado. Toca «Buscar panel» para "
                            + "conectar a mano.");
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /**
     * Tras conectar (y ya con la contraseña dada si la había): orientación
     * 180 si está activada y texto al conectar solo si su interruptor está
     * encendido (por defecto apagado). Hilo de la cola.
     */
    private void aplicarExtrasAlConectar() {
        if (casillaOrientacion.isChecked()) {
            enviarComandoYEsperar(Protocolo.orientacion(2));
            preferencias.edit().putBoolean("orientacion_hubo", true).apply();
        } else if (preferencias.getBoolean("orientacion_hubo", false)) {
            // El panel puede recordar el giro tras apagar: deshacerlo una vez.
            enviarComandoYEsperar(Protocolo.orientacion(0));
            preferencias.edit().putBoolean("orientacion_hubo", false).apply();
        }
        if (casillaEnviarAlConectar.isChecked()) {
            principal.post(() -> {
                String texto = limpiarTexto(campoTexto.getText().toString());
                if (conectado && !texto.isEmpty() && !envioEnCurso) {
                    enviarTextoConfirmado(texto, 0);
                }
            });
        }
    }

}
