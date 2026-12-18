# Manual de uso

Qué se puede hacer con cada aplicación. Para instalarlas, consulta el [manual de instalación](instalacion.md).

| | Escritorio | Android | Juego |
|---|---|---|---|
| Buscar y ver fichas | Sí | Sí | Retratos de la sala |
| Crear, editar y borrar | Sí | No | No |
| Subir foto, vídeo y lugar | Foto y vídeo | Sí, con cámara y GPS | No |
| Informes PDF | Sí | No | No |
| Usuarios y copias | Con cuenta de administración | No | No |

Hay dos tipos de cuenta. La **básica** consulta y edita personajes. La de **administración**, además, gestiona usuarios,
importaciones y copias.

# Escritorio

## Entrar

Escribe tu usuario y contraseña y pulsa **Iniciar**. Al cerrar el programa la sesión termina, así que tendrás que volver a
entrar la próxima vez.

![Inicio de sesión](evidencias/desktop/maquetacion/es-light-login-1024x700.png)

## Buscar personajes

En **Anuario**, escribe un nombre o un alias. Cambia de página con las flechas y abre una ficha con doble clic o Intro.

![Anuario](evidencias/desktop/maquetacion/es-light-anuario-1024x700.png)

En **Filtros** puedes combinar casa y rol.

![Filtros](evidencias/desktop/maquetacion/es-light-filtros-1024x700.png)

## Ver una ficha

Reúne los datos, la foto, el vídeo y el lugar. El vídeo se puede ampliar sin perder el punto por el que ibas.

![Ficha](evidencias/desktop/medios/4-ficha-con-medios.png)

## Crear, editar y borrar

- **Crear:** pulsa **Nuevo** en el Anuario.
- **Editar:** abre la ficha y pulsa **Editar**. Los cambios quedan marcados como **Editado** y las importaciones los respetan.
- **Recuperar el valor original:** usa la restauración de la ficha.
- **Borrar:** pulsa la baja en la ficha y confirma. El personaje no vuelve a aparecer al importar.

![Editor](evidencias/desktop/maquetacion/es-light-editor-1024x700.png)

## Foto y vídeo

Abre **Capas**, elige la capa binaria y busca a la persona. La foto puede ser JPG o PNG; el vídeo, MP4 de hasta 60 segundos.

![Medios](evidencias/desktop/medios/3-video-subido.png)

## Capas

Enseña el mismo personaje en cada formato en que se guarda.

- **Documentos:** JSON y CSV solo se consultan. En XML se pueden editar campos como la reseña.
- **Consultas:** elige una de las seis del catálogo y rellena sus datos. Q6 pide confirmación porque borra un documento.
- **Importación:** resultado de cada importación y cambios propios que se han conservado.

![Capas](evidencias/desktop/maquetacion/es-light-capas-1024x700.png)
![Consultas](evidencias/desktop/maquetacion/es-light-capas-consultas-1024x700.png)

## Informes PDF

1. Pulsa **Generar informe** en el Anuario y marca a las personas. También puedes hacerlo desde una ficha.
2. Pulsa **Vista previa** y revisa las páginas.
3. Pulsa **Guardar PDF**.

![Selección](evidencias/desktop/maquetacion/es-light-informe-seleccion-1024x700.png)
![Vista previa](evidencias/desktop/maquetacion/es-light-informe-vista-previa-1024x700.png)

## Copias de seguridad (administración)

La copia es un fichero `.anr` con las tablas, los documentos XML y, salvo que lo desmarques, las fotos y los vídeos. No incluye las
cuentas.

1. Pulsa **Crear copia** y espera a que el estado sea **Listo**. Puedes seguir usando el programa.
2. Selecciónala y pulsa **Verificar** para comprobar que está íntegra.
3. Pulsa **Descargar** y guárdala fuera del servidor.

![Copias de seguridad](evidencias/desktop/final/light-1024-copias.png)

Recuperar una copia se hace en el servidor: está en el [manual de instalación](instalacion.md#7-copias-y-recuperación).

## Usuarios (administración)

Crea cuentas, cambia su contraseña o su rol, desactívalas o bórralas. **Cerrar sesiones** expulsa a esa persona de todos sus
dispositivos. La cuenta con candado solo se puede cambiar en el servidor.

![Usuarios](evidencias/desktop/final/light-1024-usuarios.png)

## Ajustes, ayuda y accesibilidad

En **Ajustes** se cambian el idioma (hay doce), el tema claro u oscuro y la reducción de movimiento.

![Ajustes](evidencias/desktop/final/light-1024-ajustes.png)

| Tecla | Qué hace |
|---|---|
| F1 | Ayuda |
| Alt (mantener) | Muestra el atajo de cada botón |
| Ctrl+B | Buscar |
| Ctrl+N | Nuevo personaje |
| F5 | Actualizar |
| Esc | Cerrar o volver |

![Atajos](evidencias/desktop/a11y/light-130-atajos.png)

# Android

## Entrar

Escribe tu usuario y contraseña. La sesión se mantiene hasta 30 días, aunque cierres la aplicación. Para salir, ve a
**Ajustes** y pulsa **Cerrar sesión**.

<img src="evidencias/android/01-login.png" alt="Inicio de sesión en Android" width="240"> <img src="evidencias/android/02-anuario.png" alt="Anuario en Android" width="240">

## Buscar y abrir una ficha

En **Anuario**, busca por nombre o filtra por casa. Toca una tarjeta para ver su ficha. Desde ahí puedes cambiar la foto, el
vídeo o el lugar de esa persona; al terminar vuelves a su ficha.

## Autorretrato

1. Abre **Retrato** y elige a la persona.
2. Haz la foto, o cambia a **Galería** para usar una que ya tengas.
3. Ajusta el encuadre con dos dedos y pulsa **Enviar retrato**. Con **Repetir** haces otra.

## Vídeo

1. Abre **Vídeo** y graba hasta 60 segundos. La grabación se detiene sola al llegar al límite.
2. Míralo antes de enviarlo y pulsa **Subir vídeo**.

**Si se corta la conexión**, la subida queda pendiente. Pulsa **Continuar subida** y seguirá por donde iba, aunque hayas
cerrado la aplicación.

<img src="evidencias/android/07-continuar-subida.png" alt="Subida pendiente en Android" width="240">

## Lugar

Abre **GPS** y activa la ubicación, elige un lugar destacado o escribe las coordenadas. Ponle nombre y guarda. No se envía tu
posición hasta que guardas.

# Juego: La Sala de los Retratos

Estás en una mazmorra bajo el colegio. Los retratos de las paredes son personas del anuario.

## Objetivo

1. Consigue los emblemas de las cuatro casas. Las llaves voladoras abren sus jaulas.
2. Libera a Dobby.
3. Reúne las páginas sueltas de los cofres y coge el anuario del atril.
4. Lee la última página y escapa por la cripta.

La partida se guarda sola. **Continuar** la retoma y **Nueva partida** empieza de cero.

## Ver un retrato

Acércate y pulsa **E** (X en Xbox, Cuadrado en PlayStation). Verás su foto, nombre, casa, rol y descripción.

![Ficha de un retrato](evidencias/unity/03-ficha-harry.jpg)

## Controles

| Acción | Teclado y ratón | Mando (Xbox / PlayStation) |
|---|---|---|
| Moverse y mirar | WASD y ratón | Sticks izquierdo y derecho |
| Correr | Mayús | Pulsar el stick izquierdo |
| Saltar | Espacio | A / Cruz |
| Usar o hablar | E | X / Cuadrado |
| Hechizos: Rayo, Lumos y Abrir | 1, 2 o 3 y clic | RT, Y / Triángulo, LT |
| Pausa | Esc | Menú / Options |
| Calidad gráfica | F1 | Vista / Share |

Los controles se ven siempre abajo a la derecha. Si el juego va lento, baja la calidad con F1.

# Mensajes frecuentes

| Mensaje | Qué hacer |
|---|---|
| La sesión ha caducado | Vuelve a entrar. Lo que tenías pendiente se conserva |
| No se puede conectar | Comprueba tu conexión. Si otras páginas funcionan, avisa a quien lleve el servidor |
| No tienes permiso | Esa función necesita una cuenta de administración |
| El vídeo dura más de 60 segundos | Recórtalo o graba otro |
| Ya existe una ficha con ese nombre | Busca la ficha existente y edítala |
