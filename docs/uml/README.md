# Diagramas UML

Cada diagrama tiene su fuente Mermaid (`.mmd`) y su imagen (`.png`). Para regenerarlos: `bash docs/uml/generar.sh`.

## Despliegue

Los tres clientes llegan a la API por un relevo HTTPS. Solo la API habla con las bases de datos.

![Despliegue](01-despliegue.png)

## Componentes

![Componentes](02-componentes.png)

## Clases

El modelo de datos, con los dos tipos compuestos de PostgreSQL y el documento XML:

![Modelo](03-clases-modelo.png)

Los servicios del backend y sus dependencias:

![Servicios](04-clases-servicios.png)

## Casos de uso

| Vista | Diagrama |
|---|---|
| General | [05](05-casos-uso-general.png) |
| Escritorio | [06](06-casos-uso-escritorio.png) |
| Unity | [07](07-casos-uso-unity.png) |
| Android | [08](08-casos-uso-android.png) |
| Backend | [09](09-casos-uso-backend.png) |

![General](05-casos-uso-general.png)

Mermaid no tiene notación propia de casos de uso: los casos van en óvalos y los actores, con un icono fuera del límite
del sistema.

## Secuencia y actividad

| Proceso | Diagrama |
|---|---|
| Importar desde PotterDB | [10](10-secuencia-importacion.png) |
| Subir un vídeo | [11](11-secuencia-video.png) |
| Iniciar y cerrar sesión | [12](12-secuencia-sesion.png) |
| Crear y recuperar una copia binaria | [13](13-secuencia-copia.png) |
| Recorrido del dato | [14](14-actividad-flujo-dato.png) |
