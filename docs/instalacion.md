# Manual de instalación

## Cliente de escritorio

### Requisitos y descarga

Instala **Eclipse Temurin JDK 21** para Windows o Linux y comprueba con `java -version` que la terminal usa Java 21. Para iniciar sesión, necesitas una cuenta y acceso al servidor del Anuario.

Descarga el artefacto `anuario-desktop-jar-windows-latest` o `anuario-desktop-jar-ubuntu-latest` del job **Desktop CI** correspondiente a la revisión que quieras instalar. Extrae `anuario-desktop.jar` del ZIP. El JAR incluye las dependencias de escritorio. [Desktop CI](https://github.com/dm2-ethazi/Reto3-Protocol-Coffi/actions/workflows/desktop.yml)

Si tienes el código fuente y Maven, puedes obtener el JAR desde la raíz del proyecto:

```sh
cd desktop
mvn -B -q package -DskipTests
```

El resultado queda en `desktop/target/anuario-desktop.jar`. Abre PowerShell en Windows o una terminal gráfica en Linux, sitúate en la carpeta que contiene el JAR y ejecuta:

```sh
java -jar anuario-desktop.jar
```

### Conexión y archivos locales

Abre **Ajustes** desde la portada. En la dirección de la API escribe la URL que te haya dado el administrador. El valor inicial es `http://localhost:8000/api/v1`. Si escribes únicamente el esquema y el servidor, el cliente añade `/api/v1`. Inicia sesión con tu cuenta. Si tu instalación te ha dado un token de API para el cliente, introdúcelo en el campo **Token** de Ajustes y sal del campo para guardar el cambio. Trátalo como una contraseña.

| Archivo | Windows | Linux |
| --- | --- | --- |
| Configuración local | `%USERPROFILE%\.anuario-desktop\config.properties` | `~/.anuario-desktop/config.properties` |
| Registro local | `%USERPROFILE%\.anuario-desktop\logs\anuario-desktop.0.log` | `~/.anuario-desktop/logs/anuario-desktop.0.log` |

La configuración incluye el token de sesión, por lo que debes mantenerla en tu perfil. El registro usa archivos numerados con rotación.

### Administrador protegido del servidor

Quien instala el servidor puede crear una cuenta de administrador que ni la aplicación ni la API pueden editar, desactivar ni borrar, para no perder nunca el acceso. En el `.env` del servidor (junto a `compose.yaml`) define:

```
ADMIN_PROTEGIDO_USUARIO=director
ADMIN_PROTEGIDO_PASSWORD=una-contraseña-larga-y-propia
```

La contraseña debe tener al menos 12 caracteres; no uses `admin` ni la clave inicial, que es pública. Con Compose, si la contraseña lleva `$`, ponla entre comillas simples. Reinicia la API (`docker compose up -d api`): en cada arranque crea la cuenta o la repara, y en **Usuarios** aparece con un candado y el texto «Protegido». Si la contraseña está vacía no se crea y la API arranca igual, avisando en su registro.

Para cambiar su contraseña, edita `ADMIN_PROTEGIDO_PASSWORD` en el `.env` y reinicia la API; desde la aplicación no se puede. Si cambias el nombre, la cuenta anterior deja de estar protegida y queda desactivada.

### Problemas frecuentes

| Síntoma | Qué revisar |
| --- | --- |
| La aplicación dice que no puede conectarse | Comprueba la dirección en Ajustes y que el servidor esté en marcha. Para una instalación local, abre `http://127.0.0.1:8000/health`. |
| El servidor rechaza la sesión | Comprueba que la URL corresponde a tu servidor. Vuelve a iniciar sesión con tu cuenta o sustituye el token si el administrador te ha dado uno nuevo. |
| Los textos son demasiado pequeños o algún control queda fuera de vista | Maximiza la ventana y ajusta el tamaño de letra en **Ajustes**. En una pantalla HiDPI, revisa también la escala de pantalla del sistema. Inter y Open Sans vienen en el JAR. |
| El JAR se cierra al abrirlo | Ejecútalo desde una terminal y comprueba la salida de `java -version`. En Linux, ejecútalo desde una sesión de escritorio. |
