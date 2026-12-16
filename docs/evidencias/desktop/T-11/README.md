# T-11 · Listado, búsqueda y filtros

**Pasos.** En el Anuario: listar, buscar por alias (`AliasOrca`) y por nombre (`Harry`), filtrar por casa (Gryffindor) y por rol (Alumnado) y abrir una ficha con Intro. Comparar con `GET /api/v1/characters`.

**Esperado.** La aplicación muestra los mismos resultados que la API.

**Obtenido: PARCIAL.**

- Filtro por casa con los datos importados: 274 personajes en la aplicación y en la API, con los mismos diez primeros. [Captura](filtrado-datos-reales.png) · [curl](filtros-datos-reales-curl.txt)
- Filtro por casa y rol y apertura de la ficha (antes de terminar la importación, con un solo personaje). [Filtros](filtros.png) · [Lista](filtrado.png) · [Ficha](ficha.png) · [curl](filtros-curl.txt)
- **FALLA la búsqueda**: `GET /characters?q=...` responde HTTP 500 (`function f_busqueda_nombre(text) does not exist`). La aplicación deja la tabla vacía con el texto «Sin conexión» aunque el servidor responde. [Captura](alias-error.png) · [Error por alias](alias-curl.txt)
