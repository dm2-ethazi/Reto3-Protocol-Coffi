# Wiki del repositorio · Anuario Digital de Hogwarts

Índice de la documentación del Reto 3 (Protocol Coffi). Cada guía enlaza al código y a las
evidencias que describe.

## Documentación general

| Documento | Qué contiene |
| --- | --- |
| [README principal](../README.md) | Equipo, ramas, acceso público, tokens, búsqueda y roles, estado del proyecto |
| [Manual de instalación](instalacion.md) | Requisitos, descarga del JAR y configuración local del cliente de escritorio |
| [Manual de uso](uso.md) | Recorrido por las pantallas del cliente de escritorio con capturas |
| [Arquitectura JavaFX](javafx-codigo.md) | Paquetes, arranque, informes, Capas, registro, i18n y accesibilidad |
| [Integración continua](ci.md) | Workflows de GitHub Actions y hooks locales de Git |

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
| Restaurar un snapshot ANR1 | Extrae los ficheros en `data/restored/<id>`, pero la carga de los CSV en una base limpia y la comparación de `row_hash` siguen sin implementar |
| Unity en CI | No se compila en GitHub Actions por la licencia; las pruebas EditMode se ejecutan y adjuntan a mano |
| Cliente de escritorio | El idioma de interfaz es más amplio que el del contrato (doce idiomas); las claves nuevas deben añadirse en todos los `messages_*.properties` |
| Lector de pantalla | Pasada hecha con UI Automation; no hay grabación de audio del Narrador y los controles nativos de JavaFX se anuncian en inglés |
| `openapi/` | La carpeta solo tiene `.gitkeep`; el esquema se sirve en `/openapi.json` pero no hay copia versionada |
| Android y Unity | No tienen todavía carpeta de evidencias en `docs/evidencias/` |
| `.env.example` | Conserva comentarios antiguos que mencionan las capas «que se configurarán en #2, #12 y #14» |
