# Anuario de Hogwarts · cliente Android nativo

App Android nativa en **Kotlin + Jetpack Compose** del Anuario Digital de Hogwarts. Es el cliente
móvil del contrato técnico v3.5 (§4.8.2): autorretrato muggle, vídeo mágico de 60 s, GPS de lugar
muggle y consulta táctil del anuario. No guarda copia local del anuario: todo se pide a la API.

| Dato | Valor |
| --- | --- |
| Lenguaje | Kotlin 2.0.21 |
| UI | Jetpack Compose + Material 3 |
| Cámara | CameraX 1.4 (`ImageCapture` y `VideoCapture`/`Recorder`) |
| GPS | `FusedLocationProviderClient` (Play Services Location 21.3) |
| Red | OkHttp 4.12 sobre la API propia `/api/v1` |
| AGP / Gradle | 8.7.3 / 8.9 |
| compileSdk · targetSdk · minSdk | 35 · 35 · 26 |
| Idiomas | Español (por defecto) e inglés |

## 1. Requisitos

- JDK 17 o superior (probado con Temurin 21). Gradle 8.9 no arranca con JDK 25.
- Android SDK con la plataforma 35 y build-tools 35.
- Un dispositivo o emulador con Android 8.0+.

## 2. Compilar y ejecutar

```bash
cd android
# local.properties debe apuntar al SDK (está ignorado por git)
echo "sdk.dir=<ruta-al-Android-Sdk>" > local.properties

./gradlew :app:assembleDebug
./gradlew :app:installDebug        # con un dispositivo/emulador conectado
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`. El proyecto se abre directamente en
Android Studio (Gradle sync normal, sin plugins adicionales).

## 3. Configuración de conexión

La URL y el token se eligen en **Ajustes de conexión** (engranaje de la cabecera). Para el
desarrollo hay además valores por defecto que **no se versionan**: `app/build.gradle.kts` los lee
de `local.properties` (ignorado por git) y los inyecta como `BuildConfig`.

```properties
# android/local.properties  (NO se sube al repositorio)
anuario.apiUrl=https://coffi-relay.coffi-anuario.workers.dev/api/v1
anuario.token=cfat_…
```

- **URL base**: por defecto el despliegue de Cloudflare; se normaliza sola (añade `https://`
  y `/api/v1` si falta).
- **Token**: token Bearer del cliente Android (`Authorization: Bearer …`). Se guarda **cifrado**
  con Android Keystore (AES-256-GCM, clave no exportable) y se envía en todas las peticiones a
  `/api/v1`, incluidos los medios de Coil y `VideoView`.
- **/health**: se consulta en la raíz del backend (fuera de `/api/v1`) y muestra estado, versión
  y el estado de cada capa (`json`, `csv`, `xml`, `binary`, `relational`).
- El tráfico HTTP en claro sigue permitido para la red local (`usesCleartextTraffic`).

Con el backend de `docker compose` en el PC:

```
http://<IP-del-PC>:8000/api/v1                  (móvil en la misma red)
https://coffi-relay.coffi-anuario.workers.dev/api/v1   (despliegue actual)
```

En el emulador, el host es `http://10.0.2.2:8000/api/v1`.

### Sobre «cifrar el token dentro de la app»

El token se guarda cifrado en el dispositivo con una clave AES que vive en el Keystore y no se
puede exportar: una copia de las preferencias no sirve para leerlo. Aun así **no existe un token
100 % seguro dentro de un APK**: la app necesita el secreto para enviarlo, así que quien controle
el dispositivo (root, instrumentación, depuración) puede recuperarlo. La forma correcta de
acotar el riesgo es emitir tokens por usuario, caducarlos y revocarlos; si un token se ha
compartido por un canal inseguro, hay que revocarlo y emitir otro.

## 4. Pantallas y funcionalidad

### Anuario (consulta táctil)

- Búsqueda por nombre o alias contra `GET /characters?q=`.
- Filtro por casa con etiqueta de color **y** nombre (`Gryffindor`, `Slytherin`, `Ravenclaw`,
  `Hufflepuff`, `Sin casa`); el filtro de casa excluye a los personajes sin casa, y `Sin casa` los
  muestra.
- Contador `N de M personajes · Página 1 (size 25)` con la paginación real que devuelve la API;
  el pie **Cargar más** pide la página siguiente y añade las tarjetas sin perder las anteriores.
- Fichas con retrato, insignia de casa, rol y disponibilidad de retrato, vídeo y GPS.
- Estados de carga, vacío y error: el error muestra `code` y `request_id` y ofrece reintentar o
  abrir Ajustes si es `UNAUTHORIZED`.

### Ficha del personaje

- Retrato, nombre y nombre original, casa, estado (vivo/fallecido), rol y descripción.
- Acciones rápidas: autorretrato, vídeo y GPS del personaje elegido.
- Alias, varita (`TIPO_VARITA`) y lugar muggle (`TIPO_UBICACION`).
- Reproductor del vídeo servido por la API (`GET /characters/{slug}/media/video`) con cabecera
  Bearer; el servidor responde con `Range`/`ETag`.
- Trazabilidad del retrato (`retrato_ref`, origen y `sha256`).

### Autorretrato muggle

- Personaje destino seleccionable.
- **Cámara (CameraX)**: vista previa con guía de recorte 1:1, cámara frontal por defecto.
- **Galería del sistema**: selector de fotos (`PickVisualMedia`), sin permisos de almacenamiento.
- Recorte **1:1** con control de zoom, reescalado a 1024 px y compresión JPEG/PNG.
- Validación en cliente antes de enviar: MIME real por cabecera (JPEG/PNG/WebP), lado ≥ 512 px y
  máximo 8 MB. La imagen pequeña, pesada o con MIME falso no se envía y se explica el motivo.
  Un WebP se transcodifica a JPEG antes del `PUT` porque el contrato solo acepta JPEG/PNG.
- `PUT /characters/{slug}/portrait` con el binario; se muestran `sha256`, ancho y alto devueltos y
  se refresca la ficha.
- Permisos: se piden **en contexto**; si se deniegan, la app sigue operativa y ofrece la galería.

### Vídeo mágico

- Grabación con CameraX `Recorder` (H.264, calidad SD) y micrófono si hay permiso.
- Temporizador visible `mm:ss / 01:00`: la grabación **se detiene sola a los 60 s**
  (`maxDuration(60_000)`).
- Al terminar se lee la duración real con `MediaMetadataRetriever`, se valida (≤ 60 s, ≤ 64 MB) y
  el clip se renombra a `video_magico_<segundos>s.mp4`.
- Reproducción del clip local antes de enviarlo.
- Subida **reanudable** del contrato (§4.7): `POST /uploads` abre la sesión, cada
  `PUT /uploads/{id}?offset=` envía un trozo de 5 MB y `PUT /characters/{slug}/video`
  publica la sesión completa. El progreso se muestra en porcentaje.
- El servidor valida con `ffprobe` y responde `duracion_s` + `sha256`; si algo falla, la
  sesión se descarta con `DELETE /uploads/{id}`.

### Lugar muggle (GPS)

- `FusedLocationProviderClient` en tiempo real (actualizaciones cada 2 s, alta precisión).
- Panel de mapa con la rejilla, fuente (`FusedLocationProviderClient`), datum (`WGS84`), chincheta
  con el nombre del lugar y coordenadas.
- Botón GPS para seguir la posición real; escribir coordenadas o elegir un preset desactiva el
  seguimiento.
- Cuatro lugares de ejemplo: Vitoria-Gasteiz, Bilbao · Centro, Puente de Bizkaia y
  King's Cross · London.
- **Sugerir con Geocoder** obtiene el nombre del lugar desde las coordenadas.
- Validación local: latitud `[-90, 90]`, longitud `[-180, 180]` y nombre de 3 a 100 caracteres.
- `PUT /characters/{slug}/location` con `{latitud, longitud, nombre_lugar}` (tipo compuesto
  `TIPO_UBICACION`).

### Ajustes de conexión

- URL base y token (con mostrar/ocultar) y botón explícito **Guardar y conectar**: valida la URL,
  la normaliza, guarda la sesión y vuelve a consultar el anuario con la nueva conexión.
- Idioma de interfaz ES/EN con `AppCompatDelegate` (locales por app, sin reiniciar a mano).
- Botón **Comprobar /health (5 capas)**: muestra estado y capas, o el error con su código.
- Pie con la ficha técnica y el recordatorio de que no hay copia local del anuario.

## 5. API utilizada

| Método y ruta | Uso en la app |
| --- | --- |
| `GET /health` | Comprobación de capas en Ajustes |
| `GET /characters?q&house&page&size` | Listado y filtros del anuario |
| `GET /characters/{slug}` | Ficha completa |
| `PUT /characters/{slug}/portrait?origen=camara\|galeria` | Autorretrato (binario `image/jpeg` o `image/png`) |
| `POST /uploads` · `PUT /uploads/{id}?offset=` · `PUT /characters/{slug}/video` | Vídeo en trozos de 5 MB y publicación de la sesión |
| `PUT /characters/{slug}/location` | Ubicación muggle (JSON `{latitud, longitud, nombre_lugar}`) |
| `GET /characters/{slug}/media/retrato` | Miniatura de la lista y retrato de la ficha |
| `GET /characters/{slug}/media/video` | Reproducción con `Range`/`ETag` |

Los errores se leen siempre como `{code, message, request_id}` y la app muestra el `code` y el
`request_id`; `message` se presenta tal cual llega del backend.

## 6. Accesibilidad y TalkBack

- Todos los controles tienen etiqueta: búsqueda, borrar, filtros por casa, abrir ficha, ajustes,
  idioma, mostrar/ocultar token, cámara, galería y GPS.
- La barra inferior usa `selectable` + `Role.Tab` (anuncia «seleccionada») y los filtros de casa y
  el idioma se exponen como `Role.RadioButton` con su estado de selección.
- El contador de resultados y los avisos de subida son **regiones vivas**: TalkBack los lee al
  cambiar sin que el usuario tenga que recorrer la pantalla.
- «Atrás» del sistema y de la cabecera comparten la misma lógica: primero cierra ficha o ajustes
  y solo después sale de la app.
- La insignia de casa nunca se apoya solo en el color: siempre lleva el nombre en texto (AA).
- Objetivos táctiles de 48 dp como mínimo (incluido el selector ES/EN); texto escalable (sp) y
  acciones rápidas en tarjetas de icono + etiqueta para resistir fuentes grandes.
- La app no usa `contentDescription` redundantes en elementos decorativos (iconos de las tarjetas).
- Contraste: pergamino `#F5EFE1` sobre tinta `#1B1B1B` (14,8:1) y verde `#1E3B2F` con pergamino
  (11,2:1); el dorado `#B08D57` se usa solo como detalle, icono o foco.

## 7. Estructura del código

```
app/src/main/java/com/protocolcoffi/anuario/
├── AnuarioApplication.kt     sesión de API y cargador de imágenes con Authorization
├── MainActivity.kt           idioma por app + Compose
├── data/
│   ├── AnuarioApi.kt         cliente OkHttp de /api/v1 (subidas en streaming)
│   ├── Models.kt             modelos del contrato y parseo tolerante
│   ├── MediaUrls.kt          URL única de retratos y vídeos (tipo `retrato`/`video`)
│   ├── TokenVault.kt         cifrado AES-GCM del token con Android Keystore
│   └── SettingsStore.kt      URL, token cifrado e idioma persistidos
├── media/
│   └── PortraitProcessor.kt  recorte 1:1, EXIF, reescalado y validación
├── ui/
│   ├── AppRoot.kt            solo composición: cabecera + contenido + barra inferior
│   ├── AppViewModel.kt       estado, paginación, cancelación y operaciones
│   ├── HouseFilter.kt        opciones del filtro de casa
│   ├── navigation/           destino sellado + AppNavigator con estado guardable
│   ├── state/                AppState, AppError y OpOutcome
│   ├── components/           AppBar, BottomNav, Buttons, Fields, Cards, Feedback,
│   │                         MediaImage y DashedBorder (un archivo por responsabilidad)
│   ├── screens/              anuario, ficha, autorretrato, vídeo, GPS y ajustes
│   └── theme/                paleta y tema Material 3 del contrato
└── res/values, values-en     textos ES/EN
```

Reglas de la estructura:

- `screens` solo pinta y delega: no crea clientes HTTP ni guarda preferencias.
- La navegación es un `sealed interface` + `AppNavigator`; añadir una pantalla no obliga a tocar
  las demás ni a repetir booleanos en la raíz.
- Los componentes compartidos (botones, campos, tarjetas, avisos) viven en `components` y no
  conocen ninguna pantalla concreta.
- `data` no importa nada de `ui`; `ui` nunca habla directamente de PostgreSQL ni de BaseX.
- Los medios se cachean con clave versionada por `sha256`/`retrato_ref`, así una subida nueva
  se ve al volver a la ficha sin reiniciar la app.

## 8. Límites conocidos

- La app no implementa el CRUD de escritorio ni las capas JSON/CSV/XML: solo consume la API.
- El retrato se envía en una sola petición (`PUT` binario ≤ 8 MB); solo el vídeo usa la subida
  reanudable. No hay reanudación entre arranques de la app: el estado de la sesión no se persiste.
- La reproducción de vídeo usa `VideoView` del sistema; no hay caché offline de medios.
- El APK de release se firma fuera del repositorio (el `.gitignore` excluye `*.jks` y `*.apk`).
