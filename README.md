# Panel LED Carro

[![Última versión](https://img.shields.io/github/v/release/Alain314159/panel-led-carro)](https://github.com/Alain314159/panel-led-carro/releases/latest)
[![Licencia MIT](https://img.shields.io/github/license/Alain314159/panel-led-carro)](LICENSE)
[![CI](https://github.com/Alain314159/panel-led-carro/actions/workflows/ci.yml/badge.svg)](https://github.com/Alain314159/panel-led-carro/actions/workflows/ci.yml)

App Android ligera y de código abierto para programar un panel LED flexible
tipo iPixel Color (los que se anuncian por Bluetooth como `LED_BLE_…` y
traen control remoto con botones 1-9), sin la app oficial de ~149 MB.

## Descargar / Download

- **APK directo (GitHub Releases):**
  [PanelLED-Carro-1.4.apk](https://github.com/Alain314159/panel-led-carro/releases/download/v1.4/PanelLED-Carro-1.4.apk)
  (150.228 bytes, firmado por zorvanx).
  SHA-256: `81bdda9a2a3c5534609b6a1f95f9d969ab78f218d83b09bb9142d6158f9a5c81`
  Todas las versiones: https://github.com/Alain314159/panel-led-carro/releases
- **Obtainium** (actualizaciones automáticas desde GitHub):
  [añadir con un toque](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22zorvanx.panelled%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FAlain314159%2Fpanel-led-carro%22%2C%22author%22%3A%22zorvanx%22%2C%22name%22%3A%22Panel%20LED%20Carro%22%2C%22preferredApkIndex%22%3A0%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3A%20false%2C%20%5C%22fallbackToOlderReleases%5C%22%3A%20true%2C%20%5C%22apkFilterRegEx%5C%22%3A%20%5C%22PanelLED-Carro-.%2Aapk%5C%22%7D%22%7D),
  o en Obtainium toca «Añadir app» y pega
  `https://github.com/Alain314159/panel-led-carro`
  (configuración lista en [`obtainium.json`](obtainium.json)).

> English: download the APK from GitHub Releases above, or add this
> repository to Obtainium for automatic updates. The app interface is
> currently in Spanish.

Ojo con las firmas: el APK de GitHub/Obtainium va firmado con la clave
del desarrollador. Si en el futuro instalas desde una tienda que compila
desde el código (p. ej. F-Droid), esa copia irá firmada con la clave de
la tienda y no se podrá instalar encima de esta sin desinstalar antes
(y al revés).

- APK de unos 150 KB. Sin internet, sin cuentas, sin rastreo.
- Diseño oscuro tipo tablero de carro (1.3): tarjetas, pestañas
  Mensaje / Guardados / Crear / Ajustes, iconos Lucide y vista previa
  LED protagonista con píxeles brillantes.
- Interfaz en español, pensada para teléfonos modestos (Android 8 o más nuevo).

## Qué hace

- Busca paneles por Bluetooth y conecta (servicio `FA01`, escritura `FA02`,
  notificaciones `FA03`).
- Detecta el tamaño del panel preguntándoselo; si no responde, se puede
  elegir a mano (16×64, 16×96, 16×128, 32×128).
- Envía texto personalizado (con acentos y ñ) con color, efecto
  (desplazamiento a izquierda/derecha, fijo, parpadeo, respiración, nieve,
  láser) y velocidad.
- Brillo, encender/apagar.
- Guardar el texto en las ranuras 1-9 del panel para llamarlo con los
  botones del control remoto, con aviso de riesgo (ver abajo), y mostrar
  una ranura guardada.
- 9 mensajes editables para carro (DISPONIBLE, OCUPADO, PRECAUCIÓN…),
  vista previa en píxeles antes de enviar, reloj, arcoíris, espejo para
  parabrisas, fondo rojo de alerta y botones rápidos de brillo
  Día/Noche/Apagar.
- Conexión con reintentos automáticos (hasta 5) si el Bluetooth corta con
  el error 133, tan típico en MIUI; reconecta sola al último panel.
- **GIF + texto** (1.4): como los contenidos de fábrica del panel, una
  animación a un lado y tu texto al otro moviéndose (arriba→abajo,
  abajo→arriba, marquesina, rebote, parpadeo, fijo). Biblioteca propia de
  20 animaciones para carro (taxi, flechas, corazón, alerta…) y 20
  plantillas listas (TAXI LIBRE, DISPONIBLE, PRECAUCIÓN…), o tu propio
  GIF/imagen como animación. Lado, ancho de la zona, color y velocidad
  editables, con vista previa animada tal como saldrá. El protocolo
  abierto no tiene un formato multi-área verificable, así que la app
  compone un GIF del tamaño exacto del panel con codificador propio y lo
  envía con el marco GIF de siempre; si pasa de 256 KB se reduce solo
  (colores/fotogramas) y lo avisa.
- **Lista en bucle mezclada** (1.4): rota mensajes guardados, GIF +
  texto, animaciones, imágenes y dibujos, uno tras otro con tiempo por
  elemento, pausa y parada; se detiene limpia si se cae la conexión.
  Mensajes, animaciones y GIF + texto de biblioteca quedan guardados;
  imagen y dibujo tuyos viven solo en la sesión.
- **Imagen y GIF** (1.3, mejorado en 1.4): elige una foto y se
  recorta/reduce al tamaño del panel con vista previa en píxeles antes
  de enviar. Un GIF de cualquier tamaño se redimensiona fotograma a
  fotograma al panel y sigue animado. Sin permiso amplio de archivos:
  selector del sistema.
- **Copia exportable** (1.4): exporta e importa tus 9 mensajes y tu
  lista como texto, sin nube ni cuenta.
- **Dibujar** (1.3): rejilla táctil del tamaño del panel con lápiz de
  colores, borrador, rellenar, deshacer y limpiar; el dibujo se guarda
  solo en la app y se envía (o se guarda en ranura con confirmación).
- **Ajustes** (1.3): girar el panel 180°, olvidar el panel guardado,
  niveles de brillo Día/Noche editables y enviar el texto al conectar
  solo si activas su interruptor (apagado por defecto).

## Cómo probarla en 1 minuto

1. Instala `PanelLED-Carro-1.4.apk` (Android pedirá permitir instalar apps
   de esta fuente la primera vez).
2. Enciende el panel con USB de **5V/2A** (cargador de teléfono o del carro;
   no el puerto USB de música del carro).
3. Abre la app, toca **Buscar panel** y acepta el permiso de Bluetooth.
4. Toca el panel en la lista (el que dice `LED_BLE_…`, marcado con ★).
5. Escribe un texto corto, por ejemplo `HOLA`, y toca **Enviar texto al panel**.

Si no aparece el panel: acércalo al teléfono, comprueba que esté encendido y
que ningún otro teléfono ni la app oficial estén conectados a él (el panel
solo admite una conexión). En Android 11 o más viejo también hay que tener
activada la Ubicación (GPS) para buscar por Bluetooth.

## Aviso sobre las ranuras 1-9

El proyecto pypixelcolor advierte: guardar contenido en las ranuras con
datos dañados puede dejar el panel reiniciándose en bucle. Por eso la app
pide confirmación antes de guardar y recomienda enviar primero **sin**
guardar, comprobar que el texto sale bien, y solo entonces guardar.

## Protocolo y créditos

El protocolo se implementó a partir de proyectos de código abierto, sin
inventar paquetes:

- [pypixelcolor](https://github.com/lucagoc/pypixelcolor) (MIT): comandos de
  texto, brillo, encendido, ranuras, info del dispositivo y ACK.
- La fuente de puntos se generó con las funciones de pypixelcolor y
  [GNU Unifont](https://unifont-foundry.com/unifont/) (SIL OFL 1.1), con
  `herramientas/generar_fuente.py`.
- Iconos de [Lucide](https://lucide.dev) (MIT), convertidos a vectores
  Android en `app/src/main/res/drawable/`.
- El marco de imagen/GIF (PNG o GIF entero en ventanas de 12 KB con CRC32)
  también sale de pypixelcolor y está verificado byte a byte contra él.

Las pruebas unitarias comparan los paquetes generados byte a byte contra
vectores producidos ejecutando pypixelcolor en Python:

```bash
./probar.sh
```

Ojo: que las pruebas y la compilación estén en verde **no prueba** que
funcione en el panel real; eso solo se sabe probándolo con el panel delante.

## Pruebas automáticas (GitHub Actions)

En cada push y pull request corren dos workflows:

- **CI** (`.github/workflows/ci.yml`): tests JVM (`./probar.sh`), simulador
  del panel (`auditoria-133/simulador/probar-simulador.sh`, 20 escenarios
  de la máquina de conexión GATT, incluido recuperarse sola de un 133) y
  compilación del APK.
- **Emulador Android** (`.github/workflows/emulador.yml`): instala la app
  en un emulador API 34, la abre, concede los permisos Bluetooth, recorre
  las 4 pestañas con captura por pestaña, toca «Buscar panel», verifica el
  editor GIF + texto y la rejilla de dibujo, y falla si la app se cae. Las capturas
  quedan como artefacto de la corrida.

El emulador y el CI **no prueban el panel real ni el Bluetooth de MIUI**:
no hay panel por radio ni el teléfono de verdad. Solo prueban que el
código compila, el protocolo genera los paquetes correctos, la lógica de
conexión se recupera de los fallos modelados y la interfaz abre sin caerse.

El APK que sube el CI va firmado con una clave efímera generada en la
corrida: **no se puede instalar encima** del APK firmado localmente. El
instalable encima es siempre el firmado en local con `clave-firma.jks`,
que nunca se sube a este repositorio.

## Compilar

Sin Gradle ni dependencias descargadas: solo `javac`, `d8`, `aapt2`,
`zipalign` y `apksigner` del SDK de Android local.

```bash
export ANDROID_HOME=/ruta/al/sdk-de-android
./compilar.sh   # deja build/PanelLED-Carro-1.4.apk
./probar.sh     # tests JVM (descarga JUnit si no está a mano)
```

La clave de firma `clave-firma.jks` se genera en local la primera vez y no
debe subirse a ningún repositorio público.

## Licencia

MIT. Ver `LICENSE`.
