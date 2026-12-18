# Aceptación de Android

18/12/2026. Emulador Pixel 8a con la aplicación de la versión 1.0.0.

## Contra el servidor real

API, PostgreSQL y BaseX en Docker, con tres fichas creadas para la prueba. Entre la aplicación y el servidor había un intermediario que solo cortaba la
conexión o cerraba la sesión cuando se le pedía.

| Captura | Qué demuestra |
|---|---|
| [Inicio de sesión](01-login.png) | Pide usuario y contraseña. No muestra la dirección del servidor |
| [Anuario](02-anuario.png) | Lista de personajes con la cuenta abierta |
| [Ajustes](03-ajustes.png) | Cuenta y estado del servicio. Avisa del catálogo porque aún no se había importado nada |
| [Sesión caducada](04-sesion-caducada.png) | Vuelve al inicio y avisa de que lo pendiente se conserva |
| [Borrador conservado](05-borrador-conservado.png) | Tras entrar otra vez, el lugar escrito sigue ahí |
| [Subida cortada](06-subida-cortada.png) | Vídeo de 13,8 MB cortado al 38 %: queda pendiente |
| [Continuar subida](07-continuar-subida.png) | Después de cerrar y abrir la aplicación se puede seguir |
| [Vídeo y lugar](08-video-y-lugar.png) | La subida termina, el vídeo se reproduce y el lugar queda guardado |

## Accesibilidad, con un servidor simulado

Pantalla pequeña (720 × 1280) y letra al 200 %.

| Captura | Qué demuestra |
|---|---|
| [Anuario](09-letra-200-anuario.png) | La cabecera y las tarjetas se adaptan |
| [Ajustes](10-letra-200-ajustes.png) | Los textos largos pasan de línea |
| [Cierre de sesión](11-cierre-de-sesion.png) | Vuelve al inicio |

## Pendiente

La cámara y el GPS del emulador son simulados. Falta repetir la foto, el vídeo y el lugar en un móvil real.
