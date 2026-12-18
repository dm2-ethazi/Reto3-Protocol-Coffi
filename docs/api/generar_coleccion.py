"""Genera la colección de Postman a partir de openapi.json.

Uso, desde la raíz del repositorio:

    curl -s http://127.0.0.1:8000/openapi.json -o docs/api/openapi.json
    python docs/api/generar_coleccion.py
"""

import json
from pathlib import Path
from typing import Any

CARPETA = Path(__file__).resolve().parent
METODOS = ("get", "post", "put", "patch", "delete")
ENTRADA = {"usuario": "{{usuario}}", "password": "{{password}}"}
GUARDAR_TOKEN = "pm.collectionVariables.set('token', pm.response.json().token);"


def ejemplo(esquema: dict[str, Any], modelos: dict[str, Any], nivel: int = 0) -> Any:
    """Construye un valor de muestra válido en su forma para un esquema JSON."""

    if "$ref" in esquema:
        return ejemplo(modelos[esquema["$ref"].rsplit("/", 1)[-1]], modelos, nivel)
    for clave in ("example", "default", "const"):
        if esquema.get(clave) is not None:
            return esquema[clave]
    if esquema.get("enum"):
        return esquema["enum"][0]
    for clave in ("anyOf", "oneOf", "allOf"):
        opciones = [o for o in esquema.get(clave, []) if o.get("type") != "null"]
        if opciones:
            return ejemplo(opciones[0], modelos, nivel)
    tipo = esquema.get("type")
    if tipo == "object" or "properties" in esquema:
        if nivel > 3:
            return {}
        obligatorias = esquema.get("required") or list(esquema.get("properties", {}))[:1]
        return {
            n: ejemplo(p, modelos, nivel + 1)
            for n, p in esquema.get("properties", {}).items()
            if n in obligatorias
        }
    if tipo == "array":
        return []
    return {"integer": 1, "number": 1.0, "boolean": False}.get(str(tipo), "texto")


def peticion(
    ruta: str, metodo: str, operacion: dict[str, Any], modelos: dict[str, Any]
) -> dict[str, Any]:
    """Convierte una operación de OpenAPI en una petición de Postman."""

    parametros = operacion.get("parameters", [])
    partes = [f":{p[1:-1]}" if p.startswith("{") else p for p in ruta.strip("/").split("/")]
    consulta = [
        {
            "key": p["name"],
            "value": str(ejemplo(p.get("schema", {}), modelos)) if p.get("required") else "",
            "disabled": not p.get("required", False),
        }
        for p in parametros
        if p["in"] == "query"
    ]
    variables = [{"key": p["name"], "value": ""} for p in parametros if p["in"] == "path"]
    activos = "&".join(f"{q['key']}={q['value']}" for q in consulta if not q["disabled"])
    resultado: dict[str, Any] = {
        "name": operacion.get("summary") or f"{metodo.upper()} {ruta}",
        "request": {
            "method": metodo.upper(),
            "header": [],
            "description": operacion.get("description", ""),
            "url": {
                "raw": "{{servidor}}/" + "/".join(partes) + (f"?{activos}" if activos else ""),
                "host": ["{{servidor}}"],
                "path": partes,
                "query": consulta,
                "variable": variables,
            },
        },
    }
    contenido = operacion.get("requestBody", {}).get("content", {})
    if "application/json" in contenido:
        entrada = ruta.endswith("/auth/token")
        cuerpo = ENTRADA if entrada else ejemplo(contenido["application/json"]["schema"], modelos)
        resultado["request"]["body"] = {
            "mode": "raw",
            "raw": json.dumps(cuerpo, ensure_ascii=False, indent=2),
            "options": {"raw": {"language": "json"}},
        }
    elif contenido:
        resultado["request"]["body"] = {"mode": "file", "file": {}}
    if not operacion.get("security"):
        resultado["request"]["auth"] = {"type": "noauth"}
    if ruta.endswith("/auth/token"):
        resultado["event"] = [
            {"listen": "test", "script": {"type": "text/javascript", "exec": [GUARDAR_TOKEN]}}
        ]
    return resultado


def main() -> None:
    """Lee openapi.json, agrupa por etiqueta y escribe la colección."""

    api = json.loads((CARPETA / "openapi.json").read_text(encoding="utf-8"))
    modelos = api.get("components", {}).get("schemas", {})
    grupos: dict[str, list[dict[str, Any]]] = {}
    for ruta, operaciones in api["paths"].items():
        for metodo in METODOS:
            if metodo in operaciones:
                operacion = operaciones[metodo]
                grupo = (operacion.get("tags") or ["general"])[0]
                grupos.setdefault(grupo, []).append(peticion(ruta, metodo, operacion, modelos))
    esquema = "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"
    coleccion = {
        "info": {
            "name": "Anuario Digital de Hogwarts",
            "description": "Ejecuta primero la petición de /auth/token: guarda la sesión sola.",
            "schema": esquema,
        },
        "auth": {
            "type": "bearer",
            "bearer": [{"key": "token", "value": "{{token}}", "type": "string"}],
        },
        "variable": [
            {"key": "servidor", "value": "http://127.0.0.1:8000"},
            {"key": "usuario", "value": "admin"},
            {"key": "password", "value": ""},
            {"key": "token", "value": ""},
        ],
        "item": [{"name": nombre, "item": items} for nombre, items in sorted(grupos.items())],
    }
    destino = CARPETA / "anuario.postman_collection.json"
    destino.write_text(json.dumps(coleccion, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"{sum(map(len, grupos.values()))} peticiones en {len(grupos)} grupos")


if __name__ == "__main__":
    main()
