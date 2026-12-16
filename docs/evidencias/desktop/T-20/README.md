# T-20 · Informes PDF

**Pasos.** Con los datos de PotterDB (988 personajes en el selector): abrir «Informe PDF» sin marcar a nadie, generar la ficha de una persona y marcar 200. Abrir la vista previa y guardar.

**Esperado.** Con 0 no se genera nada. Con 1 y con 200 salen PDF válidos con encabezado y paginación.

**Obtenido: OK.**

- 0 personas: «Vista previa» queda desactivado. [Selector](seleccion.png)
- 1 persona: [vista previa](previa-una.png) · [PDF](una.pdf) (1 página)
- 200 personas: [selector](seleccion-200.png) · [vista previa](previa-200.png) · [PDF](doscientas.pdf) (13 páginas, «Página n de 13»), guardado con «Guardar PDF».
