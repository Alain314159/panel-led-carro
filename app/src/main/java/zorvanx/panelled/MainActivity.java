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
import android.graphics.Color;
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
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Method;
import java.util.ArrayList;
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
    private Spinner selectorColor;
    private Spinner selectorEfecto;
    private Spinner selectorTamano;
    private Spinner selectorRanura;
    private Spinner selectorMostrar;
    private Spinner selectorReloj;
    private CheckBox casillaEspejo;
    private CheckBox casillaFondo;
    private CheckBox casillaFecha;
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

    // ---------- Interfaz ----------

    private int dp(int valor) {
        return Math.round(valor * getResources().getDisplayMetrics().density);
    }

    private TextView etiqueta(String texto) {
        TextView t = new TextView(this);
        t.setText(texto);
        t.setTextSize(15);
        t.setTextColor(Color.rgb(33, 33, 33));
        t.setPadding(0, dp(14), 0, dp(4));
        return t;
    }

    private Spinner selector(String[] opciones) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, opciones);
        s.setAdapter(a);
        s.setMinimumHeight(dp(52));
        return s;
    }

    private Button boton(String texto) {
        Button b = new Button(this);
        b.setText(texto);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setMinHeight(dp(56));
        return b;
    }

    private LinearLayout fila(Button... botones) {
        LinearLayout fila = new LinearLayout(this);
        fila.setOrientation(LinearLayout.HORIZONTAL);
        for (Button b : botones) {
            fila.addView(b, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        return fila;
    }

    private void construirInterfaz() {
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setPadding(dp(16), dp(12), dp(16), dp(24));

        TextView titulo = new TextView(this);
        titulo.setText("Panel LED Carro");
        titulo.setTextSize(24);
        titulo.setTextColor(Color.rgb(13, 71, 161));
        raiz.addView(titulo);

        TextView subtitulo = new TextView(this);
        subtitulo.setText("Texto para tu panel LED por Bluetooth. Sin internet.");
        subtitulo.setTextSize(14);
        subtitulo.setTextColor(Color.DKGRAY);
        raiz.addView(subtitulo);

        indicador = new TextView(this);
        indicador.setTextSize(15);
        indicador.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams paramsIndicador = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        paramsIndicador.topMargin = dp(12);
        raiz.addView(indicador, paramsIndicador);

        estado = new TextView(this);
        estado.setTextSize(15);
        estado.setTextIsSelectable(true);
        estado.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        estado.setPadding(dp(10), dp(10), dp(10), dp(10));
        estado.setBackgroundColor(Color.rgb(227, 242, 253));
        LinearLayout.LayoutParams paramsEstado = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        paramsEstado.topMargin = dp(8);
        raiz.addView(estado, paramsEstado);

        botonBuscar = boton("Buscar panel");
        botonBuscar.setContentDescription("Buscar el panel LED por Bluetooth");
        botonBuscar.setOnClickListener(v -> buscarPanel(false));
        botonDesconectar = boton("Desconectar");
        botonDesconectar.setOnClickListener(v -> desconectarAMano());
        raiz.addView(fila(botonBuscar, botonDesconectar));

        listaDispositivos = new ListView(this);
        adaptadorLista = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        listaDispositivos.setAdapter(adaptadorLista);
        listaDispositivos.setOnItemClickListener((padre, vista, posicion, id) -> {
            if (posicion < dispositivos.size() && !conexionEnCurso && !conectado) {
                iniciarConexion(dispositivos.get(posicion), MAX_INTENTOS_MANUAL, false);
            }
        });
        raiz.addView(listaDispositivos, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(132)));

        raiz.addView(etiqueta("Texto a mostrar"));
        campoTexto = new EditText(this);
        campoTexto.setHint("Ej.: TAXI LIBRE");
        campoTexto.setSingleLine(true);
        campoTexto.setMinHeight(dp(56));
        raiz.addView(campoTexto);

        raiz.addView(etiqueta("Vista previa (orientativa)"));
        vistaPrevia = new VistaPreviaPanel(this);
        vistaPrevia.setContentDescription("Vista previa en píxeles del texto");
        raiz.addView(vistaPrevia, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        notaVistaPrevia = new TextView(this);
        notaVistaPrevia.setTextSize(13);
        notaVistaPrevia.setTextColor(Color.DKGRAY);
        notaVistaPrevia.setPadding(0, dp(4), 0, 0);
        raiz.addView(notaVistaPrevia);
        TextView avisoPrevia = new TextView(this);
        avisoPrevia.setText("El brillo y la velocidad reales se ven en el panel. "
                + "Toca la previa para pausarla.");
        avisoPrevia.setTextSize(12);
        avisoPrevia.setTextColor(Color.DKGRAY);
        raiz.addView(avisoPrevia);

        raiz.addView(etiqueta("Color"));
        selectorColor = selector(NOMBRES_COLOR);
        raiz.addView(selectorColor);

        raiz.addView(etiqueta("Efecto"));
        selectorEfecto = selector(NOMBRES_EFECTO);
        raiz.addView(selectorEfecto);

        etiquetaVelocidad = etiqueta("Velocidad: 80 (0 lento, 100 rápido)");
        raiz.addView(etiquetaVelocidad);
        barraVelocidad = new SeekBar(this);
        barraVelocidad.setMax(100);
        barraVelocidad.setProgress(80);
        barraVelocidad.setMinimumHeight(dp(48));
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
        raiz.addView(barraVelocidad);

        raiz.addView(etiqueta("Tamaño del panel"));
        selectorTamano = selector(TAMANOS);
        raiz.addView(selectorTamano);
        TextView notaTamano = new TextView(this);
        notaTamano.setText("Si el texto sale a mitad, repetido o torcido, prueba otro "
                + "tamaño: lo que manda es el alto (16 o 32).");
        notaTamano.setTextSize(12);
        notaTamano.setTextColor(Color.DKGRAY);
        raiz.addView(notaTamano);

        casillaEspejo = new CheckBox(this);
        casillaEspejo.setText("Espejo para parabrisas (legible desde fuera)");
        casillaEspejo.setMinHeight(dp(52));
        raiz.addView(casillaEspejo);
        casillaFondo = new CheckBox(this);
        casillaFondo.setText("Fondo rojo de alerta");
        casillaFondo.setMinHeight(dp(52));
        raiz.addView(casillaFondo);

        raiz.addView(etiqueta("Guardar en el control remoto"));
        String[] ranuras = new String[10];
        ranuras[0] = "No guardar, solo mostrar ahora";
        for (int i = 1; i <= 9; i++) {
            ranuras[i] = "Guardar en la ranura " + i + " (botón " + i + " del control)";
        }
        selectorRanura = selector(ranuras);
        raiz.addView(selectorRanura);

        botonEnviar = boton("Enviar texto al panel");
        botonEnviar.setTextSize(19);
        botonEnviar.setMinHeight(dp(68));
        botonEnviar.setOnClickListener(v -> enviarTexto());
        LinearLayout.LayoutParams paramsEnviar = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        paramsEnviar.topMargin = dp(16);
        raiz.addView(botonEnviar, paramsEnviar);

        raiz.addView(etiqueta("Mensajes guardados (botones 1-9 del control)"));
        TextView notaMensajes = new TextView(this);
        notaMensajes.setText("Toca un mensaje para mostrarlo ahora sin grabarlo. "
                + "«Guardar en ranura» lo deja en ese botón del control.");
        notaMensajes.setTextSize(12);
        notaMensajes.setTextColor(Color.DKGRAY);
        raiz.addView(notaMensajes);
        for (int i = 1; i <= Mensajes.TOTAL; i++) {
            final int numero = i;
            Button botonMensaje = boton("");
            botonMensaje.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
            botonMensaje.setOnClickListener(v -> mostrarMensajeGuardado(numero));
            botonesMensaje[i - 1] = botonMensaje;
            raiz.addView(botonMensaje);
            Button botonEditar = boton("Editar");
            botonEditar.setMinHeight(dp(48));
            botonEditar.setOnClickListener(v -> editarMensaje(numero));
            Button botonGuardarRanura = boton("Guardar en ranura " + numero);
            botonGuardarRanura.setMinHeight(dp(48));
            botonGuardarRanura.setOnClickListener(v -> guardarMensajeEnRanura(numero));
            raiz.addView(fila(botonEditar, botonGuardarRanura));
        }

        etiquetaBrillo = etiqueta("Brillo: 60");
        raiz.addView(etiquetaBrillo);
        barraBrillo = new SeekBar(this);
        barraBrillo.setMax(100);
        barraBrillo.setProgress(60);
        barraBrillo.setMinimumHeight(dp(48));
        barraBrillo.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean usuario) {
                etiquetaBrillo.setText("Brillo: " + p + (p == 0 ? " (parece apagado)" : ""));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                ponerBrillo(s.getProgress());
            }
        });
        raiz.addView(barraBrillo);
        Button botonDia = boton("Día (85)");
        botonDia.setOnClickListener(v -> ponerBrillo(85));
        Button botonNoche = boton("Noche (15)");
        botonNoche.setOnClickListener(v -> ponerBrillo(15));
        Button botonApagarPanel = boton("Apagar");
        botonApagarPanel.setOnClickListener(v -> {
            if (exigirConexion()) {
                enviarComando(Protocolo.encendido(false), "Panel apagado");
            }
        });
        raiz.addView(fila(botonDia, botonNoche, botonApagarPanel));

        Button botonEncender = boton("Encender panel");
        botonEncender.setOnClickListener(v -> {
            if (exigirConexion()) {
                enviarComando(Protocolo.encendido(true), "Panel encendido");
            }
        });
        raiz.addView(botonEncender);

        raiz.addView(etiqueta("Mostrar una ranura guardada"));
        String[] numeros = {"1", "2", "3", "4", "5", "6", "7", "8", "9"};
        selectorMostrar = selector(numeros);
        Button botonMostrar = boton("Mostrar");
        botonMostrar.setOnClickListener(v -> {
            if (exigirConexion()) {
                int n = selectorMostrar.getSelectedItemPosition() + 1;
                mostrarRanura(n);
            }
        });
        LinearLayout filaRanura = new LinearLayout(this);
        filaRanura.setOrientation(LinearLayout.HORIZONTAL);
        filaRanura.addView(selectorMostrar, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        filaRanura.addView(botonMostrar, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        raiz.addView(filaRanura);

        raiz.addView(etiqueta("Reloj en el panel"));
        String[] estilosReloj = new String[9];
        for (int i = 0; i <= 8; i++) {
            estilosReloj[i] = "Estilo de reloj " + i;
        }
        selectorReloj = selector(estilosReloj);
        raiz.addView(selectorReloj);
        casillaFecha = new CheckBox(this);
        casillaFecha.setText("Mostrar también la fecha");
        casillaFecha.setMinHeight(dp(52));
        raiz.addView(casillaFecha);
        Button botonReloj = boton("Poner el reloj");
        botonReloj.setOnClickListener(v -> ponerReloj());
        raiz.addView(botonReloj);

        TextView nota = new TextView(this);
        nota.setText("\nAyuda: alimenta el panel con USB de 5V/2A. Solo admite un "
                + "teléfono conectado: si la app oficial u otro teléfono están "
                + "conectados a él, esta app no podrá entrar. Si la conexión falla, "
                + "la app reintenta sola varias veces; el mensaje de arriba dice el "
                + "paso, el código y el intento. Los mensajes de ejemplo se editan "
                + "con «Editar» y quedan guardados en la app aunque cierres.");
        nota.setTextSize(13);
        nota.setTextColor(Color.DKGRAY);
        raiz.addView(nota);

        ScrollView desplazamiento = new ScrollView(this);
        desplazamiento.addView(raiz);
        setContentView(desplazamiento);

        campoTexto.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                actualizarVistaPrevia();
            }
        });
        AdapterView.OnItemSelectedListener oyentePrevia =
                new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> padre, View vista,
                                                 int posicion, long id) {
                actualizarVistaPrevia();
            }
            @Override public void onNothingSelected(AdapterView<?> padre) {}
        };
        selectorColor.setOnItemSelectedListener(oyentePrevia);
        selectorEfecto.setOnItemSelectedListener(oyentePrevia);
        selectorTamano.setOnItemSelectedListener(oyentePrevia);
    }

    private int acotar(int valor, int maximo) {
        return Math.max(0, Math.min(maximo, valor));
    }

    private void restaurarPreferencias() {
        campoTexto.setText(preferencias.getString("texto", "TAXI LIBRE"));
        selectorColor.setSelection(acotar(preferencias.getInt("color", 0), NOMBRES_COLOR.length - 1));
        selectorEfecto.setSelection(acotar(preferencias.getInt("efecto", 0), NOMBRES_EFECTO.length - 1));
        selectorTamano.setSelection(acotar(preferencias.getInt("tamano", 0), TAMANOS.length - 1));
        selectorReloj.setSelection(acotar(preferencias.getInt("reloj_estilo", 0), 8));
        casillaEspejo.setChecked(preferencias.getBoolean("espejo", false));
        casillaFondo.setChecked(preferencias.getBoolean("fondo", false));
        casillaFecha.setChecked(preferencias.getBoolean("reloj_fecha", false));
        int velocidad = acotar(preferencias.getInt("velocidad", 80), 100);
        barraVelocidad.setProgress(velocidad);
        etiquetaVelocidad.setText("Velocidad: " + velocidad + " (0 lento, 100 rápido)");
        int brillo = acotar(preferencias.getInt("brillo", 60), 100);
        barraBrillo.setProgress(brillo);
        etiquetaBrillo.setText("Brillo: " + brillo);
    }

    private void guardarPreferencias() {
        if (preferencias == null || campoTexto == null) {
            return;
        }
        preferencias.edit()
                .putString("texto", campoTexto.getText().toString())
                .putInt("color", selectorColor.getSelectedItemPosition())
                .putInt("efecto", selectorEfecto.getSelectedItemPosition())
                .putInt("tamano", selectorTamano.getSelectedItemPosition())
                .putInt("reloj_estilo", selectorReloj.getSelectedItemPosition())
                .putBoolean("espejo", casillaEspejo.isChecked())
                .putBoolean("fondo", casillaFondo.isChecked())
                .putBoolean("reloj_fecha", casillaFecha.isChecked())
                .putInt("velocidad", barraVelocidad.getProgress())
                .putInt("brillo", barraBrillo.getProgress())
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
                indicador.setBackgroundColor(Color.rgb(200, 230, 201));
            } else if (conexionEnCurso) {
                indicador.setText("● Conectando… intento " + intentoConexion
                        + " de " + maxIntentosEpisodio);
                indicador.setBackgroundColor(Color.rgb(255, 249, 196));
            } else if (buscando) {
                indicador.setText("● Buscando panel…");
                indicador.setBackgroundColor(Color.rgb(255, 249, 196));
            } else {
                indicador.setText("○ Panel sin conectar");
                indicador.setBackgroundColor(Color.rgb(238, 238, 238));
            }
            botonBuscar.setEnabled(!conexionEnCurso && !buscando);
            botonDesconectar.setEnabled(conectado || conexionEnCurso);
            listaDispositivos.setEnabled(!conexionEnCurso && !conectado);
        });
    }

    private int altoElegido() {
        int posicion = selectorTamano.getSelectedItemPosition();
        if (posicion >= 1 && posicion <= 3) {
            return 16;
        }
        if (posicion == 4) {
            return 32;
        }
        return altoDetectado;
    }

    private int anchoPanelElegido() {
        int posicion = selectorTamano.getSelectedItemPosition();
        if (posicion == 0) {
            return tamanoDetectado ? anchoDetectado : 64;
        }
        return ANCHOS_TAMANO[posicion];
    }

    private int altoPanelElegido() {
        int posicion = selectorTamano.getSelectedItemPosition();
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
        int indiceColor = acotar(selectorColor.getSelectedItemPosition(), VALORES_COLOR.length - 1);
        int efecto = VALORES_EFECTO[acotar(selectorEfecto.getSelectedItemPosition(),
                VALORES_EFECTO.length - 1)];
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
        if (!tamanoDetectado && selectorTamano.getSelectedItemPosition() == 0) {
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
        temporizadores.add(tarea);
        principal.postDelayed(() -> {
            temporizadores.remove(tarea);
            tarea.run();
        }, esperaMs);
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
        pararTodo = true;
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
                selectorReloj.getSelectedItemPosition(), true, casillaFecha.isChecked(),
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
                        + "torcido, cambia el tamaño en la lista de abajo.");
            }
            actualizarIndicador();
            principal.post(this::actualizarVistaPrevia);
            if (panelProtegido) {
                principal.post(this::pedirContrasena);
            } else {
                enviarComandoYEsperar(Protocolo.brillo(barraBrillo.getProgress()));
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
        String texto = limpiarTexto(campoTexto.getText().toString());
        if (texto.isEmpty()) {
            avisar("Escribe primero el texto");
            return;
        }
        if (texto.length() > 100) {
            avisar("El texto es muy largo: máximo 100 caracteres");
            return;
        }
        int ranura = selectorRanura.getSelectedItemPosition();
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
        int efecto = VALORES_EFECTO[acotar(selectorEfecto.getSelectedItemPosition(),
                VALORES_EFECTO.length - 1)];
        int indiceColor = acotar(selectorColor.getSelectedItemPosition(),
                VALORES_COLOR.length - 1);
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
    }

    private void mostrarMensajeGuardado(int numero) {
        if (!exigirConexion()) {
            return;
        }
        String texto = Mensajes.leer(almacenMensajes, numero);
        campoTexto.setText(texto);
        enviarTextoConfirmado(texto, 0);
    }

    private void guardarMensajeEnRanura(int numero) {
        if (!exigirConexion()) {
            return;
        }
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
                    VALORES_EFECTO[selectorEfecto.getSelectedItemPosition()]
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
                                + "«Guardar en ranura " + numero + "» con el panel conectado.");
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
}
