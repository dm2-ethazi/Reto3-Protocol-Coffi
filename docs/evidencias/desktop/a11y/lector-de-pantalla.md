# Pasada de lector de pantalla (UI Automation de Windows)

El Narrador de Windows lee lo que la aplicación expone por **UI Automation**. Esta pasada recorre esa misma interfaz con `System.Windows.Automation` desde PowerShell, contra el JAR real conectado al backend de aceptación (Docker, rama `feature/api-desktop`). Para entrar se usó un usuario básico y todo se hizo con el teclado: Tab, Enter y flechas.

| Pantalla | Qué anuncia el lector | Resultado |
|---|---|---|
| Login | «Usuario» (edición), «Contraseña» (edición), «Mostrar contraseña», «Iniciar», «Ajustes» e «Icono del Anuario de Hogwarts» (imagen) | OK |
| Login: orden de Tab | Usuario → Contraseña → Mostrar contraseña → Iniciar → Ajustes → vuelve a Usuario | OK, sin trampas de foco |
| Anuario | «Gryffindor, 274 personajes»…, «Buscar», «Buscar por nombre o alias (Enter)», «Crear un personaje (Ctrl+N)», «Volver a cargar los datos (F5)», «Tabla de personajes» y la fila con el nombre del personaje | OK |
| Ficha | «Volver», «Editar (Ctrl+E)», «Restaurar Casa al valor de PotterDB»…, «Restaurar todo», «Retrato del personaje: …», «Editar reseña» | OK |

## Corregido en esta pasada
- El campo de la reseña no tenía nombre: el `labelFor` del FXML apuntaba a un nodo declarado después y quedaba vacío. Ahora se enlaza en `FichaController` y se anuncia «Reseña».
- El mapa no aparecía en el árbol, porque un `Pane` sin rol se omite. Ahora tiene el rol de imagen y anuncia «Mapa: lugar · coordenadas» o «Sin ubicación».
- El botón «Acerca de» se anunciaba como «Anuario Digital de Hogwarts». Ahora dice «Acerca de».

## Limitaciones conocidas
- Las flechas de la barra de desplazamiento nativa de JavaFX se anuncian en inglés («increment» y «decrement»). Es un control interno de JavaFX: el contenido se recorre igual con el teclado.
- No se ha grabado audio del Narrador. La evidencia es el árbol UI Automation que el Narrador consume.
