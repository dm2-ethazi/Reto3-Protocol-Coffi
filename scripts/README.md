# Scripts de arranque, despliegue y prueba

Todos los scripts se ejecutan desde la raíz del repositorio y leen la configuración de
`.env` o de `data/` (ficheros ignorados por Git).

| Script | Qué hace |
| --- | --- |
| `arrancar-coffi.ps1` | Levanta PostgreSQL, BaseX, migraciones y API con Docker Compose y arranca el agente del relevo. Idempotente; escribe en `data/logs/arranque-pc.log` |
| `arrancar-coffi.cmd` | Lanzador sin ventana del anterior para la carpeta Inicio de Windows |
| `desplegar-relay.sh` | Despliega el Worker de Cloudflare, guarda su secreto y escribe la URL pública en `data/relay-public.txt` |
| `relay-coffi.ps1` | Arranca o reinicia el agente local del relevo con Bun |
| `reiniciar-relay.ps1` | Reinicia el agente del relevo |
| `probar-token.sh` | Comprueba los tokens de `.env` contra la API local y la URL pública; acepta un token como argumento |
| `prueba-relay.sh` | Prueba de extremo a extremo: sube un vídeo por la URL pública en trozos de 5 MB, lo publica, lo descarga, comprueba el sha256 y lo borra |
| `tunel-coffi.ps1` | Cloudflare Quick Tunnel para redes que permiten el puerto 7844 (alternativa al relevo) |

## Uso habitual

```bash
bash scripts/desplegar-relay.sh
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\arrancar-coffi.ps1
bash scripts/probar-token.sh
bash scripts/prueba-relay.sh /tmp/video.mp4
```

El detalle del relevo está en [relay/README.md](../relay/README.md) y el arranque con Docker
en [docker/README.md](../docker/README.md).
