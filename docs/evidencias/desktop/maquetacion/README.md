# Verificación de maquetación del escritorio

Las capturas de Ajustes se retiraron porque esa pantalla cambió en la versión 1.0. Las actuales, junto a Copias y Usuarios, están en [final](../final).

Se compiló el JAR con Maven y se inició con `java -jar desktop/target/anuario-desktop.jar` usando un perfil aislado sin API. La portada se abrió sin depender del servidor.

Las capturas proceden de escenas JavaFX en Windows, con un perfil temporal y un servidor HTTP local de prueba. El servidor proporcionó cinco personajes, dos cuentas, resultados de consulta, un documento XML y un registro de importación. La selección de informes abrió una vista previa generada por JasperReports a partir de esos personajes.

- A 1024 × 700 se guardaron capturas en español, alemán y japonés, en los temas claro y oscuro.
- A 1920 × 1080 se guardaron capturas de las vistas principales en español, en ambos temas.
- Las ventanas modales se capturaron a su tamaño natural. El tamaño en su nombre de archivo corresponde a la escena principal desde la que se abrieron.
- Se probó también una ventana principal de 1024 × 700 incluyendo el marco de Windows, en alemán y japonés. El área interior en este equipo fue de 1008 × 661.

El recorrido incluyó la portada, Ajustes, Anuario, Filtros, Ficha, Editor, Usuarios, Ayuda, Acerca de, las tres pestañas de Capas, la selección y vista previa del informe y un aviso de texto largo. Se recorrieron los doce idiomas y se comprobó que las ventanas abiertas recibían las siete resoluciones del icono.

## Tipografía del contrato (§7.1)

Se renovaron las 96 capturas de 1024 × 700 en español, alemán y japonés, en los temas claro y oscuro, con el mismo recorrido JavaFX y el servidor local de prueba. Las capturas de 1920 × 1080 documentan la revisión original.

Se ajustó el margen horizontal de la fecha en la tabla para que Inter mostrara la fecha y la hora completas. En el PDF agrupado se ajustaron los anchos de columna para evitar que el texto de un rol invadiera la especie.

Con `InformeDemo --lang=<idioma>` se generaron informes de uno y cinco personajes en `es`, `ru`, `ja` y `zh` bajo `desktop/target/informes-demo/`. PDFBox confirmó Open Sans incrustada en los ocho PDF y Noto Sans SC en los japoneses y chinos. Se revisó el PNG de cada página, incluida la continuación de la reseña larga.

El JAR de distribución pasó de **35 986 343 bytes** en `2a705cb` a **36 491 182 bytes** con las nuevas fuentes (**+504 839 bytes**). Ambas compilaciones usaron JDK 21.

## Texto en japonés y chino

Se repitieron las 32 capturas en japonés y se añadieron 32 en chino simplificado, en escenas de 1024 × 700 y ambos temas. JavaFX confirmó Noto Sans SC Regular para el texto, Noto Sans SC Bold para la marca y los encabezados, y suavizado en escala de grises. El recorrido incluyó la revisión visual de la ficha en los dos idiomas.
