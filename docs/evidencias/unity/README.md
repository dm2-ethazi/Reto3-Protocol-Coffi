# Aceptación del juego

18/12/2026. Versión 1.0.0 compilada para Windows, con la API, PostgreSQL y BaseX en Docker.

El recorrido lo hizo un programa de prueba añadido a una compilación aparte: coloca a quien juega delante de cada retrato, lo abre, lo
cierra y guarda la pantalla. Ese programa no está en el juego publicado.

| Qué se comprueba | Resultado |
|---|---|
| Retratos de la sala | 9, cada uno de una persona distinta |
| Aviso para abrir | Aparece al acercarse y desaparece al alejarse, en los nueve |
| Ficha | Nombre, casa, rol, foto y descripción llegan de la API |
| Persona borrada del anuario | Lienzo de repuesto y «Ficha no disponible». El juego sigue |
| Al cerrar la ficha | Se recupera el control en los nueve |
| Contador | Llega a 9/9 |
| Token y dirección | No aparecen en claro en ninguno de los 180 archivos del juego publicado |

| Captura | |
|---|---|
| [Menú](01-menu.jpg) | [Aviso al acercarse](02-aviso-al-acercarse.jpg) |
| [Ficha de Harry](03-ficha-harry.jpg) | [Ficha de Dumbledore](04-ficha-dumbledore.jpg) |
| [Nueve de nueve](05-nueve-de-nueve.jpg) | [Ficha no disponible](06-ficha-no-disponible.jpg) |

La prueba sirvió para corregir dos fallos: el título del menú salía cortado y el ratón no giraba la cámara hasta el primer clic.

## Pendiente

- Jugar una partida completa, de la caída a la salida por la cripta.
- Abrir el juego en un PC que no tenga Unity instalado.
