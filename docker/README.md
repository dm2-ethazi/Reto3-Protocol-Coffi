# Docker: API, PostgreSQL y BaseX

El `compose.yaml` de la raíz levanta el servicio completo en la red interna `anuario-net`.
Solo la API publica un puerto (`127.0.0.1:8000`); PostgreSQL y BaseX no se exponen.

## Servicios

| Servicio | Imagen o construcción | Qué hace |
| --- | --- | --- |
| `db` | `postgres:16-alpine` | Base operativa; los datos van al volumen `pgdata` |
| `basex` | `docker/basex` | BaseX 11.9 con la base `anuario`; los datos van a `basexdata` |
| `migrator` | `postgres:16-alpine` | Aplica `sql/apply.sh` y termina; es idempotente |
| `api` | `backend/Dockerfile` | API FastAPI en `127.0.0.1:8000`; monta `./data` en `/app/data` |

`api` espera a que `db` y `basex` estén sanos y a que `migrator` termine bien.

## Arranque

```bash
cp .env.example .env   # y cambia los tokens y contraseñas
docker compose up -d --build
curl http://127.0.0.1:8000/health
```

Para parar: `docker compose down`. Para borrar también los datos: `docker compose down -v`
(se pierden PostgreSQL y BaseX; después hay que importar).

Si el volumen de PostgreSQL viene de un arranque con otra contraseña, `migrator` falla con
`password authentication failed`. Usa la contraseña anterior o borra los volúmenes.

## BaseX

`docker/basex/` instala BaseX 11.9 sobre una JRE 21 y fija usuario y contraseña desde
`BASEX_USER` y `BASEX_PASSWORD` al arrancar. El contenedor expone BaseX por HTTP en el
puerto 8984 dentro de la red interna.

```bash
docker compose -f docker/basex/compose.yaml --env-file .env up -d --build
```

Ese Compose individual publica el 8984 en `127.0.0.1` para desarrollar con la API fuera de
Docker. En el Compose raíz el puerto no se publica y la API usa
`BASEX_URL=http://basex:8984`.

## Variables

El detalle está en `.env.example`: `POSTGRES_PASSWORD`, `DATABASE_URL`, `BASEX_URL`,
`BASEX_USER`, `BASEX_PASSWORD`, `API_TOKENS`, `API_SCOPES`, `API_DB_PASSWORD`,
`PUBLIC_BASE_URL`, `POTTERDB_URL`, `DATA_DIR`, `LOG_LEVEL` y `LOG_DIR`.

Las migraciones y su orden están en [sql/README.md](../sql/README.md). El acceso público
desde fuera del equipo está en [relay/README.md](../relay/README.md).
