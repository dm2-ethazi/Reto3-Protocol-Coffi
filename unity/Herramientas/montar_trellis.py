"""
Monta en Unity un modelo de TRELLIS ya exportado con blender_trellis.py, copiando los .meta y el material de otro
modelo de TRELLIS que ya funciona (mismo importador, normal como Normal map, remapeo de "defaultMat"), con GUID nuevos.

Uso (desde unity/Herramientas, con Unity sin compilar nada):
    python montar_trellis.py <Categoria>/<nombre> [<Categoria>/<modelo_base>=Mobiliario/candado] [metalico] [suavidad]
Escribe M_<nombre>.mat, los .meta del OBJ y de las texturas, y ORIGEN.txt. Después: refrescar Unity.
"""
import os
import re
import sys
import uuid

MODELOS = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "Assets", "_Anuario", "Modelos"))


def guid(ruta_meta):
    return re.search(r"guid: (\w+)", open(ruta_meta, encoding="utf-8").read()).group(1)


def copiar_meta(origen, destino, nuevo):
    s = open(origen, encoding="utf-8").read()
    s = re.sub(r"^guid: \w+", "guid: " + nuevo, s, count=1, flags=re.M)
    open(destino, "w", encoding="utf-8", newline="\n").write(s)
    return s


def main():
    nuevo = sys.argv[1]
    base = sys.argv[2] if len(sys.argv) > 2 else "Mobiliario/candado"
    metalico = sys.argv[3] if len(sys.argv) > 3 else None
    suavidad = sys.argv[4] if len(sys.argv) > 4 else None
    n, b = nuevo.split("/")[1], base.split("/")[1]
    dn, db = os.path.join(MODELOS, *nuevo.split("/")), os.path.join(MODELOS, *base.split("/"))
    g = {k: uuid.uuid4().hex for k in ("obj", "color", "normal", "mat", "origen")}
    # texturas: mismo importador que las del modelo base (la normal como Normal map)
    for t in ("color", "normal"):
        copiar_meta(f"{db}/{b}_{t}.jpg.meta", f"{dn}/{n}_{t}.jpg.meta", g[t])
    # material: el del modelo base apuntando a las texturas nuevas
    mat = open(f"{db}/M_{b}.mat", encoding="utf-8").read()
    mat = mat.replace(guid(f"{db}/{b}_color.jpg.meta"), g["color"]).replace(guid(f"{db}/{b}_normal.jpg.meta"), g["normal"])
    mat = mat.replace(f"m_Name: M_{b}", f"m_Name: M_{n}")
    if metalico is not None:
        mat = re.sub(r"- _Metallic: [\d.]+", f"- _Metallic: {metalico}", mat)
    if suavidad is not None:
        mat = re.sub(r"- _Smoothness: [\d.]+", f"- _Smoothness: {suavidad}", mat)
    open(f"{dn}/M_{n}.mat", "w", encoding="utf-8", newline="\n").write(mat)
    copiar_meta(f"{db}/M_{b}.mat.meta", f"{dn}/M_{n}.mat.meta", g["mat"])
    # OBJ: mismo importador, con "defaultMat" remapeado al material nuevo
    s = copiar_meta(f"{db}/{b}.obj.meta", f"{dn}/{n}.obj.meta", g["obj"])
    s = s.replace(guid(f"{db}/M_{b}.mat.meta"), g["mat"])
    open(f"{dn}/{n}.obj.meta", "w", encoding="utf-8", newline="\n").write(s)
    # origen
    cat = nuevo.split("/")[0]
    open(f"{dn}/ORIGEN.txt", "w", encoding="utf-8").write(
        f"Modelo: {n}\nCategoria: {cat}\nOrigen: TRELLIS.2 en la IA local del equipo (exportado con blender_trellis.py, montado con montar_trellis.py)\n")
    copiar_meta(f"{db}/ORIGEN.txt.meta", f"{dn}/ORIGEN.txt.meta", g["origen"])
    print(f"{nuevo}: obj {g['obj']}  material {g['mat']}")


if __name__ == "__main__":
    main()
