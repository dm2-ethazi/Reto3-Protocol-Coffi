# API del Anuario

FastAPI por capas para el Anuario Digital de Hogwarts. En este issue (#1) la API
expone salud, traza y OpenAPI; las capas de persistencia llegan en #2, #6, #12 y #14.

## Arranque

```bash
cd backend
uv sync --locked
uv run uvicorn app.main:app --host 127.0.0.1 --port 8000
```

Copia `.env.example` a `.env` en la raíz del repositorio y cambia los tokens. La API
lee `.env` desde `backend/` o desde la raíz; `.env` está ignorado por Git.

## Rutas

| Método | Ruta | Token | Respuesta |
|---|---|---|---|
| GET | `/health` | No | `{estado, version, capas}` |
| GET | `/api/v1/characters/{slug}/trace` | Sí | Presencia y checksum por capa |
| POST | `/api/v1/snapshots` | Sí | `202 {snapshot_id, modo}`: exporta o restaura ANR1 v2 ([formato](../docs/anr1.md)) |
| GET | `/openapi.json` | No | Esquema OpenAPI |
| GET | `/docs` | No | Documentación interactiva |

```bash
curl http://127.0.0.1:8000/health
curl -H "Authorization: Bearer <token>" \
  http://127.0.0.1:8000/api/v1/characters/harry-potter/trace
```

## BaseX y narrativa (#12)

```bash
docker compose -f ../docker/basex/compose.yaml --env-file ../.env up -d --build
uv run python -m app.cli.narrativa ../data/raw/potterdb   # o una página JSON suelta
```

Detalle del documento, el XSD y la carga en [docs/basex.md](../docs/basex.md).

## Calidad

```bash
uv run ruff check .
uv run ruff format --check .
uv run mypy .
uv run pytest
BASEX_TEST_URL=http://admin:clave@127.0.0.1:8984 uv run pytest tests/test_basex_integracion.py
```

`pytest` exige cobertura ≥ 85 %. Los errores siempre tienen la forma
`{code, message, request_id}` y los logs JSON filtran tokens y contraseñas.

## Repositorio PostgreSQL (#6)

`app/repositories/postgres.py` accede a PostgreSQL 16 con SQL explícito y sin ORM:
listado con filtros, detalle, casas, upsert idempotente por `potterdb_id`, las consultas
Q1–Q5 de §5.2 y `PATCH` que escribe el valor y su marca en `campos_editados`.
El repositorio no confirma ni revierte: la transacción la cierra quien lo usa.

```bash
DATABASE_URL=postgresql://anuario:clave@127.0.0.1:5432/anuario bash sql/apply.sh

# Pruebas de integración contra PostgreSQL real; sin la variable se saltan.
POSTGRES_TEST_URL=postgresql://anuario:clave@127.0.0.1:5432/anuario uv run pytest
BASEX_TEST_URL=http://admin:clave@127.0.0.1:8984 uv run pytest tests/test_basex_integracion.py
```
