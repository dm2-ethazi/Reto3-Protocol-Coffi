# Guion de la defensa

Recorrido de unos 20 minutos y preguntas previsibles. Cada paso enseña algo que funciona, no una diapositiva.

## Antes de empezar

1. Arranca el servidor el día anterior y comprueba que `/health` responde con todas las capas en `ok`.
2. Haz la última importación y una copia binaria. Después no vuelvas a importar hasta la demo.
3. Ten abiertos el escritorio, el juego, el móvil y una terminal. Prepara una cuenta de administración y otra básica.
4. **Plan B:** si falla la red del centro, usa las aplicaciones compiladas contra el servidor local.

## Recorrido

| Min | Qué se enseña | Qué demuestra | Pliego |
|---|---|---|---|
| 0–2 | Diagrama de despliegue y `/health` | Tres clientes, una API y tres almacenes | 4.2 |
| 2–5 | Importar dos veces seguidas | La segunda no duplica nada | 4.4 |
| 5–8 | Buscar, abrir y editar una ficha en el escritorio | CRUD con errores claros y marca «Editado» | 4.3, 4.8 |
| 8–11 | Capas: cambiar la reseña, ejecutar Q1 y Q4 | Base XML nativa con consultas y cambios reales | 4.5 |
| 11–13 | Foto, vídeo y lugar desde el móvil | Cámara y GPS; aparecen en el escritorio al actualizar | 4.7, 4.8.2 |
| 13–15 | Entrar en la sala y acercarse a un retrato | La ficha llega de la misma API | 4.8.1 |
| 15–17 | Crear, verificar y descargar una copia binaria | Formato propio con índice y comprobación | 4.5 |
| 17–18 | Informe PDF individual y de grupo | JasperReports | 4.8 |
| 18–20 | Una PR con su CI y `proceso.md` | Trabajo en equipo e integración continua | 4.10 |

## Preguntas previsibles

### Acceso a datos

**¿Por dónde pasa un personaje?** PotterDB → JSON de evidencia → normalizador → PostgreSQL y BaseX. El CSV se calcula al
pedirlo y la copia binaria reúne todo. Está dibujado en [persistencia.md](persistencia.md).

**¿Qué tiene de objeto-relacional?** Los tipos compuestos de ubicación y varita, los alias en un array con índice GIN y las
marcas en `jsonb`. La comparación con tablas está en [decisiones.md](decisiones.md).

**¿Por qué dos bases de datos?** Cada dato tiene un solo dueño. PostgreSQL guarda la ficha; BaseX, la parte narrativa, que
es un documento con listas y texto.

**¿Qué ocurre si BaseX falla al guardar?** La API responde con un error. `verify` localiza cualquier diferencia entre almacenes
y `reconcile` la repara.

**¿Por qué no usar `pickle` o un ZIP?** `pickle` puede ejecutar código al abrirse. Con ANR1 diseñamos el índice y la
comprobación de integridad, que es lo que pide el apartado.

**¿Una importación borra mis cambios?** No. Los campos editados quedan marcados y se respetan hasta que se restauran.

### Seguridad

**¿Cómo evitáis la inyección?** El SQL va siempre con parámetros. En XML el cliente elige una consulta de un catálogo
cerrado y solo manda valores.

**¿Dónde está el token de la aplicación?** En el escritorio y en Android no hay. Se entra con una cuenta y el servidor da
una sesión que caduca; en la base solo queda su huella.

**¿Y en Unity?** Lleva un token cifrado de solo lectura. Alguien con conocimientos podría sacarlo, así que la protección
real es que no puede modificar nada y que se anula en el servidor.

### Clientes

**¿Por qué el mismo JAR vale en Windows y Linux?** Incluye las bibliotecas de JavaFX de ambos sistemas. La CI lo prueba en
los dos.

**¿Cómo habéis trabajado la accesibilidad?** Teclado completo, nombres para lector de pantalla, contraste en ambos temas,
tamaño de letra y reducción de movimiento.

**¿Qué pasa si el móvil se queda sin conexión?** Avisa y permite reintentar. Un vídeo a medias continúa por donde iba.

### Proceso

**¿Qué haríais distinto?** PR más pequeñas, una revisión obligatoria e integrar cada semana. Los datos están en
[proceso.md](proceso.md).

## Reparto para responder

| Tema | Persona |
|---|---|
| API, SQL y Android | Jairo |
| Repositorio de datos, importador, CSV y escritorio | Carlos |
| BaseX, XQuery, ANR1 y Unity | Iván |

Cada persona debería poder explicar también una parte que no hizo.

## Al terminar

Anula el token de Unity y cierra las sesiones de prueba.
