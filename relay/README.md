# Relevo público de la API

La API se publica en **https://coffi-relay.coffi-anuario.workers.dev** mediante un relevo
HTTP sobre WebSocket. Sirve para redes que bloquean el puerto **7844**, el único que admite
Cloudflare Tunnel: el agente local abre un WebSocket saliente al puerto 443 del Worker y este
le reenvía las peticiones con streaming, incluidas las subidas por trozos de 5 MB y los
`Range`/206.

## Ficheros

| Fichero | Qué hace |
| --- | --- |
| `worker.js` | Worker de Cloudflare con Durable Object `Relay`: proxy HTTP, comprobación `__status` y autenticación del agente en `__agent` |
| `agent.js` | Agente local para Bun: recibe las peticiones del Worker y las ejecuta contra `http://127.0.0.1:8000` |
| `package.json` | Script `agente` para lanzar el agente |

## Despliegue del Worker

```bash
bash scripts/desplegar-relay.sh
```

El script necesita el token de Cloudflare en `$HOME/.cloudflare-token.txt` con permiso
«Account · Workers Scripts · Edit». Genera `data/relay-key.txt` (secreto compartido con el
agente) y `data/relay-public.txt` (URL pública). Ambos ficheros están ignorados por Git.
El destino se puede cambiar con `RELAY_SCRIPT` y la cuenta con `CLOUDFLARE_ACCOUNT_ID`.

## Agente local

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\arrancar-coffi.ps1
```

`arrancar-coffi.ps1` levanta las bases, la API y el agente, y reconecta solo si se cae.
El agente lee `RELAY_PUBLIC` y `RELAY_KEY` del entorno o de `data/relay-public.txt` y
`data/relay-key.txt`. La URL local se puede cambiar con `RELAY_LOCAL`.

Los frames del WebSocket van limitados a 1 MiB y se envían en trozos de 128 KiB. El agente
fija `X-Forwarded-Host` y `X-Forwarded-Proto` con el host público para que la API devuelva
`retrato_url` y `video_url` abiertas desde un móvil.

## Comprobación

```bash
bash scripts/probar-token.sh               # tokens locales y por la URL pública
bash scripts/prueba-relay.sh /tmp/video.mp4  # subida, descarga y borrado de un vídeo
```

`GET /__status` devuelve si el agente está conectado. Cloudflare responde `403 Error 1010`
si la petición no lleva `User-Agent`; los scripts ya envían uno.
