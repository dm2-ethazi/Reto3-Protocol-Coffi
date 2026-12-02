"""Vacía el cuerpo del cofre (Modelos/Mobiliario/cofre/cofre_cuerpo.obj) para que al abrirlo se vea por dentro.

blender_partir_cofre.py cerró el corte de la junta con una tapa plana pintada con el color más oscuro de la textura:
al abrir el cofre se veía una plancha negra a ras del borde. Este script:
  1. quita esa tapa (caras a la altura de la junta con la UV oscura),
  2. deja solo el borde: la parte de la tapa que queda fuera del hueco (recortada contra el rectángulo interior),
  3. hace el hueco: cuatro paredes y un fondo, unos centímetros hacia dentro, con la UV de una tabla del frente.
Si el cofre ya está vaciado (no encuentra la tapa) no hace nada.
Uso: python cofre_hueco.py"""
import os
import numpy as np

AQUI = os.path.dirname(os.path.abspath(__file__))
OBJ = os.path.normpath(os.path.join(AQUI, '..', 'Assets', '_Anuario', 'Modelos', 'Mobiliario', 'cofre', 'cofre_cuerpo.obj'))
GROSOR = 0.07      # madera de las paredes (m)
FONDO = 0.14       # altura del fondo por dentro (el cofre mide 0,76 m y la junta está a 0,67)


def leer(p):
    cab, V, VT, VN, F = [], [], [], [], []
    for l in open(p, encoding='utf-8'):
        s = l.split()
        if not s: continue
        if s[0] == 'v': V.append([float(x) for x in s[1:4]])
        elif s[0] == 'vt': VT.append([float(x) for x in s[1:3]])
        elif s[0] == 'vn': VN.append([float(x) for x in s[1:4]])
        elif s[0] == 'f': F.append([tuple(int(a) for a in q.split('/')) for q in s[1:]])
        elif s[0] in ('mtllib', 'g', 'usemtl', '#', 'o', 's'): cab.append(l.rstrip('\n'))
    return cab, np.array(V), np.array(VT), np.array(VN), F


def recortar(poli, eje, valor, dentro_menor):
    """Sutherland-Hodgman: deja la parte del polígono (lista de (x, z)) con coord[eje] <= valor (o >=)."""
    fuera = []
    def dentro(p): return p[eje] <= valor if dentro_menor else p[eje] >= valor
    for i in range(len(poli)):
        a, b = poli[i], poli[(i + 1) % len(poli)]
        if dentro(b):
            if not dentro(a): fuera.append(corte(a, b, eje, valor))
            fuera.append(b)
        elif dentro(a): fuera.append(corte(a, b, eje, valor))
    return fuera


def corte(a, b, eje, valor):
    t = (valor - a[eje]) / (b[eje] - a[eje]); return (a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1]))


def main():
    cab, V, VT, VN, F = leer(OBJ)
    # 1. la tapa del corte: caras horizontales a la altura máxima del corte con todas sus UV iguales (la oscura)
    def es_tapa(f):
        P = V[[q[0] - 1 for q in f]]; T = VT[[q[1] - 1 for q in f]]
        return np.ptp(P[:, 1]) < 1e-4 and P[0, 1] > 0.6 and np.ptp(T, axis=0).max() < 1e-6
    tapa = [f for f in F if es_tapa(f)]
    if not tapa:
        print('el cofre ya está vaciado'); return
    resto = [f for f in F if not es_tapa(f)]
    yj = V[tapa[0][0][0] - 1, 1]
    P = np.concatenate([V[[q[0] - 1 for q in f]] for f in tapa])
    x0, x1, z0, z1 = P[:, 0].min() + GROSOR, P[:, 0].max() - GROSOR, P[:, 2].min() + GROSOR, P[:, 2].max() - GROSOR

    # UV de madera: la cara más grande del frente (normal -Z) a media altura
    mejor, area_max = None, 0
    for f in resto:
        Q = V[[q[0] - 1 for q in f]]; n = np.cross(Q[1] - Q[0], Q[2] - Q[0]); a = np.linalg.norm(n)
        if a > 0 and n[2] / a < -0.95 and 0.25 < Q[:, 1].mean() < 0.55 and a > area_max: mejor, area_max = f, a
    T = VT[[q[1] - 1 for q in mejor]]; u0, v0 = T.min(0); u1, v1 = T.max(0)
    # la tabla es pequeña en la textura: se repite por bandas a lo largo de cada pared
    def uv_de(s, t): return (u0 + (u1 - u0) * (s % 1.0), v0 + (v1 - v0) * (t % 1.0))

    nV, nVT, nVN, nF = list(map(list, V)), list(map(list, VT)), list(map(list, VN)), list(resto)
    def vert(p, uv, n):
        nV.append(list(p)); nVT.append(list(uv)); nVN.append(list(n)); i = len(nV); return (i, i, i)
    def quad(a, b, c, d, n, uvs):
        A, B, C, D = (vert(p, uv, n) for p, uv in zip((a, b, c, d), uvs))
        nF.append([A, B, C]); nF.append([A, C, D])

    # 2. borde: la tapa vieja recortada fuera del rectángulo interior (cuatro franjas que no se pisan)
    franjas = [((0, x0, True),), ((0, x1, False),), ((0, x0, False), (0, x1, True), (1, z0, True)), ((0, x0, False), (0, x1, True), (1, z1, False))]
    for f in tapa:
        tri = [(V[q[0] - 1, 0], V[q[0] - 1, 2]) for q in f]
        for franja in franjas:
            poli = tri
            for eje, valor, menor in franja:
                poli = recortar(poli, eje, valor, menor)
                if len(poli) < 3: break
            if len(poli) < 3: continue
            ids = [vert((x, yj, z), uv_de(x / 0.5, z / 0.25), (0, 1, 0)) for x, z in poli]   # madera (y así no se confunde con la tapa vieja)
            # orden de la cara: el mismo giro que la tapa original (mira hacia arriba)
            for k in range(1, len(ids) - 1): nF.append([ids[0], ids[k], ids[k + 1]])

    # 3. hueco: paredes que miran hacia dentro y el fondo
    alto = yj - FONDO
    paredes = [  # (esquina a, esquina b, normal hacia el interior)
        ((x0, z0), (x1, z0), (0, 0, 1)), ((x1, z1), (x0, z1), (0, 0, -1)),
        ((x0, z1), (x0, z0), (1, 0, 0)), ((x1, z0), (x1, z1), (-1, 0, 0))]
    for (ax, az), (bx, bz), n in paredes:
        largo = np.hypot(bx - ax, bz - az)
        quad((ax, FONDO, az), (ax, yj, az), (bx, yj, bz), (bx, FONDO, bz), n,
             [uv_de(0, 0), uv_de(0, alto / 0.25), uv_de(largo / 0.5, alto / 0.25), uv_de(largo / 0.5, 0)])
    quad((x0, FONDO, z0), (x0, FONDO, z1), (x1, FONDO, z1), (x1, FONDO, z0), (0, 1, 0),
         [uv_de(0, 0), uv_de(0, (z1 - z0) / 0.25), uv_de((x1 - x0) / 0.5, (z1 - z0) / 0.25), uv_de((x1 - x0) / 0.5, 0)])

    # comprobar el giro de las caras nuevas contra su normal y escribir
    with open(OBJ, 'w', encoding='utf-8', newline='\n') as o:
        o.write('\n'.join(c for c in cab if c.startswith(('#', 'mtllib'))) + '\n# vaciado por cofre_hueco.py\n')
        for p in nV: o.write(f'v {p[0]:.5f} {p[1]:.5f} {p[2]:.5f}\n')
        for t in nVT: o.write(f'vt {t[0]:.5f} {t[1]:.5f}\n')
        for n in nVN: o.write(f'vn {n[0]:.5f} {n[1]:.5f} {n[2]:.5f}\n')
        o.write('g cofre_cuerpo\nusemtl Cofre\n')
        for k, f in enumerate(nF):
            if k >= len(resto):   # caras nuevas: si el giro no coincide con la normal, se invierte
                A, B, C = (np.array(nV[q[0] - 1]) for q in f[:3]); n = np.array(nVN[f[0][0] - 1])
                if np.dot(np.cross(B - A, C - A), n) < 0: f = f[::-1]
            o.write('f ' + ' '.join(f'{a}/{b}/{c}' for a, b, c in f) + '\n')
    print(f'tapa quitada ({len(tapa)} caras), hueco {x1 - x0:.2f} x {z1 - z0:.2f} x {yj - FONDO:.2f} m')


if __name__ == '__main__':
    main()
