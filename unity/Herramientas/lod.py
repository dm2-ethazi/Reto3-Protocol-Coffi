"""Versiones LOD1 (pocas caras) de las rocas, sillares y raices de Blender, sin Blender:
agrupa los vertices en una rejilla (vertex clustering), funde cada grupo en uno y quita las caras que se degeneran.
Para verlas de lejos basta: la silueta se mantiene y las caras bajan a ~1/4."""
import numpy as np

def simplificar(malla, celdas=4):
    """malla: dict de geo.cargar_obj. celdas: divisiones de la rejilla en la dimension mayor, o (nx, ny, nz).
    Devuelve otro dict con el mismo formato (v, vt, vn, f, alto, radio)."""
    V = malla['v']; UV = malla['vt']
    mn = V.min(0); ext = np.maximum(V.max(0) - mn, 1e-6)
    paso = ext / np.array(celdas, float) if isinstance(celdas, tuple) else float(ext.max()) / celdas   # tupla: divisiones por eje (raices finas)
    clave = np.floor((V - mn) / paso + 1e-6).astype(int)
    grupos = {}
    idx = np.array([grupos.setdefault(tuple(c), len(grupos)) for c in clave])
    n = len(grupos)
    P = np.zeros((n, 3)); cuenta = np.zeros(n)
    np.add.at(P, idx, V); np.add.at(cuenta, idx, 1); P /= cuenta[:, None]
    # la UV de cada grupo es la del vertice original mas cercano a su centro (las costuras se estiran algo, de lejos no se nota)
    uv_de = np.zeros(n, int); mejor = np.full(n, np.inf)
    vt_de_v = {}
    for f in malla['f']:
        for i, j, _ in f: vt_de_v.setdefault(i, j)
    for i in range(len(V)):
        g = idx[i]; d = float(np.sum((V[i] - P[g]) ** 2))
        if d < mejor[g] and i in vt_de_v: mejor[g] = d; uv_de[g] = vt_de_v[i]
    caras, vistas = [], set()
    N = np.zeros((n, 3))
    for f in malla['f']:
        for k in range(1, len(f) - 1):
            a, b, c = idx[f[0][0]], idx[f[k][0]], idx[f[k + 1][0]]
            if len({a, b, c}) < 3: continue
            s = tuple(sorted((a, b, c)))
            if s in vistas: continue
            vistas.add(s)
            nf = np.cross(P[b] - P[a], P[c] - P[a])
            if np.linalg.norm(nf) < 1e-9: continue
            N[a] += nf; N[b] += nf; N[c] += nf
            caras.append([(a, a, a), (b, b, b), (c, c, c)])
    # misma orientacion que la malla original: geo.cargar_obj deja las caras en el orden del OBJ de Blender
    N /= np.maximum(np.linalg.norm(N, axis=1, keepdims=True), 1e-9)
    # si la normal media de las caras apunta hacia dentro (X negada al cargar invierte el giro), se le da la vuelta
    centro = P.mean(0)
    if np.mean(np.sum((P - centro) * N, axis=1)) < 0: N = -N
    return dict(v=P, vt=UV[uv_de], vn=N, f=caras, alto=float(P[:, 1].max()), radio=float(np.max(np.hypot(P[:, 0], P[:, 2]))))
