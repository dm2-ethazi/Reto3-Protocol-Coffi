# Imagen de la API del Anuario (contrato §3.3): Python 3.12, uv con lockfile,
# usuario sin privilegios y FFmpeg para los medios.
FROM python:3.12-slim AS base

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    UV_COMPILE_BYTECODE=1 \
    UV_LINK_MODE=copy \
    UV_PROJECT_ENVIRONMENT=/app/.venv \
    PATH="/app/.venv/bin:$PATH"

COPY --from=ghcr.io/astral-sh/uv:0.5.11 /uv /uvx /bin/

RUN apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg curl \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Dependencias primero, para aprovechar la caché de capas.
COPY pyproject.toml uv.lock ./
RUN uv sync --locked --no-dev --no-install-project

COPY app ./app
COPY schemas ./schemas

# Usuario sin privilegios; data/ es un volumen del anfitrión.
RUN groupadd --gid 10001 anuario \
    && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin anuario \
    && mkdir -p /app/data \
    && chown -R anuario:anuario /app

USER anuario

EXPOSE 8000

HEALTHCHECK --interval=15s --timeout=5s --start-period=20s --retries=5 \
    CMD curl -fsS http://127.0.0.1:8000/health >/dev/null || exit 1

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
