# Anuario de Hogwarts · cliente Android nativo

App Android nativa en **Kotlin + Jetpack Compose** del Anuario Digital de Hogwarts. Permite
consultar el directorio táctil, subir autorretratos 1:1, grabar o elegir vídeos mágicos de hasta
60 s con subida reanudable y guardar el lugar muggle (GPS). No guarda copia local del anuario:
todo pasa por la API `/api/v1`.

| Dato | Valor |
| --- | --- |
| Lenguaje | Kotlin 2.0.21 |
| UI | Jetpack Compose + Material 3 |
| Cámara | CameraX 1.4 (`ImageCapture` y `VideoCapture`/`Recorder`) |
| Reproductor | Media3 ExoPlayer 1.5 sobre `OkHttpDataSource` autenticado |
| GPS | `FusedLocationProviderClient` (Play Services Location 21.3) |
| Red | OkHttp 4.12 sobre `/api/v1` (HTTPS obligatorio en release) |
| AGP / Gradle | 8.7.3 / 8.9 |
| compileSdk · targetSdk · minSdk | 35 · 35 · 26 |
| Idiomas | 12 idiomas (`es`, `en`, `eu`, `ca`, `gl`, `fr`, `de`, `it`, `pt`, `ja`, `ru`, `zh`) |

## 1. Requisitos

- JDK 17 o 21 (probado con Temurin 21; Gradle 8.9 no arranca con JDK 25).
- Android SDK con la plataforma 35 y build-tools 35.
- Un dispositivo o emulador con Android 8.0+ (API 26+).

## 2. Compilar y firmar

```bash
cd android
# local.properties apunta al SDK y nunca se versiona
echo "sdk.dir=<ruta-al-Android-Sdk>" > local.properties

./gradlew lint testDebugUnitTest assembleDebug assembleRelease
./gradlew :app:installDebug        # con dispositivo o emulador conectado
```

### Dirección compilada (`anuario.api.url`)

La app no contiene ningún token ni permite introducir direcciones o claves en pantalla. La dirección
de la API se fija al compilar mediante la propiedad de Gradle `anuario.api.url` (por defecto el
relevo `https://coffi-relay.coffi-anuario.workers.dev/api/v1`) y no se muestra en pantallas,
mensajes de error ni logs:

```bash
# Ejemplo contra un backend local en el emulador (solo debug permite HTTP en localhost/10.0.2.2)
./gradlew :app:assembleDebug -Panuario.api.url=http://10.0.2.2:8000/api/v1
```

También puede indicarse en `android/local.properties` (no versionado). En `release` se bloquea todo
tráfico HTTP sin cifrar mediante `network_security_config.xml` y la validación del cliente.

### Compilación `release` con R8 y firma opcional

La variante `release` compila con R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) y sin
depuración (`isDebuggable = false`). Para firmarla sin versionar secretos, añade en
`android/local.properties`:

```properties
anuario.signing.storeFile=/ruta/a/mi-almacen.jks
anuario.signing.storePassword=...
anuario.signing.keyAlias=...
anuario.signing.keyPassword=...
```

Si esas propiedades no están definidas, `assembleRelease` genera igualmente el APK sin firmar en
`app/build/outputs/apk/release/`.

## 3. Sesión y seguridad

- **Inicio de sesión obligatorio**: antes de entrar se solicitan usuario y contraseña contra
  `POST /api/v1/auth/token` con `recordar: true`. La contraseña nunca se guarda en disco ni en
  estado persistido.
- **Almacenamiento cifrado (`TokenVault`)**: el token de sesión y los metadatos de cuenta se cifran
  con una clave AES-256-GCM no exportable en **Android Keystore** (StrongBox cuando está disponible)
  vinculada al origen compilado mediante AAD. Si el Keystore falla, la sesión queda únicamente en
  memoria y nunca se escribe en claro.
- **Exclusión de copias**: `android:allowBackup="false"`, `backup_rules.xml` y
  `data_extraction_rules.xml` excluyen preferencias, ficheros y bases de datos de las copias en la
  nube y transferencias de dispositivo.
- **Limpieza heredada**: al arrancar se borran automáticamente las claves antiguas de credenciales
  o URLs guardadas por versiones anteriores y el alias heredado del Keystore.
- **Caducidad o revocación (HTTP 401)**: cualquier 401 en la API o al reproducir medios borra la
  sesión y devuelve a la pantalla de inicio con un aviso claro, conservando la foto, el vídeo,
  la subida pendiente o el texto de ubicación para continuar al volver a entrar.
- **Cierre de sesión**: en **Ajustes** se muestra la cuenta activa y el botón **Cerrar sesión**,
  que revoca la credencial mediante `POST /api/v1/auth/logout` y limpia los datos locales.

## 4. Pantallas y funcionalidad

### Inicio de sesión

- Formulario accesible de usuario y contraseña con selector de los 12 idiomas en la cabecera.
- Aviso diferenciado si la sesión caducó con 401 (indicando si se conservan capturas pendientes).
- Protección `FLAG_SECURE` en compilaciones `release`.

### Anuario (consulta táctil)

- Búsqueda por nombre o alias con retardo de 300 ms (`GET /characters?q=`).
- Filtro por casa con escudo heráldico, color y nombre (`Gryffindor`, `Slytherin`, `Ravenclaw`,
  `Hufflepuff`, `Sin casa`).
- Paginación incremental («Cargar más») y refresco deslizando hacia abajo.
- Aviso superior con botón **Continuar subida** si quedó una subida de vídeo pendiente al cerrar la app.

### Ficha del personaje

- Retrato ampliable en visor a pantalla completa, casa, rol, estado, descripción, alias, varita y
  ubicación muggle.
- Reproductor integrado con **Media3 ExoPlayer** sobre el cliente `OkHttpClient` autenticado
  (`Range`/`ETag`), con barra de progreso, pausa automática al desplazarse y pantalla completa.

### Autorretrato muggle

- Cámara en directo (CameraX) con guías 1:1 y cambio de lente, o galería (`PickVisualMedia`).
- Recorte interactivo 1:1 (gestos y botones accesibles), reescalado a 1024 px y validación local
  (JPEG/PNG, ≥ 512 px, ≤ 8 MB) antes de enviar `PUT /characters/{slug}/portrait`.

### Vídeo mágico y reanudación persistente

- Grabación con CameraX `Recorder` (límite automático de 60 s) o selección desde galería, con
  validación local (`VideoValidator`, ≤ 60 s y ≤ 200 MB).
- Subida reanudable por trozos de 5 MB (`POST /uploads`, `GET /uploads/{id}`,
  `PUT /uploads/{id}?offset=` y `PUT /characters/{slug}/video`).
- **Persistencia ante cortes y cierres**: al iniciar la subida se copia el clip a
  `filesDir/pending_uploads` y se guarda `slug`, fichero, `subida_id` y progreso en
  `PendingUploadStore`. Ante cortes de red se aplican reintentos con espera creciente (1 s, 2 s,
  4 s) sin descartar la sesión; si la red sigue caída aparece el botón **Continuar subida** (también
  tras cerrar y abrir la app), que consulta `GET /uploads/{id}` y sigue desde `recibido`.
- Solo se envía `DELETE /uploads/{id}` si la persona pulsa **Cancelar subida**. Si el servidor ya no
  conoce la sesión (404), se abre una nueva automáticamente y empieza desde el principio.

### Lugar muggle (GPS)

- Lectura en directo con `FusedLocationProviderClient`, presets de prueba, geocodificación inversa
  y validación local (`[-90, 90]`, `[-180, 180]`, nombre de 3 a 100 caracteres) antes de
  `PUT /characters/{slug}/location`.

### Ajustes

- Cuenta activa, estado de cifrado de sesión y botón **Cerrar sesión** (`/auth/logout`).
- Selector desplegable de los 12 idiomas en caliente (`AppCompatDelegate` per-app locales).
- Comprobación de salud del servicio (`GET /health`) con panel de capas.

## 5. API utilizada

| Método y ruta | Uso en la app |
| --- | --- |
| `POST /api/v1/auth/token` | Inicio de sesión (`{usuario, password, recordar: true}`) |
| `POST /api/v1/auth/logout` | Cierre y revocación de la sesión activa |
| `GET /health` | Comprobación de estado y capas en Ajustes |
| `GET /api/v1/characters?q&house&page&size` | Listado, búsqueda y paginación del anuario |
| `GET /api/v1/characters/{slug}` | Ficha completa del personaje |
| `PUT /api/v1/characters/{slug}/portrait?origen=camara\|galeria` | Subida de autorretrato |
| `POST /api/v1/uploads` · `GET /api/v1/uploads/{id}` · `PUT /api/v1/uploads/{id}?offset=` · `DELETE /api/v1/uploads/{id}` · `PUT /api/v1/characters/{slug}/video` | Subida reanudable de vídeo y descarte explícito |
| `PUT /api/v1/characters/{slug}/location` | Ubicación muggle (`{latitud, longitud, nombre_lugar}`) |
| `GET /api/v1/characters/{slug}/media/retrato` | Retratos cacheados con Coil |
| `GET /api/v1/characters/{slug}/media/video` | Reproducción progresiva en ExoPlayer (`Range`/`ETag`) |

## 6. Accesibilidad

- Compatibilidad con TalkBack: encabezados (`heading`), roles (`Tab`, `RadioButton`, `Button`,
  `DropdownList`), regiones vivas (`LiveRegionMode.Polite`) en errores y estados, descripciones de
  estado y acciones personalizadas en el recortador de retratos.
- Objetivos táctiles ≥ 48 dp en toda la interfaz, foco visible con borde dorado y respeto a la
  preferencia de animaciones reducidas del sistema.
- Contraste WCAG 2.1 AA verificado con pruebas unitarias (`AccessibilityContrastTest`).
- Adaptación a letra al 200 % y pantallas pequeñas: filas de botones que se apilan, barra superior
  y controles compactos y desplazamiento vertical en pantallas de formulario.

## 7. Estructura del código

```text
app/src/main/java/com/protocolcoffi/anuario/
├── AnuarioApplication.kt     purga heredada, carga de sesión cifrada, Coil y limpieza
├── MainActivity.kt           idioma por app (12 idiomas) + Compose edge-to-edge
├── data/
│   ├── AnuarioApi.kt         cliente OkHttp de /api/v1 (sesiones y subida reanudable)
│   ├── Models.kt             modelos del contrato y parseo tolerante
│   ├── MediaUrls.kt          URL única de retratos y vídeos
│   ├── PendingUploadStore.kt persistencia en disco de subidas pendientes
│   ├── TokenVault.kt         cifrado AES-256-GCM en Android Keystore
│   └── SettingsStore.kt      sesión cifrada, URL compilada e idioma
├── media/
│   ├── LocationHelper.kt     validación WGS84 y geocodificación inversa
│   ├── PortraitProcessor.kt  recorte 1:1, EXIF, reescalado y validación
│   └── VideoValidator.kt     validación de duración y tamaño de clips MP4
└── ui/
    ├── AppRoot.kt            puerta de sesión, cabecera, navegación y barra inferior
    ├── AppViewModel.kt       estado, sesión, 401 con borradores y reanudación
    ├── HouseFilter.kt        filtros de casa
    ├── a11y/                 foco, movimiento reducido y cálculo de contraste
    ├── i18n/                 catálogo de 12 idiomas y traducción de campos dinámicos
    ├── navigation/           destinos sellados y AppNavigator guardable
    ├── state/                AppState, AppError, OpOutcome y borradores
    ├── components/           AppBar, BottomNav, Buttons, Fields, Cards, DetailVideo,
    │                         PendingUploadBanner, Feedback, HealthDashboard, etc.
    ├── screens/              Login, Anuario, Detail, Portrait, Video, Gps y Settings
    └── theme/                paleta WCAG AA, tipografía Inter/Open Sans y tema Material 3
```
