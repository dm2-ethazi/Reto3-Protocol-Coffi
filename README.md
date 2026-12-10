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

## Búsqueda y roles

`GET /characters?q=` busca por **palabra o prefijo de palabra** en el nombre y en los
alias: `harry` encuentra «Harry James Potter» y «Harry Trigg», pero no «Charybdis».
No distingue mayúsculas ni tildes (`Hermíone` = `hermione`), no interpreta `%`, `_` ni
comillas como comodines y exige que todos los términos aparezcan. El slug queda fuera
porque se deriva del nombre y solo añadía ruido. El orden es: nombre exacto, nombre que
empieza por la consulta, palabra del nombre y, al final, alias. La forma canónica la da
`f_busqueda()` (migración `008`), con índice trigrama.

`rol` es un campo propio de la aplicación: la importación de PotterDB nunca lo escribe
(contrato §4.2.2). Para que el anuario tenga alumnado y profesorado hay una siembra
repetible que solo rellena las filas con `rol` NULL y no pisa una edición manual:

```bash
python -m app.cli.roles --fuente data/raw/potterdb            # simula
python -m app.cli.roles --fuente data/raw/potterdb --aplicar  # escribe
```

La regla: `profesorado` si sus puestos o títulos son de la plantilla de Hogwarts
(professor, headmaster, teacher, matron, librarian…); `alumnado` si tiene casa; `resto`
si no es ni una cosa ni la otra. El rol se puede corregir a mano con
`PATCH /characters/{slug}` y esa edición manda.

`GET /characters` devuelve `retrato_url` y `video_url` absolutas, construidas con
`X-Forwarded-Host` (el relevo) o `PUBLIC_BASE_URL`; `retrato_ref` sigue siendo la ruta
relativa a `data/`. El binario exige el mismo Bearer que el resto de la API.

## Estado

Las capas están integradas en `develop`: API FastAPI sobre PostgreSQL 16, ficha
documental en BaseX 11, medios en `data/media`, snapshot ANR1 y relevo público. La CI y
los hooks están operativos. Lo que falta son los clientes Android, escritorio y Unity,
que en este repositorio solo tienen su carpeta reservada.
