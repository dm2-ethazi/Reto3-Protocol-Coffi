# Cliente JavaFX · Arquitectura y recorrido para la defensa

El cliente del Anuario usa JavaFX 21, vistas FXML y hojas CSS propias. El recorrido del §6.2 empieza en el controlador de una vista, sigue por el servicio HTTP y sus modelos, y termina en la actualización de la interfaz o en un informe JasperReports.

## Mapa del código

El paquete raíz es `com.dm2.anuario.desktop`. El [código Java](../desktop/src/main/java/com/dm2/anuario/desktop) y los [recursos](../desktop/src/main/resources) se empaquetan juntos.

| Paquete o recurso | Responsabilidad y clases |
| --- | --- |
| Raíz | `Launcher` es el punto de entrada del JAR. `App` gestiona el ciclo de vida de JavaFX y el cambio entre portada y shell. |
| `api` · servicio | `ApiClient` usa `HttpClient` para autenticación, personajes, fuentes, consultas y medios. `Json` centraliza la configuración de Jackson. `ApiException` transporta el código, mensaje, estado HTTP e identificador de solicitud. |
| `config` | `AppConfig` conserva la URL de la API, la sesión y las preferencias de idioma, tema, escala y movimiento en `~/.anuario-desktop/config.properties`. |
| `i18n` | `I18n` carga los diccionarios, interpola parámetros y traduce los códigos de error. |
| `model` | `Character`, `CharacterPage` y `House` representan el anuario, su paginación y sus casas. `DocumentoXml` adapta la ficha documental, `ImportReport` representa el informe de importación y `Usuario` la cuenta. |
| `ui` · controladores | `InicioController` controla el acceso. `ShellController` monta el anuario, ficha, editor, capas, ajustes y usuarios con `ViewLoader`. `Route` lleva el destino y, según la pantalla, el slug o el personaje. `CapasController` incorpora `ImportacionView`. |
| `ui` · presentación | `FiltrosDialog` reúne los filtros. `Ui` prepara diálogos y avisos, `Aviso` gestiona estados en la propia vista y `FichaFormat` comparte el formato de los datos. |
| `ui` y `resources/reports` · informes | `InformeDialog` selecciona personajes y coordina la generación. `InformePdf` rellena las plantillas y exporta el PDF. `VistaPreviaInforme` visualiza e imprime el documento paginado. |
| `resources/fxml` y `resources/css` · vistas | FXML define la estructura de las pantallas. CSS define tema, tipografía y foco. |

```mermaid
classDiagram
    Launcher ..> App
    App ..> ViewLoader
    App ..> InicioController
    App ..> ShellController
    ShellController ..|> Navigator
    ShellController --> ViewLoader
    ShellController --> Route
    ViewLoader ..> BaseController : inyecta dependencias
    BaseController --> ApiClient
    BaseController --> I18n
    BaseController --> Navigator
    ApiClient --> AppConfig
    ApiClient ..> CharacterPage
    CharacterPage --> Character
    ApiClient ..> ApiException
    BaseController <|-- AnuarioController
    AnuarioController ..> InformeDialog
    InformeDialog ..> InformePdf
    InformeDialog ..> VistaPreviaInforme
    InformePdf ..> Character
```

## Arranque y navegación

1. `Launcher.main` llama a `App.main`, que inicia JavaFX mediante `launch`. `App.start` lee la configuración, crea `I18n` y `ApiClient`, aplica el tema y carga `inicio.fxml`.
2. `InicioController` valida usuario y contraseña y llama a `ApiClient.login` (`POST /auth/token`). Al recibir la sesión, actualiza la configuración y ejecuta la acción de entrada registrada por `App`. Desde la portada se puede abrir Ajustes.
3. `App` sustituye la raíz de la escena por `shell.fxml` y abre el Anuario. `ShellController` implementa `Navigator`, conserva el historial y entrega el contexto de la ruta a las pantallas que implementan `RoutedScreen`. Por ejemplo, la ficha recibe un slug y el editor puede recibir un personaje existente.
4. Al cerrar sesión, `App` borra las credenciales de sesión de la configuración y vuelve a la portada.

## Trabajo en segundo plano y errores

`Async.run` envuelve la operación bloqueante en un `Task` y lo envía a un pool fijo de cuatro hilos daemon. JavaFX entrega `setOnSucceeded` y `setOnFailed` en el hilo de la interfaz. Por ejemplo, en `InicioController` la red se ejecuta en el pool y los callbacks actualizan la portada o abren el shell.

```java
Async.run(() -> api.login(usuario, password), this::onLoginSuccess, this::onLoginFailure);
```

Para actualizaciones intermedias desde el trabajador, el código usa `Platform.runLater` de forma explícita. En `InformeDialog.run`, un `FutureTask` permite cancelar el trabajo al cerrar el diálogo y encola los cambios de progreso en el hilo de JavaFX.

```java
var task = new FutureTask<T>(() -> job.load(value -> Platform.runLater(() -> bar.setProgress(value))));
```

`ApiClient` convierte las respuestas HTTP de error en `ApiException`. Los fallos de transporte llegan con el código `NETWORK_ERROR`. El controlador recupera el estado de los controles y presenta el fallo con `I18n.error(code)`, que busca `error.<code>`. Por ejemplo, el login muestra el error en la portada, `Ui.error` prepara un diálogo y Capas utiliza avisos dentro de la pantalla. Un `503 BASEX_UNAVAILABLE` puede demostrarse con la evidencia de Capas. [Capturas de Capas](evidencias/desktop/capas/)

## Informes

En el Anuario, `InformeDialog.show` carga el índice de personajes por páginas de 100 y conserva las marcas al buscar por nombre o alias. Los menús permiten marcar por casa o patronus. Desde la ficha se pasa directamente el personaje que ya está cargado.

- **Una persona.** Si se eligió desde el índice, se pide la ficha completa por slug. `informe-personaje.jrxml` incluye el retrato, la identidad y filas de detalle con los campos de la ficha y los datos de procedencia disponibles.
- **Varias personas.** `informe-grupo.jrxml` usa las filas del índice. Incluye miniatura, nombre, casa, rol, especie y patronus. Agrupa por casa, muestra su recuento e incluye un resumen final.
- **Diseño y exportación.** Las plantillas son A4 e incluyen cabecera con fecha, identificación de la selección y pie con paginación. El escudo de `marca-agua.png` aparece como fondo con su alfa al 7 %. Maven compila los `.jrxml` a `.jasper` durante `process-classes`. `InformePdf` carga el compilado y puede compilar el fuente al ejecutar desde el IDE. Al exportar, `JRPdfExporter` activa el etiquetado y escribe el idioma y título del documento. Los JRXML marcan encabezados y pasan la descripción de los retratos mediante sus expresiones de tooltip, que el exportador incorpora como texto alternativo.
- **Vista previa.** `VistaPreviaInforme` renderiza las páginas del `JasperPrint` y permite navegar, ampliar y ajustar al ancho. Guardar PDF o imprimir reutiliza ese mismo `JasperPrint`. Las pruebas con PDFBox comprueban texto y paginación del PDF generado. [Pruebas de informes](../desktop/src/test/java/com/dm2/anuario/desktop/ui/InformePdfTest.java)

```mermaid
sequenceDiagram
    actor Persona
    participant Vista as Anuario o Ficha
    participant Dialogo as InformeDialog
    participant Pool as Async
    participant API as ApiClient
    participant PDF as InformePdf
    participant Previa as VistaPreviaInforme

    Persona->>Vista: Generar informe
    Vista->>Dialogo: show desde Anuario o preview desde Ficha
    opt Desde Anuario
        Dialogo->>Pool: Cargar índice paginado
        Pool->>API: characters por página
        Pool-->>Dialogo: Filas en el hilo de JavaFX
        Persona->>Dialogo: Marcar personajes y abrir vista previa
    end
    Dialogo->>Pool: Preparar informe en segundo plano
    opt Una selección del índice
        Pool->>API: character por slug
    end
    opt Hay referencias de retrato
        Pool->>API: Obtener retratos
    end
    Pool->>PDF: fill con datos y retratos reducidos
    PDF-->>Pool: JasperPrint paginado
    Pool-->>Dialogo: Resultado en el hilo de JavaFX
    Dialogo->>Previa: Mostrar JasperPrint
    opt Guardar PDF
        Persona->>Previa: Elegir archivo
        Previa->>Pool: Exportar y escribir archivo
        Pool->>PDF: export del mismo JasperPrint
    end
```

## Capas y XQuery

`CapasController` ofrece tres pestañas para documentos, consultas e importación. En Documentos, el selector cambia entre `json`, `csv`, `xml`, `binary` y `relational`. La lectura pasa por `GET /sources/{capa}/characters[/{slug}]`. El visor puede indentar JSON y XML para facilitar la lectura, mientras la descarga conserva los bytes de la respuesta.

Al abrir un personaje en XML, `DocumentoXml` alimenta el formulario de nacimiento, muerte, familia, puestos, títulos y reseña. El cliente envía los cambios a `PUT /sources/xml/characters/{slug}` y vuelve a leer el documento guardado. La ficha también permite editar la reseña. Las vistas de JSON, CSV y relacional son de lectura en Capas. El alta y la edición relacional pasan por el Editor. La ficha permite borrar el personaje y consultar el retrato, el vídeo y la ubicación.

La pestaña Consultas envía el identificador del catálogo y sus variables a `POST /sources/xml/query`. BaseX ejecuta la consulta a través de la API.

| Consulta | Operación |
| --- | --- |
| Q1 · casa | Lista los personajes de una casa. Para una casa concreta, se compara el recuento con PostgreSQL. |
| Q2 · texto | Busca coincidencias en el nombre o los alias. |
| Q3 | Cuenta documentos por casa y muestra los recuentos de PostgreSQL para comparar. |
| Q4 · slug, campo y valor | Modifica un campo documental. Si el valor está vacío, pide confirmación antes de retirarlo. |
| Q5 · slug | Valida el documento guardado con el XSD del servidor. |
| Q6 · slug | Pide confirmación, borra el documento de BaseX y comprueba su ausencia. |

La pestaña Importación muestra el listado o el informe de una ejecución identificada por su ID y desglosa los campos conservados por almacén (hoy el recuento de PostgreSQL sale vacío, ver la [aceptación](evidencias/desktop/README.md)). Si la API no publica el listado, se puede consultar el detalle por ID. [Capturas de Capas](evidencias/desktop/capas/)

En la ficha, `MapaEsquematico` dibuja la ubicación a partir de las coordenadas del personaje. El bloque Medios carga el retrato y prepara la reproducción mediante JavaFX Media. Las operaciones de carga y borrado están en Documentos, en la capa binaria.

## Registro del cliente

`RegistroCliente` usa `java.util.logging` para escribir líneas JSON en `~/.anuario-desktop/logs/anuario-desktop.0.log`, con rotación de cinco ficheros de hasta 1 MB. El registro recoge rutas, estados HTTP y tiempos de respuesta. `FiltroSecretos` aplica el filtrado antes de formatear el evento.

## Idiomas, maquetación y accesibilidad

- **Doce idiomas.** Español, inglés, euskera, catalán, gallego, francés, alemán, italiano, portugués, chino, japonés y ruso (`es`, `en`, `eu`, `ca`, `gl`, `fr`, `de`, `it`, `pt`, `zh`, `ja`, `ru`). `ViewLoader` pasa el bundle al `FXMLLoader` y el código usa `I18n.t`. Ajustes aplica el cambio durante la sesión. Un idioma desconocido cae a español y una clave ausente en un idioma admitido se busca en inglés.
- **Tema, fuentes y tamaño.** `Theme` aplica `anuario.css`, agrega `dark.css` en modo oscuro y después añade `a11y.css` y los ajustes de escala. El JAR empaqueta Inter para la interfaz y Open Sans para los informes, con Noto Sans SC para japonés y chino. El mínimo base de la ventana principal es 1024 × 700. `Ui.fitStage` calcula el mínimo efectivo con el contenido maquetado y el marco nativo. La vista previa parte de un mínimo de 650 × 440 y Ajustes desde la portada parte de 700 × 500. Las zonas centrales crecen con el espacio disponible, los formularios se desplazan y los grupos de controles en `FlowPane` pueden cambiar de línea. [Evidencia de maquetación](evidencias/desktop/maquetacion/README.md)
- **Accesibilidad.** `A11y`, `Ui` y los controladores enlazan etiquetas con campos, exponen nombres y ayudas a JavaFX y señalan cambios de estado. Los controles interactivos auditados tienen un objetivo de al menos 32 × 32 px y el foco usa un anillo dorado de 2 px. La casa se escribe y los errores se muestran con icono y texto. Tab recorre los controles y Ctrl+B, Ctrl+N, F5 y Esc actúan según la pantalla. Ajustes guarda la escala de letra (100, 115 o 130 %) y la preferencia de movimiento reducido. La auditoría midió contraste y revisó foco y atributos de accesibilidad. Queda pendiente la pasada manual con lector de pantalla. [Evidencia de accesibilidad](evidencias/desktop-a11y.md)

## Compilar, ejecutar y probar

Con JDK 21 y Maven, desde la raíz del repositorio:

```sh
cd desktop
mvn -B -q package -DskipTests
java -jar target/anuario-desktop.jar
mvn -B verify
```

Maven Shade construye `target/anuario-desktop.jar` con las dependencias, las plantillas compiladas y los componentes JavaFX para Windows y Linux. La portada arranca sin servidor. Para iniciar sesión y recorrer los datos, usa una API activa y configura su URL si corresponde. El valor inicial es `http://localhost:8000/api/v1`.

`verify` ejecuta JUnit y TestFX con Monocle en modo headless. Hay pruebas con servidor HTTP simulado y comprobaciones de PDF con PDFBox. JaCoCo genera `target/site/jacoco/index.html` y exige un 80 % de cobertura de líneas del módulo. En la revisión `2aa7862` pasaron las 56 pruebas con i18n estricta y el umbral de JaCoCo. [Configuración Maven](../desktop/pom.xml)

Para generar muestras con datos ficticios desde `desktop/`:

```sh
java -cp target/anuario-desktop.jar com.dm2.anuario.desktop.ui.InformeDemo
```

La demo genera PDF y una imagen de la primera página para selecciones de 1, 5 y 200 personajes en `target/informes-demo/`.

## Recorrido ante el tribunal

1. Mostrar `Launcher`, `App` y `InicioController`. Entrar y abrir una ficha para seguir cómo `Navigator` entrega su slug.
2. Seguir una petición desde el controlador hasta `ApiClient` y el modelo. Mostrar los callbacks de `Async` y la traducción de un error.
3. En Capas, abrir la ficha XML y ejecutar Q1 o Q3 para comparar los recuentos. Mostrar la edición y la relectura del documento.
4. Generar primero una ficha y luego un listado con varios personajes. Mostrar la paginación en vista previa y guardar el mismo documento como PDF.
5. Cambiar tema, idioma y escala. Recorrer con Tab y mostrar los atajos y el foco a tamaño mínimo.
