# T-19 · Consultas del catálogo

**Pasos.** Enviar por curl una consulta que no está en el catálogo. En Capas → Consultas XQuery, ejecutar Q1 a Q6 con sus parámetros sobre la ficha de prueba.

**Esperado.** `QUERY_NOT_ALLOWED` fuera del catálogo y resultados de Q1 a Q6. Q6 pide confirmación y borra el documento.

**Obtenido: OK.** [Fuera de catálogo](fuera-catalogo.txt) · [Q1](Q1.png) · [Q2](Q2.png) · [Q3](Q3.png) · [Q4](Q4.png) · [Q5](Q5.png) · [Confirmación de Q6](Q6-confirmacion.png) · [Q6: 1 borrado, quedan 0](Q6.png) · [Comprobación 404](Q6-comprobacion-curl.txt)

Q1 a Q5 se ejecutaron cuando la base solo tenía la ficha de prueba.
