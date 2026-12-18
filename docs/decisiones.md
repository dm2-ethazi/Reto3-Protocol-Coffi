# Decisiones técnicas

Qué elegimos, qué descartamos y qué coste asumimos.

## 1. PostgreSQL objeto-relacional, sin ORM

El pliego pide usar de verdad las funciones objeto-relacionales del gestor, y un ORM las ocultaría. El SQL está escrito
a mano en `backend/app/repositories/postgres.py` y siempre con parámetros.

| Necesidad | Lo que usamos | Alternativa puramente relacional |
|---|---|---|
| Lugar muggle | Tipo compuesto `tipo_ubicacion` | Tres columnas sueltas, o una tabla con clave ajena y `JOIN` |
| Varita | Tipo compuesto `tipo_varita` | Tabla `varita` con una fila por personaje |
| Alias | `text[]` con índice GIN | Tabla `alias` con clave compuesta y `JOIN` |
| Campos editados | `jsonb` | Tabla de auditoría con una fila por campo |

### Comparación con el mismo caso

Buscar a quien tenga el alias «The Boy Who Lived» y leer su lugar:

```sql
-- Objeto-relacional: una tabla
SELECT slug, (ubicacion).nombre_lugar
FROM personaje
WHERE alias @> ARRAY['The Boy Who Lived'];

-- Puramente relacional: tres tablas
SELECT p.slug, u.nombre_lugar
FROM personaje p
JOIN alias a ON a.personaje_id = p.id
LEFT JOIN ubicacion u ON u.personaje_id = p.id
WHERE a.texto = 'The Boy Who Lived';
```

| Criterio | Objeto-relacional | Relacional |
|---|---|---|
| Leer una ficha | Una fila | Varios `JOIN` |
| Ubicación a medias | Imposible: un `CHECK` valida el conjunto | Hay que repetir la regla en cada columna |
| Comparar dos ubicaciones | Una igualdad | Tres condiciones |
| Compartir una ubicación entre personajes | Se repite el valor | Mejor: una fila y varias referencias |
| Cambiar a otro gestor | Cuesta más | Más fácil |

**Por qué nos compensa:** la varita y la ubicación no existen sin su personaje, y los alias siempre se leen con él. Si un
lugar tuviera vida propia (foto, horario), lo pasaríamos a una tabla.

**Coste:** PostgreSQL no conserva los límites `numeric(9,6)` ni `varchar(100)` dentro del tipo compuesto, así que el rango
lo garantiza el `CHECK` de la tabla.

## 2. BaseX como base XML nativa

BaseX 11 se arranca con un contenedor, tiene XQuery 3.1, valida con XSD y ofrece REST. Descartamos eXist-db por ser más
pesado para lo mismo, y los ficheros XML sueltos porque el pliego los excluye.

- **Una colección por casa:** Q1 y Q3 recorren solo lo necesario. Cambiar de casa mueve el documento.
- **XSD en el servidor:** un documento inválido no se guarda.
- **Catálogo Q1–Q6 cerrado:** el cliente elige una consulta y envía valores. Nunca envía XQuery, así que no puede inyectarlo.

## 3. Formato binario propio: ANR1

| Opción | Por qué no |
|---|---|
| `pickle` | Puede ejecutar código al abrirlo |
| `ObjectOutputStream` | Ata el formato a Java |
| Protobuf o Avro | Generan código para un contenedor muy sencillo |
| ZIP | Válido, pero no demuestra el diseño de un formato con índice y verificación |
| `pg_dump` | No incluye BaseX ni los medios |

ANR1 tiene un índice para ir directo a una entrada, **CRC32** para detectar daños y **sha256** para confirmar el
contenido. Se escribe en un temporal y se renombra, así que nunca queda una copia a medias.

**Coste:** hay que mantener el formato. Por eso lleva número de versión y está documentado byte a byte.

## 4. Fotos y vídeos en el sistema de ficheros

| Opción | Valoración |
|---|---|
| BLOB en PostgreSQL | Todo en una transacción, pero la base crece mucho y servir vídeo por partes es costoso |
| **Ficheros con referencia** | **Elegida.** Permite `Range` y caché, y la base queda ligera |
| Almacén de objetos (S3) | Bueno a gran escala; aquí añade un servicio y más credenciales |

El riesgo son los ficheros sin dueño: `verify` los detecta por ruta y sha256. El servidor decide el nombre del fichero y
comprueba el contenido real, no la extensión.

## 5. Acceso: sesiones en vez de tokens dentro de las apps

Un token incluido en una app se puede extraer, por mucho que se cifre. Por eso el escritorio y Android **no llevan
ninguno**: se entra con una cuenta y el servidor entrega una sesión que caduca. En la base solo se guarda su sha256.

Unity no pide cuenta, porque es un juego. Lleva un token **cifrado y de solo lectura**. El cifrado dificulta leerlo, no lo
hace imposible; lo que limita el daño es que no puede modificar nada y se revoca en el servidor.

La dirección de la API tampoco se muestra ni se cambia en las apps. No es un secreto, porque se ve en el tráfico de red:
la protección está en el inicio de sesión y los permisos.

## 6. Relevo con Cloudflare Worker

La red del centro bloquea el puerto que necesita Cloudflare Tunnel. Nuestro agente abre una conexión saliente por el 443
y el Worker reenvía las peticiones. El servidor no expone ningún puerto a Internet.

## 7. Clientes

| Cliente | Elección | Motivo |
|---|---|---|
| Escritorio | JavaFX 21 y JasperReports en un fat JAR | El mismo fichero sirve en Windows y Linux |
| Android | Kotlin, Compose y CameraX | Acceso nativo a cámara y GPS |
| Unity | Unity 6, URP e Input System | Teclado, ratón y mando con las mismas acciones |

## Diferencias con el contrato

| Contrato | Entregado | Motivo |
|---|---|---|
| URL y token en Ajustes | Dirección fija y cuentas con sesión | Más seguro: no hay token que extraer |
| Cloudflare Quick Tunnel | Relevo propio | La red del centro lo bloquea |
| El snapshot no se sirve por la API | Se descarga solo con permiso de administración | Guardar una copia fuera del servidor |
| Dos idiomas | Doce en escritorio y Android | Ampliación |
