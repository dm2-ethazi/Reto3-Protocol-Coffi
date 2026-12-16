# Verificación de maquetación del escritorio

Se compiló el JAR con Maven y se inició con `java -jar desktop/target/anuario-desktop.jar` usando un perfil aislado sin API. La portada se abrió sin depender del servidor.

Las capturas proceden de escenas JavaFX en Windows, con un perfil temporal y un servidor HTTP local de prueba. El servidor proporcionó cinco personajes, dos cuentas, resultados de consulta, un documento XML y un registro de importación. La selección de informes abrió una vista previa generada por JasperReports a partir de esos personajes.

- A 1024 × 700 se guardaron capturas en español, alemán y japonés, en los temas claro y oscuro.
- A 1920 × 1080 se guardaron capturas de las vistas principales en español, en ambos temas.
- Las ventanas modales se capturaron a su tamaño natural. El tamaño en su nombre de archivo corresponde a la escena principal desde la que se abrieron.
- Se probó también una ventana principal de 1024 × 700 incluyendo el marco de Windows, en alemán y japonés. El área interior en este equipo fue de 1008 × 661.

El recorrido incluyó la portada, Ajustes, Anuario, Filtros, Ficha, Editor, Usuarios, Ayuda, Acerca de, las tres pestañas de Capas, la selección y vista previa del informe y un aviso de texto largo. Se recorrieron los doce idiomas y se comprobó que las ventanas abiertas recibían las siete resoluciones del icono.

En la página generada por JasperReports faltan varios rótulos en japonés. Los textos todavía pendientes de traducción en el cliente aparecen en inglés por el fallback del proyecto.
