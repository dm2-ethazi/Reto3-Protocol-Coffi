# Aceptación del cliente de escritorio

Fecha: 16/12/2026. API de `feature/api-desktop` en Docker con PotterDB importado (1150 altas; el listado muestra solo los nombres propios). El cliente se conecta directamente a la API en `http://localhost:8000/api/v1`.

T-11, T-12, T-13 y restaurar se ejecutaron con el JAR de `5cefc5e` y la API con las migraciones 009 y 010 (`2f2cdf2`). El resto se ejecutó antes, con el cliente `2aa7862` y la API `b1e93bb`.

Las capturas son de la ventana real, tomadas con un arnés que acciona los controles y usa `scene.snapshot`.

| Prueba | Resultado | Nota |
| --- | --- | --- |
| [T-11](T-11/README.md) Listado, búsqueda y filtros | OK | |
| [T-12](T-12/README.md) Alta, edición y baja | OK | |
| [T-13](T-13/README.md) Edición XML | OK | |
| [T-18](T-18/README.md) Solo lectura | OK | |
| [T-19](T-19/README.md) Consultas Q1–Q6 | OK | |
| [T-20](T-20/README.md) Informes 0, 1 y 200 | OK | |
| [T-26](T-26/README.md) Windows y Linux | OK | Linux por CI, en `cd7924d` |
| [Restaurar e importación](restaurar/README.md) | OK | |
| [Medios](medios/README.md) | OK | |
| [Log sin secretos](log-cliente/README.md) | OK | |

## Pendiente

1. **Cliente: un intervalo de fechas se formatea a medias.** Abrir la ficha de Albus Dumbledore o de Aberforth: «Nacimiento» sale como `16/08/1881, /1881-08-31`. El documento XML guarda `1881-08-16/1881-08-31 · …`. [Captura](T-11/ficha.png)
2. **Backend: el `<nombre>` del XML no sigue al nombre.** Editar el nombre con `PATCH /characters/{slug}` y pedir `GET /sources/xml/characters/{slug}`: el documento conserva el anterior. El contrato describe ese nombre como copia del título. [XML](T-13/xml-final.txt) · [Ficha relacional](T-12/edicion-curl.txt)

## Corregido desde la primera ejecución

El inicio de sesión por HTTP (`HTTP_400`), la búsqueda `q=` (500, faltaba la migración), el aviso «Sin conexión» ante un error del servidor, el slug repetido creado con `-2`, el desglose de PostgreSQL vacío y la edición que marcaba campos sin tocar.

Incidencia de entorno: con un volumen de PostgreSQL de otro arranque, `migrator` falla por contraseña ([salida](arranque-volumen-preexistente.txt)). Se usó el proyecto Compose `coffi-aceptacion`.
