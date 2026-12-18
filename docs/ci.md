# Integración continua y hooks

## Workflow

`.github/workflows/ci.yml` se ejecuta en cada push a `develop` y `feature/**` y en cada PR a `main`
o `develop`. El job `detect` mira qué carpetas cambian y solo lanza los jobs afectados.

Hay además un workflow `desktop.yml` que se activa solo con cambios en `desktop/**`: ejecuta
`mvn -B verify` en Ubuntu y Windows, sube el informe JaCoCo y el JAR sombreado como artefactos.

| Job | Se activa con | Qué hace |
|---|---|---|
| `backend` | `backend/**` o `sql/**` | `uv sync --locked`, Ruff, formato, mypy y pytest con FFmpeg, PostgreSQL y BaseX reales |
| `desktop` | `desktop/**` | `mvn -B verify` con JDK 21 |
| `android` | `android/**` | lint, pruebas unitarias y `assembleDebug` |
| `docs` | `docs/**` o `README.md` | comprueba que los enlaces locales existen |
| `ci` | siempre | check agregado: falla si algún job aplicable está en rojo |

Mientras una carpeta no tenga su fichero de proyecto (`backend/uv.lock`, `desktop/pom.xml` o
`android/gradlew`), su job se salta y `ci` sigue en verde. Unity no se compila en CI por la licencia:
sus pruebas se ejecutan en Unity (Window > General > Test Runner > EditMode) y se adjuntan a la PR.

El check que debe exigirse en la protección de ramas es **`ci`**, no los jobs individuales: así un PR
que solo toca documentación no queda bloqueado por jobs que no aplican.

## Hooks locales

Los hooks viven versionados en `.githooks/` y se activan una vez por clon:

```bash
git config core.hooksPath .githooks
```

| Hook | Qué comprueba |
|---|---|
| `pre-commit` | bloquea commits en `main`/`develop`, espacios, conflictos, JSON/TOML/YAML, ficheros > 2 MB y Ruff si hay Python en `backend/` |
| `pre-push` | bloquea push directo a `main`/`develop` y lanza las pruebas rápidas del backend si existe |
| `commit-msg` | exige `tipo(ámbito): descripción (#issue)` |

En Windows se ejecutan con Git Bash. Si un hook no arranca, comprueba que tiene permiso de ejecución
(`chmod +x .githooks/*`) y que `core.hooksPath` apunta a `.githooks`.
