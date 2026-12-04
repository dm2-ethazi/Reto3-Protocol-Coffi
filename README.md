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

## Acceso público

La API se publica por el relevo de `relay/` en
**https://coffi-relay.coffi-anuario.workers.dev** (comprobación: `/health`).

No usa Cloudflare Quick Tunnel porque este equipo sale a internet por una red que
bloquea el puerto **7844**, el único que admite el túnel (QUIC por UDP y HTTP/2
por TCP); cloudflared asigna la URL pero no llega a registrarse y devuelve 530.
El relevo hace lo mismo por donde sí hay salida: el agente local abre un WebSocket
saliente al 443 del Worker, y este le reenvía las peticiones con streaming. Sirve
para las subidas de vídeo por trozos de 5 MB y para los `Range`/206.

```bash
bash scripts/desplegar-relay.sh      # despliega el Worker (API de Cloudflare)
powershell -File scripts\arrancar-coffi.ps1   # bases + API + agente del relevo
bash scripts/prueba-relay.sh /tmp/video.mp4  # prueba de extremo a extremo
```

El agente arranca con la sesión de Windows (carpeta Inicio, igual que el resto) y
reconecta solo. `scripts/tunel-coffi.ps1` sigue disponible para redes que permitan
el 7844.

### Tokens de la API

Cada cliente usa su propio token de `API_TOKENS` en el `.env` (40 caracteres hex),
siempre en la cabecera `Authorization: Bearer <token>`. Se comprueban con
`bash scripts/probar-token.sh` (local y URL pública).

`API_SCOPES` decide qué puede hacer cada token: `read` (consultas), `write` (altas,
cambios, subidas y borrados de medios) y `admin` (importaciones, snapshots y
`/persistence/run`). Un cliente que no aparezca conserva los tres. Unity solo tiene
`read`: si intenta escribir recibe `403 FORBIDDEN`.

Dos avisos que se confunden con «token inválido»:

- **403 con `Error 1010`**: no es el token; Cloudflare bloquea las peticiones sin
  `User-Agent`. Basta con enviar uno (`-A 'MiCliente/1.0'` en `curl`).
- **401 `UNAUTHORIZED`**: el token no llega, va con espacios/saltos de línea o no
  es el del `.env`. La cabecera debe ser exactamente `Bearer ` + los 40 hex.

## Estado

Sprint 2 en curso: API base en `feature/api` (#1) y esquema PostgreSQL en
`feature/sql` (#2). La CI y los hooks están operativos desde el primer PR.
