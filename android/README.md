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

La URL y el token **no se compilan**: se escriben en la app, en **Ajustes de conexión** (engranaje
de la cabecera).

- **URL base**: por defecto `http://192.168.1.42:8000/api/v1`; se normaliza sola (añade `http://`
  y `/api/v1` si falta).
- **Token**: token Bearer propio del cliente Android. Se guarda en `SharedPreferences` y se envía
  en todas las peticiones a `/api/v1`.
- **/health**: se consulta en la raíz del backend (fuera de `/api/v1`) y muestra estado y capas.
- El tráfico HTTP en claro está permitido para la red local y el túnel (`usesCleartextTraffic`).

Con el backend de `docker compose` en el PC:

```
http://<IP-del-PC>:8000/api/v1     (móvil en la misma red)
https://<aleatoria>.trycloudflare.com/api/v1   (túnel)
```

En el emulador, el host es `http://10.0.2.2:8000/api/v1`.

## 4. Pantallas y funcionalidad

### Anuario (consulta táctil)

- Búsqueda por nombre o alias contra `GET /characters?q=`.
- Filtro por casa con etiqueta de color **y** nombre (`Gryffindor`, `Slytherin`, `Ravenclaw`,
  `Hufflepuff`, `Sin casa`); el filtro de casa excluye a los personajes sin casa, y `Sin casa` los
  muestra.
- Contador `N de M personajes · Página 1 (size 25)` con la paginación real que devuelve la API.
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
- `PUT /characters/{slug}/video` con el MP4; el servidor valida con `ffprobe` y responde
  `duracion_s` + `sha256`.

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

- URL base y token (con mostrar/ocultar), guardados al dejar de escribir.
- Idioma de interfaz ES/EN con `AppCompatDelegate` (locales por app, sin reiniciar a mano).
- Botón **Comprobar /health (5 capas)**: muestra estado y capas, o el error con su código.
- Pie con la ficha técnica y el recordatorio de que no hay copia local del anuario.

## 5. API utilizada

| Método y ruta | Uso en la app |
| --- | --- |
| `GET /health` | Comprobación de capas en Ajustes |
| `GET /characters?q&house&page&size` | Listado y filtros del anuario |
| `GET /characters/{slug}` | Ficha completa |
| `PUT /characters/{slug}/portrait` | Autorretrato (binario `image/jpeg` o `image/png`) |
| `PUT /characters/{slug}/video` | Vídeo (binario `video/mp4`) |
| `PUT /characters/{slug}/location` | Ubicación muggle (JSON) |
| `GET /characters/{slug}/media/portrait` | Miniatura de la lista y retrato de la ficha |
| `GET /characters/{slug}/media/video` | Reproducción con `Range`/`ETag` |

Los errores se leen siempre como `{code, message, request_id}` y la app muestra el `code` y el
`request_id`; `message` se presenta tal cual llega del backend.

## 6. Accesibilidad y TalkBack

- Todos los controles tienen etiqueta: búsqueda, borrar, filtros por casa, abrir ficha, ajustes,
  idioma, mostrar/ocultar token, cámara, galería y GPS.
- La insignia de casa nunca se apoya solo en el color: siempre lleva el nombre en texto (AA).
- Objetivos táctiles de 44–48 dp como mínimo; texto escalable (sp) y sin tamaños fijos en píxeles.
- La app no usa `contentDescription` redundantes en elementos decorativos (iconos de las tarjetas).
- Contraste: pergamino `#F5EFE1` sobre tinta `#1B1B1B` (14,8:1) y verde `#1E3B2F` con pergamino
  (11,2:1); el dorado `#B08D57` se usa solo como detalle, icono o foco.

## 7. Estructura del código

```
app/src/main/java/com/protocolcoffi/anuario/
├── AnuarioApplication.kt     sesión de API y cargador de imágenes con Authorization
├── MainActivity.kt           idioma por app + Compose
├── data/                     modelos, ajustes, cliente OkHttp de /api/v1
├── media/                    recorte 1:1, reescalado y validación del retrato
├── ui/
│   ├── AppRoot.kt            navegación (pestañas, ficha, ajustes)
│   ├── AppViewModel.kt       estado y operaciones contra la API
│   ├── components/           cabecera, navegación inferior, campos, tarjetas y avisos
│   ├── screens/              anuario, ficha, autorretrato, vídeo, GPS y ajustes
│   └── theme/                paleta y tema Material 3 del contrato
└── res/values, values-en     textos ES/EN
```

## 8. Límites conocidos

- La app no implementa el CRUD de escritorio ni las capas JSON/CSV/XML: solo consume la API.
- La subida de vídeo se hace en una sola petición (`PUT` binario); el troceado de 5 MB del contrato
  es una capacidad del backend (`POST /uploads`) que este cliente aún no usa.
- La reproducción de vídeo usa `VideoView` del sistema; no hay caché offline de medios.
- El APK de release se firma fuera del repositorio (el `.gitignore` excluye `*.jks` y `*.apk`).
