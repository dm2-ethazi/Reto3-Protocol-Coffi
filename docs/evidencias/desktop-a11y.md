# Accesibilidad del cliente de escritorio (contrato §7.2)

## Cómo se comprobó

- `mvn -B -q package -DskipTests` compila.
- Un programa de auditoría externo al repositorio recorre las pantallas y diálogos en JavaFX real (Windows 11, ventana de 1024 × 700) contra un servidor HTTP de prueba, en los temas claro y oscuro, al 100 % y al 130 %. Mide el tamaño de los controles enfocables, que tengan nombre, el contraste del texto pintado, los textos cortados, que enfocar no cambie tamaños ni rellenos y el anillo dorado. Las pulsaciones de teclado se envían como eventos.
- Un script aparte calcula el contraste de los pares color/fondo de `anuario.css` y `dark.css` (tabla del final).
- Resultado: ningún hallazgo salvo 12 avisos del `TabPane`, donde el anillo está en un nodo interior que la comprobación no mira; se ve en `foco-*-capas-pestana.png`.
- **No se ha probado con un lector de pantalla** (Narrador o NVDA): solo los atributos que JavaFX expone. Falta esa pasada manual.

Capturas en [`desktop/a11y/`](desktop/a11y/): `foco-*` (foco visible) y `light-130-*` / `dark-130-*` (letra al 130 %).

La auditoría se hizo antes de incorporar Inter, Open Sans y el mapa esquemático. Las capturas posteriores muestran la tipografía actual y la aceptación en Windows incluye una ficha con mapa. Las mediciones de foco y contraste de esta página corresponden a la auditoría original. [Maquetación y fuentes](desktop/maquetacion/README.md) · [Ficha de aceptación](desktop/T-11/ficha.png)

## Tabla §7.2 (escritorio)

| Criterio | Cómo se cumple |
|---|---|
| Contraste AA 4,5:1 | 146 pares de los dos temas, todos ≥ 4,5:1. Corregidos: subtítulo de la cabecera, texto guía de acceso y calendario, versión de portada y texto dorado (ahora #856538). |
| Teclado | Orden de Tab igual al visual, sin trampas (Tab sale de las áreas de texto). Ctrl+B, Ctrl+N, F5 y Esc (ver abajo). Atajos nuevos en `ShortcutsOverlay` y Ayuda. |
| Foco visible | Anillo #B08D57 de 2 px (`css/a11y.css`), dibujado hacia fuera para no mover nada; en botones y pestañas dorados lleva además una línea oscura. Filas de tabla y lista marcadas con fondo. |
| Lector de pantalla | Nombre en todos los controles, imágenes con texto, etiquetas unidas a su campo con mnemónico Alt+letra, filas y celdas legibles y avisos de estado. |
| No depender del color | La casa va escrita; los errores llevan icono y texto; la conexión lleva texto además del punto; cada campo inválido lleva su mensaje. |
| Tamaño de objetivo ≥ 32 px | Botones, conmutadores, casillas, desplegables, menús e iconos pulsables miden al menos 32 × 32. |
| Movimiento reducido | Ajuste «Reducir movimiento» (persistido): sin animación de pestañas ni indicadores giratorios. No había más animaciones. |
| Tamaño de letra | Ajuste 100 / 115 / 130 % (persistido). A 1024 × 700 y 130 % no se corta texto; lo que no cabe se desplaza, así que el mínimo de ventana no cambia. |
| Informes accesibles (PDF) | **No cubierto por esta línea** (`reports/*.jrxml` no se ha tocado ni comprobado). |

## Por pantalla

| Pantalla o diálogo | Qué se hizo |
|---|---|
| Login | Etiquetas unidas a los campos (antes `labelFor` quedaba vacío), error con icono y anunciado, icono de la app con texto, contraste del texto guía. Enter entra. |
| Shell | Estado de conexión anunciado, foco inicial en cada pantalla, atajos según la pantalla. |
| Anuario | Filas leídas con nombre de columna, casas con su recuento, «carga terminada» anunciada, el foco vuelve tras cargar, orden por teclado con el menú de la tabla (Shift+F10). Columna «Actualizado» sin cortes al 130 %. |
| Ficha | Retrato y filas de datos con texto, reseña leída entera, carga anunciada. |
| Editor | Orden de Tab corregido, errores con icono, foco en el primer campo erróneo con el mensaje como ayuda. |
| Capas | Confirmación al descartar cambios (F5, Ver documento, buscar, cambiar de capa o personaje, salir de la pantalla), Ctrl+B y Ctrl+Enter, celdas y documento legibles. |
| Ajustes | Nuevos ajustes de letra y movimiento. La ventana abierta desde el login se cierra con Esc y ya pinta el fondo oscuro (antes quedaba claro). |
| Usuarios | Lista y filas con nombre, F5 y Ctrl+N, formulario con etiquetas, estado anunciado. |
| Acerca de y Ayuda | Imagen con texto, zona desplazable con foco, Esc cierra. |
| Filtros | Chips con «grupo: opción», foco en la primera opción, Enter aplica y Esc cancela. |
| Informe | Menús de 32 px, lista manejable con Espacio y cada fila dice si está marcada. |
| Vista previa | Ctrl+0 ajusta al ancho, página anunciada, Enter guarda el PDF, Esc cierra. |
| Confirmaciones y alertas | La acción por defecto es la segura (Cancelar): Enter y Esc cancelan. Icono de error en las alertas. |

## Atajos

| Tecla | Comportamiento |
|---|---|
| Ctrl+B | Buscador del Anuario o de Capas; desde ficha, Ajustes o Usuarios va al Anuario; en el editor no hace nada para no perder lo escrito. |
| Ctrl+N | Alta de personaje; en Usuarios, alta de cuenta; en el editor no hace nada. |
| F5 | Recarga Anuario, ficha, Capas y Usuarios. |
| Esc | Cierra el diálogo o vuelve. |

## Límites conocidos

- El dorado del anillo sobre pergamino da 2,7:1, por debajo del 3:1 que WCAG pide a un indicador; es el color que fija el contrato.
- En los campos editables el nombre lo da la etiqueta (`labelFor`), no `accessibleText`: en JavaFX ese texto sustituye al valor escrito y el lector dejaría de leerlo.
- JavaFX no tiene regiones vivas: los avisos notifican el cambio de texto, pero el lector puede no decirlos si el nodo no tiene el foco.
- Las etiquetas de atajo (Ribbon Tips) al mantener Alt tardan ahora 600 ms (antes 110) para que Alt+letra funcione.
- Esc en el editor sigue descartando el formulario sin preguntar, como antes.
- Las claves nuevas solo están en `es` y `en`; el resto de idiomas usa el inglés.

## Contrastes medidos

| Tema | Texto | Fondo | Color | Sobre | Contraste |
|---|---|---|---|---|---|
| claro | `.value` | `.app-root` | #1B1B1B | #F5EFE1 | 15.02:1 |
| claro | `.muted` | `.app-root` | #6B6252 | #F5EFE1 | 5.24:1 |
| claro | `.field-label` | `.app-root` | #5C5443 | #F5EFE1 | 6.53:1 |
| claro | `.page-title` | `.app-root` | #1E3B2F | #F5EFE1 | 10.64:1 |
| claro | `.section-title` | `.app-root` | #1E3B2F | #F5EFE1 | 10.64:1 |
| claro | `.screen-title` | `.app-root` | #1E3B2F | #F5EFE1 | 10.64:1 |
| claro | `.error-text` | `.app-root` | #7F0909 | #F5EFE1 | 9.42:1 |
| claro | `.field-error` | `.app-root` | #7F0909 | #F5EFE1 | 9.42:1 |
| claro | `.ficha-name` | `.app-root` | #1B1B1B | #F5EFE1 | 15.02:1 |
| claro | `.ficha-role` | `.app-root` | #5C5443 | #F5EFE1 | 6.53:1 |
| claro | `.ficha-edited` | `.app-root` | #6B6252 | #F5EFE1 | 5.24:1 |
| claro | `.app-brand-title` | `.topbar` | #1E3B2F | #FBF7EC | 11.39:1 |
| claro | `.app-brand-sub` | `.topbar` | #6B6252 | #FBF7EC | 5.61:1 |
| claro | `.button` | `.button` | #1B1B1B | #EFE6D2 | 13.88:1 |
| claro | `.button.primary` | `.button.primary` | #F5EFE1 | #1E3B2F | 10.64:1 |
| claro | `.button.primary:hover` | `.button.primary:hover` | #F5EFE1 | #2A5141 | 7.79:1 |
| claro | `.button.danger` | `.button` | #7F0909 | #EFE6D2 | 8.70:1 |
| claro | `.button` | `.button:hover` | #1B1B1B | #E4D8BC | 12.18:1 |
| claro | `.back-button` | `.back-button` | #FFFDF7 | #1E3B2F | 11.99:1 |
| claro | `.home-settings` | `.app-root` | #5C5443 | #F5EFE1 | 6.53:1 |
| claro | `.index-title` | `.house-index` | #C9B98F | #1E3B2F | 6.28:1 |
| claro | `.index-item` | `.house-index` | #E9E1CF | #1E3B2F | 9.37:1 |
| claro | `.index-item:selected` | `.index-item:selected` | #FFFFFF | #445039 | 8.53:1 |
| claro | `.index-count` | `.house-index` | #C9B98F | #1E3B2F | 6.28:1 |
| claro | `.table-view .column-header .label` | `.table-view .column-header-background` | #F5EFE1 | #1E3B2F | 10.64:1 |
| claro | `.table-cell` | `.table-row-cell` | #1B1B1B | #FFFDF7 | 16.93:1 |
| claro | `.table-cell` | `.table-row-cell:odd` | #1B1B1B | #FAF5E9 | 15.83:1 |
| claro | `.table-cell` | `.table-row-cell:selected` | #1B1B1B | #DCCBA4 | 10.76:1 |
| claro | `.ficha-head-label` | `.ficha-table-head` | #1E3B2F | #E8DFC9 | 9.19:1 |
| claro | `.ficha-cell-label` | `.ficha-table` | #5C5443 | #FFFDF7 | 7.36:1 |
| claro | `.ficha-cell-label` | `.ficha-row-alt` | #5C5443 | #FAF5E9 | 6.88:1 |
| claro | `.ficha-cell-value` | `.ficha-row-alt` | #1B1B1B | #FAF5E9 | 15.83:1 |
| claro | `.video-empty-text` | `.video-slot` | #E8DFC9 | #1B1B1B | 12.98:1 |
| claro | `.portrait-empty-text` | `.portrait-frame` | #6B6252 | #E8DFC9 | 4.53:1 |
| claro | `.house-tag` | `.house-tag` | #FFFFFF | #6B6252 | 6.01:1 |
| claro | `.house-tag` | `.house-gryffindor` | #FFFFFF | #7F0909 | 10.79:1 |
| claro | `.house-tag` | `.house-slytherin` | #FFFFFF | #1A472A | 10.61:1 |
| claro | `.house-tag` | `.house-ravenclaw` | #FFFFFF | #0E1A40 | 16.93:1 |
| claro | `.house-hufflepuff` | `.house-hufflepuff` | #1B1B1B | #ECB939 | 9.49:1 |
| claro | `.login-title` | `.login-form-panel` | #1E3B2F | #FFFDF7 | 11.99:1 |
| claro | `.login-sub` | `.login-form-panel` | #6B6252 | #FFFDF7 | 5.91:1 |
| claro | `.login-form-panel .field-label` | `.login-form-panel` | #5C5443 | #FFFDF7 | 7.36:1 |
| claro | `.login-forgot` | `.login-form-panel` | #6B6252 | #FFFDF7 | 5.91:1 |
| claro | `.login-error` | `.login-form-panel` | #A32222 | #FFFDF7 | 7.35:1 |
| claro | `.login-form-panel .login-button` | `.login-form-panel .login-button` | #14211B | #B08D57 | 5.38:1 |
| claro | `.login-brand` | `.login-crest-panel` | #F7F2E7 | #264C3B | 8.63:1 |
| claro | `.login-brand-sub` | `.login-crest-panel` | #C9B98F | #264C3B | 4.96:1 |
| claro | `.dialog-pane > .header-panel .label` | `.dialog-pane > .header-panel` | #F5EFE1 | #1E3B2F | 10.64:1 |
| claro | `.dialog-pane .label` | `.dialog-pane` | #1B1B1B | #FBF7EC | 16.09:1 |
| claro | `.dialog-pane .muted` | `.dialog-pane` | #6B6252 | #FBF7EC | 5.61:1 |
| claro | `.confirm-title` | `.confirm-header` | #F5EFE1 | #1E3B2F | 10.64:1 |
| claro | `.value` | `.confirm-root` | #1B1B1B | #FBF7EC | 16.09:1 |
| claro | `.tooltip.app-tooltip` | `.tooltip.app-tooltip` | #F5EFE1 | #1E3B2F | 10.64:1 |
| claro | `.chip` | `.chip` | #1B1B1B | #EFE6D2 | 13.88:1 |
| claro | `.chip:selected` | `.chip:selected` | #F5EFE1 | #1E3B2F | 10.64:1 |
| claro | `.segmented .toggle-button` | `.segmented .toggle-button` | #1B1B1B | #EFE6D2 | 13.88:1 |
| claro | `.segmented .toggle-button:selected` | `.segmented .toggle-button:selected` | #F5EFE1 | #1E3B2F | 10.64:1 |
| claro | `.preview-col` | `.preview-head-row` | #F5EFE1 | #1E3B2F | 10.64:1 |
| claro | `.preview-cell` | `.preview-card` | #1B1B1B | #FFFDF7 | 16.93:1 |
| claro | `.preview-brand` | `.preview-head` | #F7F2E7 | #264C3B | 8.63:1 |
| claro | `.preview-brand-sub` | `.preview-head` | #C9B98F | #264C3B | 4.96:1 |
| claro | `.about-title` | `.about-header` | #F7F2E7 | #264C3B | 8.63:1 |
| claro | `.about-sub` | `.about-header` | #C9B98F | #264C3B | 4.96:1 |
| claro | `.about-tagline` | `.about-body` | #1B1B1B | #F5EFE1 | 15.02:1 |
| claro | `.keycap` | `.keycap` | #1E3B2F | #EFE6D2 | 9.83:1 |
| claro | `.help-action` | `.help-card` | #2B2B2B | #FFFDF7 | 13.92:1 |
| claro | `.help-plus` | `.help-card` | #5C5443 | #FFFDF7 | 7.36:1 |
| claro | `.capas-tabs .tab .tab-label` | `.capas-tabs .tab` | #1B1B1B | #E8DFC9 | 12.98:1 |
| claro | `.capas-tabs .tab:selected .tab-label` | `.capas-tabs .tab:selected` | #F5EFE1 | #1E3B2F | 10.64:1 |
| claro | `.capas-notice` | `.capas-notice` | #1B1B1B | #E8DFC9 | 12.98:1 |
| claro | `.aviso-error .label` | `.app-root` | #7F0909 | #F5EFE1 | 9.42:1 |
| claro | `.date-picker .text-field (texto guía)` | `.date-picker` | #6B6252 | #FFFDF7 | 5.91:1 |
| claro | `.login-form-panel .text-field (texto guía)` | `.login-form-panel .text-field` | #6B6252 | #FFFFFF | 6.01:1 |
| oscuro | `.value` | `.app-root` | #F2EDE3 | #161A24 | 14.91:1 |
| oscuro | `.muted` | `.app-root` | #A9A08C | #161A24 | 6.70:1 |
| oscuro | `.field-label` | `.app-root` | #C9BFA8 | #161A24 | 9.53:1 |
| oscuro | `.page-title` | `.app-root` | #EFE6D2 | #161A24 | 14.01:1 |
| oscuro | `.section-title` | `.app-root` | #EFE6D2 | #161A24 | 14.01:1 |
| oscuro | `.screen-title` | `.app-root` | #E9E1CF | #161A24 | 13.36:1 |
| oscuro | `.error-text` | `.app-root` | #F0B4B4 | #161A24 | 9.85:1 |
| oscuro | `.field-error` | `.app-root` | #F0B4B4 | #161A24 | 9.85:1 |
| oscuro | `.ficha-name` | `.app-root` | #F7F2E7 | #161A24 | 15.58:1 |
| oscuro | `.ficha-role` | `.app-root` | #C9BFA8 | #161A24 | 9.53:1 |
| oscuro | `.ficha-edited` | `.app-root` | #C9BFA8 | #161A24 | 9.53:1 |
| oscuro | `.app-brand-title` | `.topbar` | #E9E1CF | #1B2340 | 11.86:1 |
| oscuro | `.app-brand-sub` | `.topbar` | #A9A08C | #1B2340 | 5.95:1 |
| oscuro | `.button` | `.button` | #F2EDE3 | #232C44 | 11.88:1 |
| oscuro | `.button.primary` | `.button.primary` | #161A24 | #B08D57 | 5.63:1 |
| oscuro | `.button.primary:hover` | `.button.primary:hover` | #161A24 | #C6A36C | 7.34:1 |
| oscuro | `.button.danger` | `.button` | #F0B4B4 | #232C44 | 7.85:1 |
| oscuro | `.button` | `.button:hover` | #F2EDE3 | #2C3550 | 10.39:1 |
| oscuro | `.back-button` | `.back-button` | #FFFDF7 | #264C3B | 9.47:1 |
| oscuro | `.home-settings` | `.app-root` | #D8CFBA | #161A24 | 11.23:1 |
| oscuro | `.index-title` | `.house-index` | #C9B98F | #1E3B2F | 6.28:1 |
| oscuro | `.index-item` | `.house-index` | #E9E1CF | #1E3B2F | 9.37:1 |
| oscuro | `.index-item:selected` | `.index-item:selected` | #FFFFFF | #445039 | 8.53:1 |
| oscuro | `.index-count` | `.house-index` | #C9B98F | #1E3B2F | 6.28:1 |
| oscuro | `.table-view .column-header .label` | `.table-view .column-header-background` | #F5EFE1 | #2C3550 | 10.57:1 |
| oscuro | `.table-cell` | `.table-row-cell` | #F2EDE3 | #1B2130 | 13.77:1 |
| oscuro | `.table-cell` | `.table-row-cell:odd` | #F2EDE3 | #1F2637 | 12.94:1 |
| oscuro | `.table-cell` | `.table-row-cell:selected` | #F2EDE3 | #6E5B38 | 5.60:1 |
| oscuro | `.ficha-head-label` | `.ficha-table-head` | #EFE6D2 | #232C44 | 11.17:1 |
| oscuro | `.ficha-cell-label` | `.ficha-table` | #C9BFA8 | #1B2130 | 8.80:1 |
| oscuro | `.ficha-cell-label` | `.ficha-row-alt` | #C9BFA8 | #1F2637 | 8.27:1 |
| oscuro | `.ficha-cell-value` | `.ficha-row-alt` | #F2EDE3 | #1F2637 | 12.94:1 |
| oscuro | `.video-empty-text` | `.video-slot` | #D8CFBA | #0F131C | 11.99:1 |
| oscuro | `.portrait-empty-text` | `.portrait-frame` | #4A4234 | #E8DFC9 | 7.47:1 |
| oscuro | `.house-tag` | `.house-tag` | #FFFFFF | #6B6252 | 6.01:1 |
| oscuro | `.house-tag` | `.house-gryffindor` | #FFFFFF | #7F0909 | 10.79:1 |
| oscuro | `.house-tag` | `.house-slytherin` | #FFFFFF | #1A472A | 10.61:1 |
| oscuro | `.house-tag` | `.house-ravenclaw` | #FFFFFF | #0E1A40 | 16.93:1 |
| oscuro | `.house-hufflepuff` | `.house-hufflepuff` | #1B1B1B | #ECB939 | 9.49:1 |
| oscuro | `.login-title` | `.login-form-panel` | #F7F2E7 | #1C2334 | 14.04:1 |
| oscuro | `.login-sub` | `.login-form-panel` | #C9BFA8 | #1C2334 | 8.59:1 |
| oscuro | `.login-form-panel .field-label` | `.login-form-panel` | #E9E1CF | #1C2334 | 12.05:1 |
| oscuro | `.login-forgot` | `.login-form-panel` | #A9A08C | #1C2334 | 6.04:1 |
| oscuro | `.login-error` | `.login-form-panel` | #FFC2C2 | #1C2334 | 10.26:1 |
| oscuro | `.login-form-panel .login-button` | `.login-form-panel .login-button` | #14211B | #B08D57 | 5.38:1 |
| oscuro | `.login-brand` | `.login-crest-panel` | #F7F2E7 | #22402F | 10.21:1 |
| oscuro | `.login-brand-sub` | `.login-crest-panel` | #C9B98F | #22402F | 5.87:1 |
| oscuro | `.dialog-pane > .header-panel .label` | `.dialog-pane > .header-panel` | #F5EFE1 | #2C3550 | 10.57:1 |
| oscuro | `.dialog-pane .label` | `.dialog-pane` | #F2EDE3 | #1B2130 | 13.77:1 |
| oscuro | `.dialog-pane .muted` | `.dialog-pane` | #A9A08C | #1B2130 | 6.19:1 |
| oscuro | `.confirm-title` | `.confirm-header` | #F5EFE1 | #2C3550 | 10.57:1 |
| oscuro | `.value` | `.confirm-root` | #F2EDE3 | #1B2130 | 13.77:1 |
| oscuro | `.tooltip.app-tooltip` | `.tooltip.app-tooltip` | #F2EDE3 | #2C3550 | 10.39:1 |
| oscuro | `.chip` | `.chip` | #E9E1CF | #232B3D | 10.87:1 |
| oscuro | `.chip:selected` | `.chip:selected` | #161A24 | #B08D57 | 5.63:1 |
| oscuro | `.segmented .toggle-button` | `.segmented .toggle-button` | #F2EDE3 | #232C44 | 11.88:1 |
| oscuro | `.segmented .toggle-button:selected` | `.segmented .toggle-button:selected` | #161A24 | #B08D57 | 5.63:1 |
| oscuro | `.preview-col` | `.preview-head-row` | #F5EFE1 | #1E3B2F | 10.64:1 |
| oscuro | `.preview-cell` | `.preview-card` | #F2EDE3 | #1B2130 | 13.77:1 |
| oscuro | `.preview-brand` | `.preview-head` | #F7F2E7 | #264C3B | 8.63:1 |
| oscuro | `.preview-brand-sub` | `.preview-head` | #C9B98F | #264C3B | 4.96:1 |
| oscuro | `.about-title` | `.about-header` | #F7F2E7 | #264C3B | 8.63:1 |
| oscuro | `.about-sub` | `.about-header` | #C9B98F | #264C3B | 4.96:1 |
| oscuro | `.about-tagline` | `.about-body` | #F2EDE3 | #161A24 | 14.91:1 |
| oscuro | `.keycap` | `.keycap` | #E9E1CF | #232B3D | 10.87:1 |
| oscuro | `.help-action` | `.help-card` | #E9E1CF | #1B2130 | 12.35:1 |
| oscuro | `.help-plus` | `.help-card` | #C9B98F | #1B2130 | 8.28:1 |
| oscuro | `.capas-tabs .tab .tab-label` | `.capas-tabs .tab` | #E9E1CF | #232B3D | 10.87:1 |
| oscuro | `.capas-tabs .tab:selected .tab-label` | `.capas-tabs .tab:selected` | #1B1B1B | #B08D57 | 5.57:1 |
| oscuro | `.capas-notice` | `.capas-notice` | #E9E1CF | #232B3D | 10.87:1 |
| oscuro | `.aviso-error .label` | `.app-root` | #F0A0A0 | #161A24 | 8.48:1 |
| oscuro | `.date-picker .text-field (texto guía)` | `.date-picker` | #A9A08C | #1F2637 | 5.82:1 |
| oscuro | `.login-form-panel .text-field (texto guía)` | `.login-form-panel .text-field` | #A9A08C | #1F2637 | 5.82:1 |
