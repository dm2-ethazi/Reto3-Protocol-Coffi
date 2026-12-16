"""Busca caras solapadas en las mallas de las salas (Modelos/Arquitectura/Salas/*.obj): dos triángulos en el mismo plano
y mirando al mismo lado que se pisan. En Unity eso parpadea (z-fighting) y se ve "lo de debajo" al moverse.
Uso: python solapes.py   -> lista de sitios (centro en coordenadas de Unity, área solapada, materiales)."""
import glob, os, collections
import numpy as np

AQUI = os.path.dirname(os.path.abspath(__file__))
SALAS = os.path.normpath(os.path.join(AQUI, '..', 'Assets', '_Anuario', 'Modelos', 'Arquitectura', 'Salas'))
CELDA = 0.03   # rejilla de muestreo sobre cada plano (m)


def leer(p):
    V, F = [], []; mat = ''
    for l in open(p, encoding='utf-8', errors='ignore'):
        s = l.split()
        if not s: continue
        if s[0] == 'v': V.append([float(x) for x in s[1:4]])
        elif s[0] == 'usemtl': mat = s[1]
        elif s[0] == 'f':
            idx = [int(q.split('/')[0]) - 1 for q in s[1:]]
            for k in range(1, len(idx) - 1): F.append((idx[0], idx[k], idx[k + 1], mat))
    return np.array(V), F


def main():
    V, F = [], []
    for p in sorted(glob.glob(os.path.join(SALAS, '*.obj'))):
        v, f = leer(p); base = len(V); V += list(v); F += [(a + base, b + base, c + base, m, os.path.basename(p)) for a, b, c, m in f]
    V = np.array(V)
    planos = collections.defaultdict(list)
    for i, (a, b, c, m, arch) in enumerate(F):
        n = np.cross(V[b] - V[a], V[c] - V[a]); ln = np.linalg.norm(n)
        if ln < 1e-8: continue
        n = n / ln; d = float(n @ V[a])
        planos[(tuple(np.round(n, 2)), round(d / 0.001))].append(i)   # mismo plano (1 mm) y mismo lado
    sitios = []
    for (n, _), tris in planos.items():
        if len(tris) < 2: continue
        n = np.array(n); u = np.cross(n, [0, 1, 0] if abs(n[1]) < 0.9 else [1, 0, 0]); u /= np.linalg.norm(u); w = np.cross(n, u)
        P = {i: np.array([[V[k] @ u, V[k] @ w] for k in F[i][:3]]) for i in tris}
        celdas = collections.defaultdict(list)
        for i, T in P.items():
            mn, mx = T.min(0), T.max(0)
            xs = np.arange(np.floor(mn[0] / CELDA), np.ceil(mx[0] / CELDA) + 1) * CELDA + CELDA / 2
            ys = np.arange(np.floor(mn[1] / CELDA), np.ceil(mx[1] / CELDA) + 1) * CELDA + CELDA / 2
            if len(xs) * len(ys) > 200000: continue
            gx, gy = np.meshgrid(xs, ys); q = np.stack([gx.ravel(), gy.ravel()], 1)
            a, b, c = T; v0, v1 = c - a, b - a; v2 = q - a
            d00, d01, d11 = v0 @ v0, v0 @ v1, v1 @ v1; d20, d21 = v2 @ v0, v2 @ v1
            den = d00 * d11 - d01 * d01
            if abs(den) < 1e-12: continue
            s_ = (d11 * d20 - d01 * d21) / den; t_ = (d00 * d21 - d01 * d20) / den
            dentro = (s_ > 0.02) & (t_ > 0.02) & (s_ + t_ < 0.98)    # sin los bordes: dos caras que solo se tocan no cuentan
            for x, y in q[dentro]: celdas[(round(x / CELDA), round(y / CELDA))].append(i)
        dobles = [(k, v) for k, v in celdas.items() if len(set(v)) > 1]
        if not dobles: continue
        # agrupa por par de triángulos
        pares = collections.Counter()
        for k, v in dobles:
            s = sorted(set(v)); pares[(s[0], s[1])] += 1
        for (i, j), cnt in pares.items():
            area = cnt * CELDA * CELDA
            if area < 0.01: continue
            centro = (V[list(F[i][:3])].mean(0) + V[list(F[j][:3])].mean(0)) / 2
            sitios.append((area, centro, F[i][3], F[j][3], F[i][4]))
    sitios.sort(key=lambda s: -s[0])
    tot = sum(s[0] for s in sitios)
    print(f'{len(sitios)} solapes, {tot:.2f} m2 en total')
    for area, c, m1, m2, arch in sitios[:60]:
        print(f'{area:6.2f} m2  en ({-c[0]:.1f}, {c[1]:.1f}, {c[2]:.1f})  {m1}/{m2}  {arch}')   # x invertida: coordenadas de Unity


if __name__ == '__main__':
    main()
