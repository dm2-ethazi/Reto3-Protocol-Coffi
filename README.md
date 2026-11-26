# Reto 3 · Protocol Coffi

Anuario Digital de Hogwarts — Reto 3 del modelo ETHAZI (DM2).

## Equipo

| Integrante | GitHub | Área |
|---|---|---|
| Jairo Beneitez | [@jairoben](https://github.com/jairoben) | API y PostgreSQL |
| Carlos Méndez | [@CarlosMendez21](https://github.com/CarlosMendez21) | Escritorio y datos |
| Iván Salazar | [@ivansalcole](https://github.com/ivansalcole) | Unity, BaseX y medios |

## Estructura

`backend/` (API por capas) · `sql/` · `openapi/` · `docker/` · `android/` · `desktop/` · `unity/` · `docs/` · `scripts/` · `data/` · `media/`

## Ramas

- `main`: entrega.
- `develop`: integración.
- `feature/*`: una por apartado (`api`, `sql`, `android`, `desktop`, `unity`, `infra`, `docs`).

## Estado

Sprint 2 en curso: API base en `feature/api` (#1) y esquema PostgreSQL en
`feature/sql` (#2). La CI y los hooks están operativos desde el primer PR.
