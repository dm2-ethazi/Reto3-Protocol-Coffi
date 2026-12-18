# Wiki del repositorio · Anuario Digital de Hogwarts

Índice de la documentación del Reto 3 (Protocol Coffi). Cada guía enlaza al código y a las
evidencias que describe.

## Documentación general

| Documento | Qué contiene |
| --- | --- |
| [README principal](../README.md) | Equipo, ramas, acceso, búsqueda y roles |
| [Manual de instalación](instalacion.md) | Servidor, primera importación, aplicaciones, copias y problemas |
| [Manual de uso](uso.md) | Qué se hace en el escritorio, Android y el juego |
| [Flujo y persistencia](persistencia.md) | Por dónde pasa un personaje y qué guarda cada capa |
| [Decisiones técnicas](decisiones.md) | Qué elegimos, qué descartamos y cambios respecto al contrato |
| [Diagramas UML](uml/README.md) | Despliegue, componentes, clases, casos de uso y secuencias |
| [API](api/README.md) | OpenAPI y colección de peticiones |
| [Proceso](proceso.md) | Análisis del trabajo en Git y mejoras |
| [Defensa](defensa.md) | Guion y preguntas previsibles |
| [Decálogo](decalogo.md) | Los diez principios aplicados al proyecto |
| [Arquitectura JavaFX](javafx-codigo.md) | Paquetes, informes, Capas, idiomas y accesibilidad |
| [Integración continua](ci.md) | Workflows y hooks |

## Documentación por componente

| Componente | Documento |
| --- | --- |
| API FastAPI | [backend/README.md](../backend/README.md) |
| PostgreSQL y migraciones | [sql/README.md](../sql/README.md) |
| Cliente de escritorio (JavaFX) | [desktop/README.md](../desktop/README.md) |
| Cliente Android (Kotlin) | [android/README.md](../android/README.md) |
| Juego Unity | [unity/README.md](../unity/README.md) |
| Docker y BaseX | [docker/README.md](../docker/README.md) |
| Relevo público (Cloudflare Worker) | [relay/README.md](../relay/README.md) |
| Scripts de arranque y prueba | [scripts/README.md](../scripts/README.md) |

## Evidencias

| Evidencia | Documento |
| --- | --- |
| Prueba integrada del servidor | [docs/evidencias/backend/README.md](evidencias/backend/README.md) |
| Aceptación de Android | [docs/evidencias/android/README.md](evidencias/android/README.md) |
| Aceptación del juego | [docs/evidencias/unity/README.md](evidencias/unity/README.md) |
| Aceptación del cliente de escritorio | [docs/evidencias/desktop/README.md](evidencias/desktop/README.md) |
| Accesibilidad del escritorio | [docs/evidencias/desktop-a11y.md](evidencias/desktop-a11y.md) |
| Lector de pantalla | [docs/evidencias/desktop/a11y/lector-de-pantalla.md](evidencias/desktop/a11y/lector-de-pantalla.md) |
| Maquetación y tipografía | [docs/evidencias/desktop/maquetacion/README.md](evidencias/desktop/maquetacion/README.md) |
| Medios | [docs/evidencias/desktop/medios/README.md](evidencias/desktop/medios/README.md) |
| Restaurar e importación | [docs/evidencias/desktop/restaurar/README.md](evidencias/desktop/restaurar/README.md) |
| Registro del cliente | [docs/evidencias/desktop/log-cliente/README.md](evidencias/desktop/log-cliente/README.md) |

## Pruebas del contrato

Las evidencias de las pruebas T-11, T-12, T-13, T-18, T-19, T-20 y T-26 están en
[docs/evidencias/desktop](evidencias/desktop/README.md). Las pruebas de backend se ejecutan
con `cd backend && uv run pytest` y las de SQL con `bash sql/tests/test_schema.sh`.

## Pendientes conocidos

| Tema | Estado |
| --- | --- |
| Token del juego | Va cifrado, pero alguien con conocimientos podría extraerlo. Solo permite leer y se anula en el servidor |
| Unity en CI | No se compila en GitHub Actions por la licencia. Las pruebas EditMode se ejecutan a mano |
| Lector de pantalla del escritorio | Revisado con UI Automation. Algunos controles propios de JavaFX se anuncian en inglés |
| Copias | Al cargar una copia se comparan todas las filas, pero no se recalcula la huella de los valores originales que una edición sustituyó |
