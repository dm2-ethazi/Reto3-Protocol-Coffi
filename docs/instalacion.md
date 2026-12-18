# Manual de instalación

Sigue los apartados en orden para montar todo desde cero. Si el servidor ya funciona y solo quieres usar una aplicación, ve
directamente a [escritorio](#4-escritorio), [Android](#5-android) o [juego](#6-juego).

| Qué vas a instalar | Qué necesitas |
|---|---|
| Servidor | Docker con Compose 2.24 o posterior, Git y conexión a Internet para la primera importación |
| Escritorio | Java 21 (Temurin), en Windows o Linux |
| Android | Un móvil con Android 8.0 o posterior |
| Juego | Windows de 64 bits |

## 1. Servidor

### Descargar y configurar

```bash
git clone https://github.com/dm2-ethazi/Reto3-Protocol-Coffi.git
cd Reto3-Protocol-Coffi
cp .env.example .env
```

Abre `.env` y rellena estos valores. Usa claves distintas en cada línea; puedes generarlas con `openssl rand -hex 32`.

| Variable | Qué poner |
|---|---|
| `POSTGRES_PASSWORD` | Clave de la cuenta propietaria de la base |
| `API_DB_PASSWORD` | Clave de la cuenta limitada que usa la API |
| `BASEX_PASSWORD` | Clave de BaseX |
| `API_TOKENS` | Solo el token del juego: `{"unity":"clave-generada"}` |
| `API_SCOPES` | `{"unity":["read"]}` |
| `ADMIN_INICIAL_PASSWORD` | Contraseña de la primera cuenta, `admin`. Mínimo 12 caracteres |
| `ADMIN_PROTEGIDO_PASSWORD` | Opcional. Crea `director`, una cuenta que nadie puede borrar desde las aplicaciones |

Las demás líneas se pueden dejar como están. El fichero `.env` no se sube a Git. Si una contraseña lleva `$`, ponla entre
comillas simples.

### Arrancar y comprobar

```bash
docker compose up -d --build
curl http://127.0.0.1:8000/health
```

Las capas `relational`, `csv`, `xml` y `binary` deben estar en `ok`. La capa `json` aparece como `not_configured` hasta la
primera importación; es normal.

## 2. Primera importación

La base empieza vacía. Los personajes se cargan una vez desde PotterDB con una cuenta de administración.

**PowerShell:**

```powershell
$api = 'http://127.0.0.1:8000/api/v1'
$clave = Read-Host 'Contraseña de admin'
$cuerpo = @{ usuario = 'admin'; password = $clave } | ConvertTo-Json
$sesion = Invoke-RestMethod "$api/auth/token" -Method Post -ContentType 'application/json' -Body $cuerpo
$cabecera = @{ Authorization = "Bearer $($sesion.token)" }
$importacion = Invoke-RestMethod "$api/imports" -Method Post -Headers $cabecera
Invoke-RestMethod "$api/imports/$($importacion.import_id)" -Headers $cabecera
```

**Linux** (necesita `jq`):

```bash
api=http://127.0.0.1:8000/api/v1
read -rsp 'Contraseña de admin: ' clave
token=$(jq -n --arg p "$clave" '{usuario:"admin",password:$p}' |
  curl -s "$api/auth/token" -H 'Content-Type: application/json' -d @- | jq -r .token)
id=$(curl -s -X POST "$api/imports" -H "Authorization: Bearer $token" | jq -r .import_id)
curl -s "$api/imports/$id" -H "Authorization: Bearer $token"
```

Repite la última línea hasta que `estado` sea `ok`. Repetir la importación no duplica nada.

PotterDB no dice quién es alumnado y quién profesorado. Para asignar los roles:

```bash
docker compose exec api python -m app.cli.roles --fuente data/raw/potterdb --aplicar
```

## 3. Acceso desde otros equipos

El servidor solo escucha en su propio equipo. Para llegar desde fuera se usa el relevo de Cloudflare:

1. Instala [Bun](https://bun.sh) y guarda el token de Cloudflare como explica [relay/README.md](../relay/README.md).
2. Publica el relevo con `bash scripts/desplegar-relay.sh`.
3. Pon `API_CONFIAR_RELEVO=true` en `.env`. Así el límite de peticiones se aplica a cada visitante por separado.
4. Arranca todo con `powershell -ExecutionPolicy Bypass -File scripts\arrancar-coffi.ps1`.
5. Abre `/health` en la dirección que ha quedado en `data/relay-public.txt`.

## 4. Escritorio

Descarga `anuario-desktop.jar` de la [última versión](https://github.com/dm2-ethazi/Reto3-Protocol-Coffi/releases/latest) y
ejecútalo:

```bash
java -jar anuario-desktop.jar
```

El mismo fichero sirve en Windows y en Linux. Entra con la cuenta que te hayan dado.

La dirección del servidor va fijada en el programa y no se puede cambiar desde él. Para usar **otro servidor**, compílalo
con su dirección (JDK 21 y Maven):

```bash
cd desktop
mvn -B package -DskipTests -Danuario.api.url=https://tu-servidor/api/v1
```

El resultado queda en `desktop/target/anuario-desktop.jar`.

| Fichero local | Para qué |
|---|---|
| `.anuario-desktop/config.properties` | Idioma, tema y preferencias. No guarda la sesión |
| `.anuario-desktop/logs/` | Registro de la aplicación, sin contraseñas |

Están en tu carpeta personal, tanto en Windows como en Linux.

## 5. Android

1. Descarga el APK de la [última versión](https://github.com/dm2-ethazi/Reto3-Protocol-Coffi/releases/latest) en el móvil.
2. Ábrelo y permite instalar aplicaciones de ese origen cuando lo pida.
3. Entra con tu cuenta. Los permisos de cámara, micrófono y ubicación se piden al usar cada función.

Para usar **otro servidor**, compílalo con JDK 17 o 21 y el SDK 35 de Android:

```bash
cd android
./gradlew :app:assembleDebug -Panuario.api.url=https://tu-servidor/api/v1
```

La versión firmada se explica en [android/README.md](../android/README.md).

## 6. Juego

1. Descarga el ZIP del juego de la [última versión](https://github.com/dm2-ethazi/Reto3-Protocol-Coffi/releases/latest).
2. Descomprímelo **entero** en una carpeta. El programa no funciona si se separa de las demás carpetas.
3. Abre `Anuario.exe`. Si Windows avisa de que no conoce el programa, pulsa «Más información» y «Ejecutar de todas formas».

No hace falta instalar Unity. Para usar **otro servidor** hay que generar el juego de nuevo con la dirección y el token
propios, como indica [unity/README.md](../unity/README.md).

## 7. Copias y recuperación

Una cuenta de administración crea, comprueba y descarga las copias desde **Copias de seguridad** en el escritorio. Cada copia
reúne las tablas, los documentos XML, las fotos y los vídeos. Las cuentas y las sesiones quedan fuera por seguridad.

Para recuperar una copia en un servidor **recién instalado y sin importar nada**, guarda el fichero en `data/anr1/` y ejecuta:

```bash
docker compose run --rm mantenimiento python -m app.cli.cargar_snapshot IDENTIFICADOR            # solo comprueba
docker compose run --rm mantenimiento python -m app.cli.cargar_snapshot IDENTIFICADOR --aplicar  # carga
```

`IDENTIFICADOR` es el nombre del fichero sin `.anr`. Si ya hay datos, la carga se niega y no cambia nada.

## 8. Actualizar el servidor

1. Crea y descarga una copia.
2. Compara tu `.env` con `.env.example` y añade lo que falte. La versión 1.0 necesita `API_DB_PASSWORD`.
3. Descarga los cambios con `git pull` y ejecuta `docker compose up -d --build`.

Los datos se conservan. Los pasos para venir de una versión anterior a las sesiones están en
[backend/README.md](../backend/README.md#acceso-y-actualización-desde-la-migración-015).

## Cuentas

| Tarea | Cómo |
|---|---|
| Crear, desactivar o borrar | Escritorio, en **Usuarios** |
| Cambiar una contraseña sin entrar | `docker compose exec api python -m app.cli.usuarios --cambiar admin` |
| Cambiar la de la cuenta protegida | Edita `ADMIN_PROTEGIDO_PASSWORD` en `.env` y ejecuta `docker compose up -d api` |

## Problemas frecuentes

| Síntoma | Solución |
|---|---|
| Compose avisa de que falta una variable | Rellénala en `.env` y vuelve a ejecutar la orden |
| `password authentication failed` | La base se creó con otra clave. Recupera la anterior. `docker compose down -v` empieza de cero, pero **borra todos los datos** |
| No se puede entrar con `admin` | La cuenta solo se crea si la base no tiene ninguna. Cambia la contraseña con la orden de arriba |
| Las aplicaciones no conectan | Comprueba `/health` en el servidor y después en la dirección pública. Si solo falla la segunda, reinicia el relevo |
| «Demasiadas peticiones» | Espera un minuto. Hay 10 intentos de acceso por minuto |
| El JAR no se abre | Ejecútalo desde una terminal y comprueba que `java -version` indica la 21 |
| Android no deja instalar | Desinstala la versión anterior si tenía otra firma |
| Faltan retratos en el juego | Sin conexión usa los últimos guardados. Reinícialo con el servidor en marcha |
