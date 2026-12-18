# Anuario Digital · Cliente de escritorio

Cliente JavaFX 21 para consultar y editar el anuario, explorar las capas de datos y ejecutar las consultas Q1–Q6. Desde el anuario o una ficha se pueden previsualizar, guardar e imprimir informes JasperReports. En Ajustes se eligen el idioma, el tema y el movimiento reducido.

Con JDK 21 y Maven, desde este directorio:

```sh
mvn -B -q package -DskipTests
java -jar target/anuario-desktop.jar
mvn -B verify
```

El mismo JAR incluye JavaFX para Windows y Linux. Para iniciar sesión hace falta una API activa. Su dirección se fija al compilar y no se puede cambiar desde el programa: `mvn -B package -Danuario.api.url=http://localhost:8000/api/v1`.

La guía de defensa explica el MVC, el arranque, las llamadas asíncronas, los informes y la cobertura JaCoCo. También enlaza las evidencias de accesibilidad y maquetación y describe el estado de la comprobación de traducciones. [Arquitectura y recorrido del cliente JavaFX](../docs/javafx-codigo.md)

## Registro de errores (logs)

El cliente escribe sus eventos en formato JSON por línea en `~/.anuario-desktop/logs/anuario-desktop.%g.log` (junto a `config.properties`), con rotación automática de **1 MB × 5 ficheros** (`anuario-desktop.0.log` a `anuario-desktop.4.log`). Registra el arranque (`INFO`), los errores HTTP y fallos de red (`WARNING`/`SEVERE`, con `request_id`, `code`, `method`, `path`, `status` y `duration_ms`) y las excepciones no capturadas o de `Async` (traza recortada a 10 líneas). El formateador filtra de forma automática tokens, contraseñas y cabeceras `Authorization` (`Bearer`) para que no aparezcan en disco.
