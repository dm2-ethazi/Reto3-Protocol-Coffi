# T-18 · Capas de solo lectura

En Capas, elegir JSON y CSV. Por curl, enviar un PUT a `/sources/{json,csv}/characters/harry-potter`. Se esperaba que el escritorio señalara el modo de lectura y que la API rechazara la escritura.

**OK.** Los dos PUT devolvieron HTTP 409 con `LAYER_READ_ONLY`. La interfaz muestra el aviso de solo lectura. [JSON por curl](json.txt) · [CSV por curl](csv.txt) · [Aviso en CSV](csv-aviso.png) · [Aviso en JSON](json-aviso.png)
