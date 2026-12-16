# T-11 · Listado, búsqueda y filtros

**Pasos.** Iniciar sesión con la URL por defecto (`http://localhost:8000/api/v1`). En el Anuario: listar, buscar por nombre (`Harry`) y por alias (`Padfoot`), filtrar por Gryffindor y Profesorado y abrir la primera ficha con Intro. Comparar con `GET /api/v1/characters`.

**Esperado.** La aplicación muestra los mismos resultados que la API.

**Obtenido: OK.** Nombre: 1 resultado (Harry James Potter). Alias: 1 resultado (Sirius Black III). Filtros: 14, los mismos que la API.

[Listado](anuario-inicial.png) · [Por nombre](busqueda-nombre.png) · [Por alias](busqueda-alias.png) · [Ventana de filtros](filtros.png) · [Filtrado](filtrado.png) · [Ficha](ficha.png) · [curl](comparacion-curl.txt)

En la ficha, el nacimiento sale como «16/08/1881, /1881-08-31» (ver el [índice](../README.md)).
