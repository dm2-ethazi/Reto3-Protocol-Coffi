# T-13 · Edición XML en BaseX

**Pasos.** En Capas elegir XML, buscar «Aceptacion Sin», elegir la ficha, ver el documento, escribir una reseña, guardar y volver a pedirlo. Enviar por curl un PUT de `nombre`.

**Esperado.** La reseña queda en BaseX y el PUT de `nombre` devuelve `XML_FIELD_READ_ONLY`.

**Obtenido: OK.** La reseña se relee, el log registra `xml_editado` y el PUT de `nombre` devuelve 409 `XML_FIELD_READ_ONLY`.

[Selección](seleccion.png) · [Formulario](formulario.png) · [Guardado](guardada.png) · [Relectura](relectura.png) · [XML antes](xml-inicial.txt) · [XML después](xml-final.txt) · [Log](docker-api.txt) · [PUT de nombre](nombre-solo-lectura.txt)

El `<nombre>` del documento conserva el nombre anterior a la edición de T-12 (ver el [índice](../README.md)).
