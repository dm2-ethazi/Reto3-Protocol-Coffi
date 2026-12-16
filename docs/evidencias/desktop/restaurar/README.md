# Restaurar y última importación

**Pasos.** Abrir Aberforth Dumbledore (PotterDB, sin ediciones), cambiar solo el nombre, comprobar con curl, pulsar «Restaurar» en Nombre y abrir Capas → Última importación.

**Esperado.** Solo `nombre` queda marcado, el género sigue siendo `Male`, vuelve el valor de la fuente y el desglose por almacén sale relleno.

**Obtenido: OK.** Tras editar, `campos_editados` solo tiene `nombre` y `genero` es `Male`; tras restaurar, el nombre vuelve y no queda ninguna marca. La última importación muestra 0 en PostgreSQL y 0 en XML, como la API.

[Fuente](1-fuente.png) · [Editado](2-editado.png) · [Confirmación](3-confirmacion.png) · [Resumen](4-resumen.png) · [Restaurado](5-restaurado.png) · [Importación](importacion.png) · [curl antes](antes-curl.txt) · [curl editado](editado-curl.txt) · [curl restaurado](despues-curl.txt) · [curl de la importación](importacion-curl.txt)
