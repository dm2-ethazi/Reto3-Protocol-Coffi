# T-13 · Edición XML en BaseX

En Capas se eligió XML y se buscó el slug `aceptacion-demo-cofii`. El selector consulta también `GET /characters?q=...`, que devolvió HTTP 500. Para probar el resto, el programa de captura añadió al selector la ficha obtenida del endpoint de detalle. Se escribió una reseña en el formulario, se guardó y se volvió a abrir el documento.

**PARCIAL.** La escritura y relectura devolvieron la reseña. El log de la API registró `xml_editado` para el campo `resena`. El PUT de `nombre` devolvió HTTP 409 y `XML_FIELD_READ_ONLY`. El fallo de búsqueda (HTTP 500) sigue bloqueando la selección de la ficha desde Capas. [Selección bloqueada](busqueda-bloqueada.png) · [Guardado](guardada.png) · [Relectura](relectura.png) · [XML de BaseX](xml-final.txt) · [Log de la API](docker-api.txt) · [PUT de nombre](nombre-solo-lectura.txt)
