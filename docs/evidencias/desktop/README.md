# Aceptación del cliente de escritorio

Fecha: 16/12/2026. Cliente `2aa7862` (`java -jar`), API de `feature/api-desktop` (`b1e93bb`) en Docker con PotterDB importado: 1150 altas; el listado muestra 988 porque solo incluye nombres propios.

Las capturas son de la ventana real, tomadas con un arnés que acciona los controles y usa `scene.snapshot`. Como el inicio de sesión directo falla (fallo 1), **el resto de pruebas pasó por un puente local que reenvía las peticiones en HTTP/1.1**.

| Prueba | Resultado | Motivo |
| --- | --- | --- |
| [T-11](T-11/README.md) Listado y filtros | PARCIAL | La búsqueda por texto responde 500 |
| [T-12](T-12/README.md) Alta, edición y baja | PARCIAL | El slug repetido no muestra el 409: se crea con `-2` |
| [T-13](T-13/README.md) Edición XML | PARCIAL | Escribe y relee; la ficha no se puede elegir desde Capas por el 500 |
| [T-18](T-18/README.md) Solo lectura | OK | |
| [T-19](T-19/README.md) Consultas Q1–Q6 | OK | |
| [T-20](T-20/README.md) Informes 0, 1 y 200 | OK | |
| [T-26](T-26/README.md) Windows y Linux | OK | Linux por CI, en `cd7924d` |
| [Restaurar e importación](restaurar/README.md) | PARCIAL | Desglose de PostgreSQL vacío |
| [Medios](medios/README.md) | OK | |
| [Log sin secretos](log-cliente/README.md) | OK | |

## Fallos encontrados

Los fallos 1, 3, 4, 5 y 6 se corrigieron después en el cliente, con pruebas automáticas. La tabla y la lista describen la ejecución sobre `2aa7862`; falta repetir T-11, T-12, T-13 y restaurar sin puente.

1. **Cliente, bloqueante: no se puede iniciar sesión contra la API por HTTP.** Con la URL apuntando a la API (`http://localhost:8000/api/v1`), pulsar «Iniciar» da `HTTP_400`. `ApiClient` usa HTTP/2 por defecto y Uvicorn rechaza el POST con la petición de cambio a HTTP/2. Con `HttpClient.Version.HTTP_1_1` responde 200. [Prueba](T-26/login-java-http.txt)
2. **Backend: la búsqueda `q=` responde 500.** `GET /api/v1/characters?q=Harry`. Falta `sql/010_busqueda_nombre_propio.sql`, que `sql/README.md` cita y que define `f_busqueda_nombre()`. [Log](backend-incidencias.txt)
3. **Cliente: ante ese 500 la tabla dice «Sin conexión»** y no muestra el error. [Captura](T-11/alias-error.png)
4. **Cliente: el 409 de slug repetido no se ve**; se crea una segunda ficha con sufijo `-2`. Es el comportamiento programado, pero no el pedido en T-12.
5. **Cliente: «… en PostgreSQL» sale vacío** en la última importación: lee `postgres` y la API envía `relational`.
6. **Edición: cambiar solo el nombre marca también especie, género, casa y alias** como editados (no se ha determinado si corresponde al cliente o a la API). Además, el género pasa de `Male` a `male`. [curl](restaurar/antes-de-restaurar-curl.txt)

Incidencia de entorno: con un volumen de PostgreSQL de otro arranque, `migrator` falla por contraseña ([salida](arranque-volumen-preexistente.txt)). Se usó el proyecto Compose `coffi-aceptacion`.
