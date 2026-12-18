# Flujo y persistencia del dato

Cómo llega un personaje desde PotterDB hasta las pantallas, qué se guarda en cada sitio y cómo se comprueba.

![Recorrido del dato](uml/14-actividad-flujo-dato.png)

## Un dueño por dato

Cada dato tiene un único almacén que manda. Así no hay copias que sincronizar.

| Almacén | Qué guarda | Quién escribe |
|---|---|---|
| `data/raw/potterdb` (JSON) | Respuesta original de PotterDB, con sha256 y fecha | Solo la importación |
| PostgreSQL | Identidad, casa, rol, descripción, alias, varita, ubicación y marcas de edición | `/characters` y la importación |
| BaseX (XML) | Nacimiento, muerte, familia, puestos, títulos y reseña | `/sources/xml` y la importación |
| `data/media` | Los bytes de retratos y vídeos | Rutas de medios |
| CSV | Nada: se calcula desde PostgreSQL al pedirlo | — |
| ANR1 (binario) | Copia fechada de todo lo anterior | Administración |

Única excepción: `vivo` se calcula a partir de la muerte del documento XML y se guarda en PostgreSQL para poder filtrar.

## De PotterDB a la base de datos

1. **Descarga.** Páginas de 100, con 10 s de límite y tres reintentos con espera creciente. Cada página se guarda tal cual.
2. **Limpieza.** Se unifican nulos («Unknown», vacío), espacios y Unicode (NFC), y se quitan alias repetidos.
3. **Selección.** Se descarta lo que no es alumnado o profesorado de Hogwarts.
4. **Emparejamiento.** Por `potterdb_id`; si no existe, por `slug`.
5. **Escritura en PostgreSQL**, en una sola transacción. Si algo falla, no queda nada a medias.
6. **Documento XML** en BaseX, en la colección de su casa y validado con `backend/schemas/anuario.xsd`.
7. **Retrato**, solo si el personaje no tiene uno.
8. **Descripción** de los personajes de la sala de Unity, solo si está vacía.

El detalle está en la [secuencia de importación](uml/10-secuencia-importacion.png).

### Qué pasa al importar otra vez

| Situación | Resultado |
|---|---|
| La fuente no ha cambiado | 0 altas y 0 actualizaciones |
| Alguien editó un campo | Se conserva; la marca está en `campos_editados` |
| El personaje se borró | No reaparece: queda una lápida en `borrado_en` |
| Se quiere volver al original | `POST /characters/{slug}/restore-source` |

## Transformaciones por formato

| Dato | PostgreSQL | CSV | XML |
|---|---|---|---|
| Nulo | `NULL` | `\N` | El elemento no aparece |
| Alias | `text[]` | Array JSON en la celda | Hasta tres elementos `<alias>` |
| Varita y ubicación | Tipo compuesto | Objeto JSON en la celda | No se guardan |
| Casa | Clave ajena a `casa` | Nombre | Colección donde vive el documento |
| Medio | Ruta y sha256 | Ruta | No se guarda |

## Cómo se sigue el rastro

- `slug`: identificador legible y estable.
- `potterdb_id`: identidad en la fuente.
- `import_id`: de qué importación viene.
- `row_hash`: huella de los campos de la fuente. Si no cambia, no hay nada que actualizar.
- `GET /characters/{slug}/trace`: en qué capas está y con qué checksum.
- `request_id`: une la respuesta que ve el cliente con su línea en el log.

`row_hash` cubre solo los campos de la fuente. Los propios (rol, descripción, ubicación, medios) no forman parte de él.

## Mantenimiento

`POST /persistence/run` tiene tres modos:

| Modo | Qué hace |
|---|---|
| `verify` | Compara PostgreSQL, BaseX, medios y copia binaria. No corrige |
| `reconcile` | Crea el documento XML que falte. No pisa los existentes |
| `rebuild` | Genera una copia binaria nueva |

## Copia binaria ANR1

Un fichero `.anr` contiene el anuario completo: tablas en CSV, documentos XML y medios.

```
cabecera (32 bytes)   "ANR1", versión, nº de entradas, posiciones y CRC32
datos                 cada entrada, una detrás de otra
manifiesto JSON       fecha, contenido y sha256 del conjunto
índice + CRC32        ruta, tipo, posición, longitud, CRC32 y sha256 por entrada
```

Las cuentas y sesiones **no** van en la copia: un fichero que se descarga y se mueve no debe llevar credenciales.
El formato byte a byte está en [backend/README.md](../backend/README.md).

![Copia binaria](uml/13-secuencia-copia.png)
