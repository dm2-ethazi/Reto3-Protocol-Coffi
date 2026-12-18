# API del Anuario

| Fichero | Para qué |
|---|---|
| `openapi.json` | Descripción completa de las rutas, sus datos y sus errores |
| `anuario.postman_collection.json` | Todas las peticiones listas para probar |
| `generar_coleccion.py` | Vuelve a crear la colección cuando cambia la API |

## Probarla

1. Arranca el servidor como explica el [manual de instalación](../instalacion.md).
2. Importa la colección en Postman, Bruno o Insomnia.
3. Escribe tu contraseña en la variable `password` y ejecuta `POST /auth/token`. Las demás peticiones usan esa sesión.

Con el servidor en marcha, en ese mismo equipo también está la documentación interactiva: <http://127.0.0.1:8000/docs>.
Por la dirección pública está desactivada.

No guardes ni compartas la colección con tu contraseña escrita.
