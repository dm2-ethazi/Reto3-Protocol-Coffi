# Restaurar y última importación

**Pasos.** Editar el nombre de un personaje de PotterDB, pulsar «Restaurar» en Nombre y abrir Capas → Última importación.

**Esperado.** Distintivo «editado», vuelta al valor de la fuente y desglose de conservados por almacén.

**Obtenido: PARCIAL.**

- El nombre vuelve a «Aamir Loonat». [Fuente](1-fuente.png) · [Editado](2-editado.png) · [Confirmación](3-confirmacion.png) · [Resumen](4-resumen.png) · [Restaurado](5-restaurado.png) · [curl antes](antes-de-restaurar-curl.txt) · [curl después](despues-curl.txt)
- Al cambiar solo el nombre quedan marcados como editados también especie, género, casa y alias, así que futuras importaciones los conservarán.
- Última importación (56 páginas, 1150 altas, 4431 descartes): **«… en PostgreSQL» sale «—»** aunque la API envía `conservados_por_almacen.relational = 0`; `ImportReport` busca la clave `postgres`. [Captura](importacion.png) · [curl](importacion-final.txt) · [Arranque de la importación](importacion-inicio.txt)
