# Anuario Digital · Cliente de escritorio

Cliente JavaFX 21 para consultar y editar el anuario, explorar las capas de datos y ejecutar las consultas Q1–Q6. Desde el anuario o una ficha se pueden previsualizar, guardar e imprimir informes JasperReports. En Ajustes se eligen la API, el idioma, el tema y las preferencias de accesibilidad.

Con JDK 21 y Maven, desde este directorio:

```sh
mvn -B -q package -DskipTests
java -jar target/anuario-desktop.jar
mvn -B verify
```

El mismo JAR incluye JavaFX para Windows y Linux. Para iniciar sesión hace falta una API activa. La URL inicial es `http://localhost:8000/api/v1` y puede cambiarse en Ajustes.

La guía de defensa explica el MVC, el arranque, las llamadas asíncronas, los informes y la cobertura JaCoCo. También enlaza las evidencias de accesibilidad y maquetación y describe el estado de la comprobación de traducciones. [Arquitectura y recorrido del cliente JavaFX](../docs/javafx-codigo.md)
