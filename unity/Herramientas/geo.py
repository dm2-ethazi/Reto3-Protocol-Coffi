"""Libreria de geometria para la arquitectura de la mazmorra (salas completas como OBJ).
Coordenadas Unity (Y arriba, Z norte, X este). Cada cara se orienta sola: se le pasa la normal
deseada (hacia donde se ve) y se le da la vuelta si hace falta. UV mundo con periodo de 2 m.
Al guardar se niega X y se invierten las caras (el importador OBJ de Unity vuelve a negar X)."""
import numpy as np, math, os, re, uuid
P = 2.0   # periodo de la textura en metros

def nrm(v):
    v = np.asarray(v, float); l = np.linalg.norm(v)
    return v / l if l > 1e-12 else v

def uv_proy(p, n):
    """UV proyectada segun el eje dominante de la normal (igual que el kit antiguo)."""
    if abs(n[1]) >= abs(n[0]) and abs(n[1]) >= abs(n[2]):
        return (p[0] / P, p[2] / P * (1 if n[1] > 0 else -1))
    if abs(n[0]) >= abs(n[2]):
        return (p[2] / P * np.sign(n[0] or 1), p[1] / P)
    return (p[0] / P * (-np.sign(n[2] or 1)), p[1] / P)

class M:
    def __init__(s):
        s.v = []; s.vt = []; s.vn = []; s.groups = {}

    # ---------- primitivas
    def cara(s, pts, mat, n=None, vns=None, uvs=None, uvn=None):
        """Poligono convexo. n: normal deseada. vns: normales por vertice. uvs: UV a mano.
        uvn: normal usada solo para proyectar la UV (p. ej. (0,-1,0) en bovedas)."""
        pts = [np.asarray(p, float) for p in pts]
        # quita vertices repetidos consecutivos (triangulos degenerados en los vertices de las bovedas)
        k = [0] + [i for i in range(1, len(pts)) if np.linalg.norm(pts[i] - pts[i - 1]) > 1e-7]
        if len(k) > 1 and np.linalg.norm(pts[k[-1]] - pts[0]) < 1e-7: k = k[:-1]
        if len(k) < 3: return
        pts = [pts[i] for i in k]
        if vns is not None: vns = [vns[i] for i in k]
        if uvs is not None: uvs = [uvs[i] for i in k]
        N = np.zeros(3)
        for i in range(len(pts)):
            a, b = pts[i], pts[(i + 1) % len(pts)]
            N += np.cross(a, b)
        # Newell == cross(b-a, c-a) para un triangulo: misma convencion que el kit antiguo
        if np.linalg.norm(N) < 1e-10: return
        if n is not None and np.dot(N, n) < 0:
            pts = pts[::-1]; N = -N
            if vns is not None: vns = vns[::-1]
            if uvs is not None: uvs = uvs[::-1]
        fn = nrm(N); un = nrm(uvn) if uvn is not None else fn
        idx = []
        for i, p in enumerate(pts):
            s.v.append(p)
            s.vt.append(uvs[i] if uvs is not None else uv_proy(p, un))
            s.vn.append(nrm(vns[i]) if vns is not None else fn)
            idx.append(len(s.v))
        s.groups.setdefault(mat, []).append(idx)

    def caja8(s, c, mat, skip=()):
        """Caja a partir de 8 esquinas: c[i] con i = x + 2*y + 4*z (bits: x,y,z)."""
        c = [np.asarray(p, float) for p in c]; cen = sum(c) / 8
        F = {'-x': (0, 2, 6, 4), '+x': (1, 3, 7, 5), '-y': (0, 1, 5, 4), '+y': (2, 3, 7, 6), '-z': (0, 1, 3, 2), '+z': (4, 5, 7, 6)}
        for k, f in F.items():
            if k in skip: continue
            q = [c[i] for i in f]; fc = sum(q) / 4
            s.cara(q, mat, n=fc - cen)

    def caja(s, mn, mx, mat, skip=()):
        x0, y0, z0 = mn; x1, y1, z1 = mx
        s.caja8([(x1 if i & 1 else x0, y1 if i & 2 else y0, z1 if i & 4 else z0) for i in range(8)], mat, skip)

    def caja_or(s, cen, tam, ry, mat, rx=0.0, rz=0.0, skip=()):
        """Caja orientada: centro, tamano (x,y,z), giros en grados (yaw ry, inclinaciones rx, rz)."""
        R = rot(rx, ry, rz); h = np.asarray(tam, float) / 2
        c = [np.asarray(cen, float) + R @ (h * np.array([1 if i & 1 else -1, 1 if i & 2 else -1, 1 if i & 4 else -1])) for i in range(8)]
        s.caja8(c, mat, skip)

    def prisma(s, cx, cz, y0, y1, r0, r1, lados, mat, tapas=(True, True), giro=0.0, liso=True):
        """Prisma/tronco de cono de 'lados' caras (columnas, basas, capiteles)."""
        a = [giro + 2 * math.pi * i / lados for i in range(lados)]
        b0 = [np.array([cx + r0 * math.cos(t), y0, cz + r0 * math.sin(t)]) for t in a]
        b1 = [np.array([cx + r1 * math.cos(t), y1, cz + r1 * math.sin(t)]) for t in a]
        dr = (r0 - r1) / max(y1 - y0, 1e-6)
        for i in range(lados):
            j = (i + 1) % lados
            ni = np.array([math.cos(a[i]), dr, math.sin(a[i])]); nj = np.array([math.cos(a[j]), dr, math.sin(a[j])])
            nm = nrm(ni + nj)
            rm = (r0 + r1) / 2; ui, uj = rm * (a[i] - giro) / P, rm * (a[i] - giro + 2 * math.pi / lados) / P
            uvs = [(ui, y0 / P), (ui, y1 / P), (uj, y1 / P), (uj, y0 / P)]
            s.cara([b0[i], b1[i], b1[j], b0[j]], mat, n=nm, vns=[ni, ni, nj, nj] if liso else None, uvs=uvs)
        if tapas[0] and r0 > 0: s.cara(b0, mat, n=(0, -1, 0))
        if tapas[1] and r1 > 0: s.cara(b1, mat, n=(0, 1, 0))

    def barrido(s, pts, outs, w, h, mat, off=0.0, tapas=True, bisel=0.0):
        """Moldura de seccion rectangular a lo largo de una polilinea.
        outs[i]: direccion 'hacia fuera' de la superficie en la que se apoya (la moldura sobresale h).
        off: hunde la moldura dentro de la superficie (para que no queden rendijas).
        bisel: chaflan de las dos aristas vistas; varia a lo largo (piedra gastada, no corte de maquina)."""
        pts = [np.asarray(p, float) for p in pts]; n = len(pts)
        if n < 2: return
        secs = []
        for i in range(n):
            t = nrm(pts[min(i + 1, n - 1)] - pts[max(i - 1, 0)])
            o = nrm(outs[i]); sd = nrm(np.cross(t, o)); o = nrm(np.cross(sd, t))
            base = pts[i] - o * off; H_ = h + off
            if bisel > 0:
                # desgaste estable: depende de la posicion, no del orden de generacion
                g = bisel * (0.55 + 0.9 * (0.5 + 0.5 * math.sin(pts[i][0] * 7.1 + pts[i][1] * 5.3 + pts[i][2] * 3.7)))
                g = min(g, w * 0.35, H_ * 0.45)
                perfil = [(w / 2, 0), (-w / 2, 0), (-w / 2, H_ - g), (-w / 2 + g, H_), (w / 2 - g, H_), (w / 2, H_ - g)]
            else:
                perfil = [(w / 2, 0), (-w / 2, 0), (-w / 2, H_), (w / 2, H_)]
            secs.append(tuple(base + sd * a_ + o * b_ for a_, b_ in perfil) + (sd, o))
        K = len(secs[0]) - 2
        for i in range(n - 1):
            a = secs[i]; b = secs[i + 1]
            for k in range(K):
                p0, p1 = a[k], a[(k + 1) % K]; q0, q1 = b[k], b[(k + 1) % K]
                ca = sum(a[:K]) / K; cb = sum(b[:K]) / K
                fc = (p0 + p1 + q0 + q1) / 4; dn = fc - (ca + cb) / 2
                s.cara([p0, p1, q1, q0], mat, n=dn)
        if tapas:
            for sec, t in ((secs[0], pts[0] - pts[1]), (secs[-1], pts[-1] - pts[-2])):
                s.cara(list(sec[:K]), mat, n=t)

    def insertar(s, malla, pos, ry=0.0, esc=1.0, mat='Roca', rx=0.0, rz=0.0):
        """Copia una malla cargada con cargar_obj (rocas, sillares) girada, escalada (uniforme) y movida."""
        R = rot(rx, ry, rz); p0 = np.asarray(pos, float)
        V, UV, NV = malla['v'], malla['vt'], malla['vn']
        for f in malla['f']:
            pts = [R @ (V[i] * esc) + p0 for i, _, _ in f]
            vns = [R @ NV[k] for _, _, k in f]
            s.cara(pts, mat, n=sum(vns), vns=vns, uvs=[tuple(UV[j]) for _, j, _ in f])

    def unir(s, o):
        off = len(s.v)
        s.v += o.v; s.vt += o.vt; s.vn += o.vn
        for k, fs in o.groups.items():
            s.groups.setdefault(k, []).extend([[i + off for i in f] for f in fs])

    def ntris(s): return sum(len(f) - 2 for fs in s.groups.values() for f in fs)

    def filtrar(s, mats):
        """Copia solo con las caras de esos materiales (vertices reindexados)."""
        o = M(); mapa = {}
        for mat, fs in s.groups.items():
            if mat not in mats: continue
            for f in fs:
                idx = []
                for i in f:
                    if i not in mapa:
                        o.v.append(s.v[i - 1]); o.vt.append(s.vt[i - 1]); o.vn.append(s.vn[i - 1]); mapa[i] = len(o.v)
                    idx.append(mapa[i])
                o.groups.setdefault(mat, []).append(idx)
        return o

    def partir(s, celda):
        """Trocea la malla en una rejilla de celda x celda m en planta (por el centro de cada cara).
        Cada trozo es otro M: Unity descarta los que quedan fuera de la camara y de cada cara de las sombras de las luces."""
        trozos = {}
        for mat, fs in s.groups.items():
            for f in fs:
                c = sum(np.asarray(s.v[i - 1], float) for i in f) / len(f)
                t, mapa = trozos.setdefault((math.floor(c[0] / celda), math.floor(c[2] / celda)), (M(), {}))
                idx = []
                for i in f:
                    if i not in mapa:
                        t.v.append(s.v[i - 1]); t.vt.append(s.vt[i - 1]); t.vn.append(s.vn[i - 1]); mapa[i] = len(t.v)
                    idx.append(mapa[i])
                t.groups.setdefault(mat, []).append(idx)
        return [t for _, (t, _) in sorted(trozos.items())]

    def separar_solapes(s, paso=0.0025):
        """Caras en el mismo plano, mirando al mismo lado y que se pisan (imposta sobre pilastra, marco sobre muro,
        tramos de muro que se cruzan en las esquinas...): en Unity parpadean y al moverse se ve la de debajo.
        La que se hizo despues (los detalles se ponen encima) se adelanta unos milimetros por cada una que pisa.
        Devuelve cuantas caras se han movido."""
        return separar_solapes([s], paso)

    def _sin_uso(s, paso=0.0025):
        caras = [(mat, f) for mat, fs in s.groups.items() for f in fs]
        grupos = {}
        for k, (mat, f) in enumerate(caras):
            P = np.array([s.v[i - 1] for i in f]); N = np.zeros(3)
            for i in range(len(P)): N += np.cross(P[i], P[(i + 1) % len(P)])
            ln = np.linalg.norm(N)
            if ln < 1e-9: continue
            n = N / ln; d = float(n @ P[0])
            grupos.setdefault((tuple(np.round(n, 2)), round(d / 0.004)), []).append((k, P, n))
        movidas = 0
        for lista in grupos.values():
            if len(lista) < 2: continue
            n = lista[0][2]; u = np.cross(n, [0, 1, 0] if abs(n[1]) < 0.9 else [1, 0, 0]); u /= np.linalg.norm(u); w = np.cross(n, u)
            planas = []
            for k, P, _ in lista:
                Q = np.stack([P @ u, P @ w], 1); c = Q.mean(0)
                Q = c + (Q - c) * np.maximum(0, 1 - 0.015 / np.maximum(np.linalg.norm(Q - c, axis=1), 1e-6))[:, None]   # 1,5 cm hacia dentro: tocarse por un borde no cuenta
                planas.append((k, Q, Q.min(0), Q.max(0)))
            planas.sort(key=lambda e: e[0])
            for j in range(1, len(planas)):
                kj, Qj, mnj, mxj = planas[j]; pisa = 0
                for i in range(j):
                    ki, Qi, mni, mxi = planas[i]
                    if (mnj > mxi).any() or (mni > mxj).any(): continue
                    if _poligonos_se_pisan(Qi, Qj): pisa += 1
                if pisa:
                    for idx in caras[kj][1]: s.v[idx - 1] = np.asarray(s.v[idx - 1]) + n * paso * pisa
                    movidas += 1
        return movidas

    def save(s, path):
        name = os.path.basename(path)[:-4]
        s.separar_solapes()
        with open(path, 'w', newline='\n') as o:
            o.write(f'# {name} - generado por Herramientas, unidades en metros\nmtllib Kit.mtl\n')
            for p in s.v: o.write(f'v {-p[0]:.4f} {p[1]:.4f} {p[2]:.4f}\n')
            for t in s.vt: o.write(f'vt {t[0]:.4f} {t[1]:.4f}\n')
            for n in s.vn: o.write(f'vn {-n[0]:.4f} {n[1]:.4f} {n[2]:.4f}\n')
            o.write(f'g {name}\n')
            for mat, faces in s.groups.items():
                o.write(f'usemtl {mat}\n')
                for f in faces:
                    f = f[::-1]
                    for i in range(1, len(f) - 1):
                        o.write('f ' + ' '.join(f'{k}/{k}/{k}' for k in (f[0], f[i], f[i + 1])) + '\n')

def separar_solapes(mallas, paso=0.0025):
    """Como M.separar_solapes pero entre varias mallas a la vez (sala, pasillos y salas vecinas: las juntas de las
    esquinas). Las caras de las mallas que van despues en la lista, y dentro de cada una las hechas despues, quedan
    por encima."""
    caras = [(mm, f) for mm in mallas for fs in mm.groups.values() for f in fs]
    grupos = {}
    for k, (mm, f) in enumerate(caras):
        P = np.array([mm.v[i - 1] for i in f]); N = np.zeros(3)
        for i in range(len(P)): N += np.cross(P[i], P[(i + 1) % len(P)])
        ln = np.linalg.norm(N)
        if ln < 1e-9: continue
        n = N / ln; d = float(n @ P[0])
        grupos.setdefault((tuple(np.round(n, 2)), round(d / 0.004)), []).append((k, P, n))
    movidas = 0
    for lista in grupos.values():
        if len(lista) < 2: continue
        n = lista[0][2]; u = np.cross(n, [0, 1, 0] if abs(n[1]) < 0.9 else [1, 0, 0]); u /= np.linalg.norm(u); w = np.cross(n, u)
        planas = []
        for k, P, _ in lista:
            Q = np.stack([P @ u, P @ w], 1); c = Q.mean(0)
            Q = c + (Q - c) * np.maximum(0, 1 - 0.015 / np.maximum(np.linalg.norm(Q - c, axis=1), 1e-6))[:, None]
            planas.append((k, Q, Q.min(0), Q.max(0)))
        planas.sort(key=lambda e: e[0])
        for j in range(1, len(planas)):
            kj, Qj, mnj, mxj = planas[j]; pisa = 0
            for i in range(j):
                ki, Qi, mni, mxi = planas[i]
                if (mnj > mxi).any() or (mni > mxj).any(): continue
                if _poligonos_se_pisan(Qi, Qj): pisa += 1
            if pisa:
                mm, f = caras[kj]
                for idx in f: mm.v[idx - 1] = np.asarray(mm.v[idx - 1]) + n * paso * min(pisa, 4)
                movidas += 1
    return movidas

def _poligonos_se_pisan(A, B):
    """Dos poligonos convexos 2D se solapan (eje separador)."""
    for P in (A, B):
        for i in range(len(P)):
            e = P[(i + 1) % len(P)] - P[i]; ax = np.array([-e[1], e[0]])
            a, b = A @ ax, B @ ax
            if a.max() <= b.min() + 1e-9 or b.max() <= a.min() + 1e-9: return False
    return True

def cargar_obj(path):
    """Lee un OBJ exportado por Blender (Y arriba) y lo pasa a coordenadas de Unity (X negada).
    Devuelve v, vt, vn (arrays) y f (lista de caras con indices (v, vt, vn) desde 0), mas alto y radio en planta."""
    V, T_, N_, F = [], [], [], []
    for linea in open(path):
        p = linea.split()
        if not p: continue
        if p[0] == 'v': V.append((-float(p[1]), float(p[2]), float(p[3])))
        elif p[0] == 'vt': T_.append((float(p[1]), float(p[2])))
        elif p[0] == 'vn': N_.append((-float(p[1]), float(p[2]), float(p[3])))
        elif p[0] == 'f':
            F.append([tuple(int(x) - 1 for x in q.split('/')) for q in p[1:]])
    V = np.array(V); return dict(v=V, vt=np.array(T_), vn=np.array(N_), f=F, alto=float(V[:, 1].max()),
                                  radio=float(np.max(np.hypot(V[:, 0], V[:, 2]))))

def rot(rx, ry, rz=0.0):
    """Matriz de giro con el orden de Unity (Z, luego X, luego Y)."""
    a, b, c = (math.radians(v) for v in (rx, ry, rz))
    Rx = np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])
    Ry = np.array([[math.cos(b), 0, math.sin(b)], [0, 1, 0], [-math.sin(b), 0, math.cos(b)]])
    Rz = np.array([[math.cos(c), -math.sin(c), 0], [math.sin(c), math.cos(c), 0], [0, 0, 1]])
    return Ry @ Rx @ Rz

# ---------- perfiles de arco
# Todos los arcos de la sala son de medio punto (redondos): los apuntados daban un aire de puntas por todas partes.
MEDIO_PUNTO = True

def arco(d, a, R):
    """Altura sobre el arranque de un arco (apuntado si R>a, de medio punto si R==a) a distancia d del eje."""
    if MEDIO_PUNTO: R = a
    d = min(abs(d), a)
    return math.sqrt(max(R * R - (d + R - a) ** 2, 0.0))

def arco_der(d, a, R):
    """Derivada de la altura respecto a d (d>=0)."""
    d = min(abs(d), a - 1e-4); y = arco(d, a, R)
    return -(d + R - a) / max(y, 0.05)

# ---------- muro con huecos
SUCIEDAD = None   # malla donde los muros dejan su franja de suciedad y humedad (la pone salas.Zona)
# La franja de mugre era un plano transparente de 1,1 m pegado al muro: tapaba el relieve de la sillería, se veía como
# un panel más oscuro con bordes rectos y doble oscuro donde dos tramos se solapaban. Desactivada (el hollín sigue).
FRANJA_SUCIEDAD = False
# marco de piedra comun en todos los huecos de paso (Muro.marco); hueco(..., marco=False) lo quita en arcadas
MARCOS = True

class Muro:
    """Muro recto. A->B es la linea de la cara interior; 'dentro' es la normal hacia la sala.
    Huecos: dict(u=centro, w=ancho, yb=alfeizar (relativo a y0), ys=arranque, R=radio del arco
    (None = dintel recto en ys), tipo='paso'|'nicho'|'ventana', fondo=profundidad del nicho)."""
    def __init__(s, A, B, dentro, y0, y1, T=0.6):
        s.A = np.array([A[0], 0, A[1]], float); s.B = np.array([B[0], 0, B[1]], float)
        s.L = float(np.linalg.norm(s.B - s.A)); s.dir = (s.B - s.A) / s.L
        s.din = nrm(np.array([dentro[0], 0, dentro[1]])); s.y0 = y0; s.y1 = y1; s.T = T
        s.huecos = []
    def p(s, u, y, d=0.0):
        """Punto en coordenadas del muro: u a lo largo, y altura absoluta, d hacia fuera (0 = cara interior)."""
        return s.A + s.dir * u + np.array([0, y, 0]) - s.din * d
    def hueco(s, **k):
        k.setdefault('yb', 0.0); k.setdefault('tipo', 'paso'); k.setdefault('R', k['w'] / 2)
        s.huecos.append(k); return k
    def tope(s, h, u):
        """Altura absoluta del borde superior del hueco en u."""
        a = h['w'] / 2
        if h['R'] is None: return s.y0 + h['ys']
        return s.y0 + h['ys'] + arco(u - h['u'], a, h['R'])
    def muestras(s, h, n=14):
        a = h['w'] / 2
        if h['R'] is None: return [h['u'] - a, h['u'] + a]
        return [h['u'] - a + 2 * a * i / n for i in range(n + 1)]
    def suciedad(s, m, alto=1.1, sep=0.012):
        """Franja de mugre y humedad que sube desde el suelo por la cara interior (transparente, sin colision).
        Se corta en los huecos; UV: u a lo largo (periodo 2.5 m), v de 0 (suelo) a 1 (arriba)."""
        for a, b in s.tramos_libres(s.y0, s.y0 + alto):
            n = max(1, int(math.ceil((b - a) / 2.5)))
            for i in range(n):
                u0 = a + (b - a) * i / n; u1 = a + (b - a) * (i + 1) / n
                m.cara([s.p(u0, s.y0, -sep), s.p(u0, s.y0 + alto, -sep), s.p(u1, s.y0 + alto, -sep), s.p(u1, s.y0, -sep)], 'Suciedad', n=s.din,
                       uvs=[(u0 / 2.5, 0), (u0 / 2.5, 1), (u1 / 2.5, 1), (u1 / 2.5, 0)])
    def construir(s, m, mat='Piedra', mat_vidrio='VidrioLuna'):
        if SUCIEDAD is not None and FRANJA_SUCIEDAD: s.suciedad(SUCIEDAD)
        us = {0.0, s.L}
        for h in s.huecos: us.update(s.muestras(h))
        us = sorted(u for u in us if -1e-6 <= u <= s.L + 1e-6)
        def hueco_en(u):
            for h in s.huecos:
                if h['u'] - h['w'] / 2 - 1e-6 <= u <= h['u'] + h['w'] / 2 + 1e-6: return h
        for cara_d, nsign in ((0.0, 1), (s.T, -1)):
            for u0, u1 in zip(us[:-1], us[1:]):
                um = (u0 + u1) / 2; h = hueco_en(um)
                if h is None or (cara_d > 0 and h['tipo'] == 'nicho'):
                    m.cara([s.p(u0, s.y0, cara_d), s.p(u0, s.y1, cara_d), s.p(u1, s.y1, cara_d), s.p(u1, s.y0, cara_d)], mat, n=s.din * nsign)
                    continue
                yb = s.y0 + h['yb']
                if yb > s.y0 + 1e-6:
                    m.cara([s.p(u0, s.y0, cara_d), s.p(u0, yb, cara_d), s.p(u1, yb, cara_d), s.p(u1, s.y0, cara_d)], mat, n=s.din * nsign)
                t0, t1 = s.tope(h, u0), s.tope(h, u1)
                if t0 < s.y1 or t1 < s.y1:
                    m.cara([s.p(u0, t0, cara_d), s.p(u0, s.y1, cara_d), s.p(u1, s.y1, cara_d), s.p(u1, t1, cara_d)], mat, n=s.din * nsign)
        # derrame de los huecos
        for h in s.huecos:
            prof = h.get('fondo', 0.45) if h['tipo'] == 'nicho' else s.T
            a = h['w'] / 2; ul, ur = h['u'] - a, h['u'] + a
            yb = s.y0 + h['yb']; ys = s.y0 + h['ys']
            m.cara([s.p(ul, yb, 0), s.p(ul, ys, 0), s.p(ul, ys, prof), s.p(ul, yb, prof)], mat, n=s.dir)
            m.cara([s.p(ur, yb, 0), s.p(ur, ys, 0), s.p(ur, ys, prof), s.p(ur, yb, prof)], mat, n=-s.dir)
            if h['yb'] > 1e-6:
                m.cara([s.p(ul, yb, 0), s.p(ur, yb, 0), s.p(ur, yb, prof), s.p(ul, yb, prof)], mat, n=(0, 1, 0))
            sm = s.muestras(h)
            for u0, u1 in zip(sm[:-1], sm[1:]):
                um = (u0 + u1) / 2
                if h['R'] is None: dn = np.array([0, -1.0, 0])
                else:
                    dd = um - h['u']; g = arco_der(abs(dd), a, h['R']) * (1 if dd >= 0 else -1)
                    dn = nrm(np.array([0, -1.0, 0]) + s.dir * g)  # hacia el centro del hueco y abajo
                m.cara([s.p(u0, s.tope(h, u0), 0), s.p(u1, s.tope(h, u1), 0), s.p(u1, s.tope(h, u1), prof), s.p(u0, s.tope(h, u0), prof)], mat, n=dn)
            if h['tipo'] == 'nicho':
                mat_f = h.get('mat_fondo', mat)
                pts = [s.p(u, s.tope(h, u), prof) for u in sm] + [s.p(ur, yb, prof), s.p(ul, yb, prof)]
                # fondo del nicho: abanico desde el centro inferior (poligono no convexo -> en tiras)
                for u0, u1 in zip(sm[:-1], sm[1:]):
                    m.cara([s.p(u0, yb, prof), s.p(u0, s.tope(h, u0), prof), s.p(u1, s.tope(h, u1), prof), s.p(u1, yb, prof)], mat_f, n=s.din)
            if h['tipo'] == 'ventana':
                dv = s.T * 0.55
                for u0, u1 in zip(sm[:-1], sm[1:]):
                    m.cara([s.p(u0, yb, dv), s.p(u0, s.tope(h, u0), dv), s.p(u1, s.tope(h, u1), dv), s.p(u1, yb, dv)], mat_vidrio, n=s.din)
                # parteluz y tracerias sencillas
                s.caja(m, h['u'] - 0.06, h['u'] + 0.06, yb, s.tope(h, h['u']), 0.15, dv + 0.08, mat)
                s.caja(m, ul, ur, ys - 0.06, ys + 0.06, 0.15, dv + 0.08, mat)
        if MARCOS:
            for h in s.huecos:
                if h['tipo'] == 'paso' and h.get('marco', True): s.marco(m, h)
        # tapa superior y extremos
        m.cara([s.p(0, s.y1, 0), s.p(s.L, s.y1, 0), s.p(s.L, s.y1, s.T), s.p(0, s.y1, s.T)], mat, n=(0, 1, 0))
        for u, sg in ((0, -1), (s.L, 1)):
            m.cara([s.p(u, s.y0, 0), s.p(u, s.y1, 0), s.p(u, s.y1, s.T), s.p(u, s.y0, s.T)], mat, n=s.dir * sg)
    def marco(s, m, h, mat='Sillar', ancho=0.3, vuelo=0.14):
        """Marco de puerta comun a todas las uniones entre zonas (como los kits modulares de Skyrim): jambas de sillar,
        impostas y rosca del arco (o dintel). Va en la cara interior y tapa la junta con el pasillo."""
        a = h['w'] / 2; ul, ur = h['u'] - a, h['u'] + a; yb = s.y0 + h['yb']; ys = s.y0 + h['ys']
        for u0, u1 in ((ul - ancho, ul), (ur, ur + ancho)):
            s.caja(m, u0, u1, yb, ys, -vuelo, 0.02, mat)                                   # jambas
        for u0, u1 in ((ul - ancho - 0.06, ul + 0.04), (ur - 0.04, ur + ancho + 0.06)):
            s.caja(m, u0, u1, ys - 0.18, ys, -vuelo - 0.05, 0.02, mat)                     # impostas
        if h['R'] is None:
            s.caja(m, ul - ancho, ur + ancho, ys, ys + 0.34, -vuelo, 0.02, mat)              # dintel
        else:
            ra = a + ancho / 2; Rr = h['R'] + ancho / 2
            pts = [s.p(h['u'] - ra + 2 * ra * i / 20, ys + arco(-ra + 2 * ra * i / 20, ra, Rr), 0) for i in range(21)]
            m.barrido(pts, [s.din] * len(pts), ancho, vuelo, mat, off=0.02, bisel=0.03)    # rosca
            s.caja(m, h['u'] - 0.2, h['u'] + 0.2, ys + arco(0, a, h['R']) - 0.05, ys + arco(0, a, h['R']) + ancho + 0.05, -vuelo - 0.04, 0.02, mat)   # clave
        # sin umbral: la losa elevada se veia como una tira de otra piedra en cada union (Ivan, dic. 2026)
    def caja(s, m, u0, u1, ya, yb, d0, d1, mat):
        """Caja alineada con el muro (u, y absoluta, d: negativo = sobresale hacia la sala)."""
        m.caja8([s.p(u1 if i & 1 else u0, yb if i & 2 else ya, d1 if i & 4 else d0) for i in range(8)], mat)
    def tramos_libres(s, y_a, y_b, margen=0.05):
        """Intervalos de u donde ningun hueco corta la franja de alturas [y_a, y_b] (absolutas)."""
        cortes = []
        for h in s.huecos:
            top = s.y0 + h['ys'] + (h['w'] / 2 if h['R'] is None else arco(0, h['w'] / 2, h['R']))
            if s.y0 + h['yb'] < y_b and top > y_a: cortes.append((h['u'] - h['w'] / 2 - margen, h['u'] + h['w'] / 2 + margen))
        cortes.sort(); out = []; u = 0.0
        for a, b in cortes:
            if a > u: out.append((u, a))
            u = max(u, b)
        if u < s.L: out.append((u, s.L))
        return [(a, b) for a, b in out if b - a > 0.05]
    def moldura(s, m, y, alto, vuelo, mat='Piedra', ini=0.0, fin=None):
        """Imposta/cornisa/zocalo horizontal que se interrumpe en los huecos."""
        for a, b in s.tramos_libres(y, y + alto):
            a = max(a, ini); b = min(b, s.L if fin is None else fin)
            if b - a > 0.05: s.caja(m, a, b, y, y + alto, -vuelo, 0.02, mat)
    def arco_ciego(s, m, uc, w, yb, ys, R=None, ancho=0.16, vuelo=0.1, mat='Piedra'):
        """Arcada ciega: dos pilastrillas y la rosca del arco en relieve sobre la cara interior."""
        a = w / 2; R = R or a * 1.5
        y0 = s.y0 + yb; y1 = s.y0 + ys
        for u in (uc - a, uc + a):
            s.caja(m, u - ancho / 2, u + ancho / 2, y0, y1, -vuelo, 0.02, mat)
            s.caja(m, u - ancho, u + ancho, y1 - 0.12, y1, -vuelo - 0.04, 0.02, mat)   # capitelillo
        pts = [s.p(uc - a + 2 * a * i / 16, y1 + arco(-a + 2 * a * i / 16, a, R), 0) for i in range(17)]
        m.barrido(pts, [s.din] * len(pts), ancho, vuelo, mat, off=0.02, bisel=0.025)

# ---------- suelos y bovedas
def suelo_rect(m, x0, x1, z0, z1, y, mat='Losa', grosor=0.3):
    m.caja((x0, y - grosor, z0), (x1, y, z1), mat, skip=('-y',))

def perfil_n(t, Rn=1.5):
    """Perfil de arco normalizado: t=0 en la clave (vale 1), t=1 en el arranque (vale 0)."""
    return arco(t, 1.0, Rn) / arco(0, 1.0, Rn)

def perfil_n_der(t, Rn=1.5):
    return arco_der(t, 1.0, Rn) / arco(0, 1.0, Rn)

def boveda_cruceria(m, xs, zs, ys, alzado, Rn=1.5, n=10, mat='Boveda', nervio='Sillar', huecos=(), clave=True,
                    ancho_nervio=0.28, ancho_fajon=0.42):
    """Bovedas de cruceria sobre una rejilla de pilares: xs, zs = lineas de apoyo (crecientes).
    Todos los arcos de la sala suben lo mismo (alzado), como en el gotico: los de luz corta
    son mas apuntados. Asi las aristas caen en las diagonales y los tramos encajan sin huecos.
    huecos: funciones f(x,z)->True para quitar plementeria (boveda derrumbada)."""
    def h1(c, a, v): return ys + alzado * perfil_n(min(abs(v - c) / a, 1), Rn)
    def g1(c, a, v):
        t = min(abs(v - c) / a, 1 - 1e-4)
        return alzado * perfil_n_der(t, Rn) / a * (1 if v >= c else -1)
    info = []
    for i in range(len(xs) - 1):
        for j in range(len(zs) - 1):
            x0, x1, z0, z1 = xs[i], xs[i + 1], zs[j], zs[j + 1]
            cx, cz = (x0 + x1) / 2, (z0 + z1) / 2; ax, az = (x1 - x0) / 2, (z1 - z0) / 2
            C = np.array([cx, 0, cz])
            corners = [np.array([x0, 0, z0]), np.array([x1, 0, z0]), np.array([x1, 0, z1]), np.array([x0, 0, z1])]
            for k in range(4):
                A, B = corners[k], corners[(k + 1) % 4]
                usa_x = abs(A[2] - B[2]) < 1e-9   # borde paralelo a x -> manda el arco sobre la luz en x
                def H(p, usa_x=usa_x): return h1(cx, ax, p[0]) if usa_x else h1(cz, az, p[2])
                def N(p, usa_x=usa_x):
                    return nrm(np.array([g1(cx, ax, p[0]), -1.0, 0])) if usa_x else nrm(np.array([0, -1.0, g1(cz, az, p[2])]))
                def pt(ui, vi, A=A, B=B, H=H):
                    q = (A + (B - A) * ui) * (1 - vi) + C * vi
                    return np.array([q[0], H(q), q[2]])
                for a in range(n):
                    for b in range(n):
                        v0, v1 = a / n, (a + 1) / n; u0, u1 = b / n, (b + 1) / n
                        quad = [pt(u0, v0), pt(u1, v0), pt(u1, v1), pt(u0, v1)]
                        cen = sum(quad) / 4
                        if any(f(cen[0], cen[2]) for f in huecos): continue
                        m.cara(quad, mat, n=(0, -1, 0), vns=[N(q) for q in quad], uvn=(0, -1, 0))
            # nervios diagonales
            for Cn in corners:
                pts = []; outs = []
                for t in np.linspace(0, 1, 13):
                    q = Cn * (1 - t) + C * t
                    pts.append(np.array([q[0], h1(cx, ax, q[0]), q[2]]))
                    na = nrm(np.array([g1(cx, ax, q[0]), -1.0, 0])); nb = nrm(np.array([0, -1.0, g1(cz, az, q[2])]))
                    outs.append(nrm(na + nb))
                if any(f(p[0], p[2]) for p in pts[4:] for f in huecos): pts = pts[:4]; outs = outs[:4]
                m.barrido(pts, outs, ancho_nervio, 0.22, nervio, off=0.05, bisel=0.045)
            yc = ys + alzado
            if clave and not any(f(cx, cz) for f in huecos):
                m.prisma(cx, cz, yc - 0.32, yc + 0.05, 0.38, 0.42, 8, nervio)
                m.prisma(cx, cz, yc - 0.5, yc - 0.32, 0.12, 0.3, 8, nervio)
            info.append(dict(x0=x0, x1=x1, z0=z0, z1=z1, yc=yc))
    # arcos fajones (interiores) y formeros (junto a los muros)
    def rosca(pts, outs, borde, desp):
        pts = [p + desp for p in pts]
        m.barrido(pts, outs, 0.24 if borde else ancho_fajon, 0.2 if borde else 0.26, nervio, off=0.05, bisel=0.05)
    for i, x in enumerate(xs):
        borde = i in (0, len(xs) - 1)
        for j in range(len(zs) - 1):
            z0, z1 = zs[j], zs[j + 1]; cz, az = (z0 + z1) / 2, (z1 - z0) / 2
            Z = np.linspace(z0, z1, 17)
            pts = [np.array([x, h1(cz, az, z), z]) for z in Z]
            outs = [nrm(np.array([0, -1.0, g1(cz, az, z)])) for z in Z]
            if any(f(x, z) for z in Z[4:13] for f in huecos): continue
            rosca(pts, outs, borde, np.array([(0.12 if i == 0 else -0.12) if borde else 0, 0, 0]))
    for j, z in enumerate(zs):
        borde = j in (0, len(zs) - 1)
        for i in range(len(xs) - 1):
            x0, x1 = xs[i], xs[i + 1]; cx, ax = (x0 + x1) / 2, (x1 - x0) / 2
            X = np.linspace(x0, x1, 17)
            pts = [np.array([x, h1(cx, ax, x), z]) for x in X]
            outs = [nrm(np.array([g1(cx, ax, x), -1.0, 0])) for x in X]
            if any(f(x, z) for x in X[4:13] for f in huecos): continue
            rosca(pts, outs, borde, np.array([0, 0, (0.12 if j == 0 else -0.12) if borde else 0]))
    return info

def altura_boveda(xs, zs, ys, alzado, x, z, Rn=1.5):
    """Altura del intrados de la boveda de cruceria en (x,z) (para comprobar que los huecos caben)."""
    import bisect
    i = min(max(bisect.bisect_right(xs, x) - 1, 0), len(xs) - 2); j = min(max(bisect.bisect_right(zs, z) - 1, 0), len(zs) - 2)
    cx, ax = (xs[i] + xs[i + 1]) / 2, (xs[i + 1] - xs[i]) / 2; cz, az = (zs[j] + zs[j + 1]) / 2, (zs[j + 1] - zs[j]) / 2
    return ys + alzado * max(perfil_n(min(abs(x - cx) / ax, 1), Rn), perfil_n(min(abs(z - cz) / az, 1), Rn))

def boveda_canon(m, A, B, ancho, y_suelo, ys, R=None, nt=24, ns=16, mat='Piedra', fajon_cada=None, mat_fajon=None, fajon_ancho=0.4, fajones=None):
    """Boveda de canon a lo largo de A->B (puntos xz). y_suelo(t) da la cota del suelo a lo largo (t en metros).
    R=None -> medio punto. El intrados mira hacia abajo/dentro."""
    A = np.array([A[0], 0, A[1]], float); B = np.array([B[0], 0, B[1]], float)
    L = np.linalg.norm(B - A); d = (B - A) / L; s = np.array([d[2], 0, -d[0]])
    a = ancho / 2; R = R or a
    def P(t, u):   # u en [-a, a]
        return A + d * t + s * u + np.array([0, y_suelo(t) + ys + arco(u, a, R), 0])
    def Nn(t, u):
        g = arco_der(abs(u), a, R) * (1 if u >= 0 else -1)
        return nrm(np.array([0, -1.0, 0]) + s * g)
    # longitud de arco para la UV
    us = np.linspace(-a, a, ns + 1)
    arc = [0.0]
    for u0, u1 in zip(us[:-1], us[1:]):
        arc.append(arc[-1] + math.hypot(u1 - u0, arco(u1, a, R) - arco(u0, a, R)))
    ts = np.linspace(0, L, nt + 1)
    for t0, t1 in zip(ts[:-1], ts[1:]):
        for k in range(ns):
            u0, u1 = us[k], us[k + 1]
            q = [P(t0, u0), P(t1, u0), P(t1, u1), P(t0, u1)]
            uvs = [(t0 / 2.0, arc[k] / 2.0), (t1 / 2.0, arc[k] / 2.0), (t1 / 2.0, arc[k + 1] / 2.0), (t0 / 2.0, arc[k + 1] / 2.0)]
            m.cara(q, mat, n=Nn((t0 + t1) / 2, (u0 + u1) / 2) * 1, vns=[Nn(t0, u0), Nn(t1, u0), Nn(t1, u1), Nn(t0, u1)], uvs=uvs)
    if fajon_cada or fajones:
        if fajones is None:
            nf = max(1, int(L // fajon_cada)); fajones = [L * i / (nf + 1) for i in range(1, nf + 1)]
        for t in fajones:
            pts = [P(t, u) for u in np.linspace(-a, a, 17)]; outs = [Nn(t, u) for u in np.linspace(-a, a, 17)]
            m.barrido(pts, outs, fajon_ancho, 0.2, mat_fajon or mat, off=0.04, bisel=0.05)
    return L


def columna_haz(m, cx, cz, y0, ys, r=0.5, mat='Sillar'):
    """Pilar gotico: nucleo octogonal + cuatro baquetones, basa y capitel."""
    m.prisma(cx, cz, y0, y0 + 0.35, r + 0.55, r + 0.55, 8, mat, giro=math.pi / 8, liso=False)          # plinto ancho
    m.prisma(cx, cz, y0 + 0.35, y0 + 0.45, r + 0.55, r + 0.42, 8, mat, giro=math.pi / 8, liso=False)
    m.prisma(cx, cz, y0 + 0.45, y0 + 0.7, r + 0.36, r + 0.24, 8, mat, giro=math.pi / 8, liso=False)
    m.prisma(cx, cz, y0 + 0.7, ys - 0.55, r, r, 8, mat, tapas=(False, False), giro=math.pi / 8, liso=False)
    for k in range(8):
        t = math.pi / 4 * k; rr = r * 0.98; rs = 0.2 if k % 2 == 0 else 0.12
        m.prisma(cx + rr * math.cos(t), cz + rr * math.sin(t), y0 + 0.7, ys - 0.55, rs, rs, 10, mat, tapas=(False, False))
    m.prisma(cx, cz, ys - 0.55, ys - 0.15, r + 0.15, r + 0.38, 8, mat, giro=math.pi / 8)
    m.prisma(cx, cz, ys - 0.15, ys + 0.05, r + 0.45, r + 0.45, 8, mat, giro=math.pi / 8, liso=False)

def columna_baja(m, cx, cz, y0, ys, r=0.38, mat='Piedra'):
    """Columna achaparrada de cripta: fuste cilindrico grueso y capitel cubico."""
    m.caja((cx - r - 0.2, y0, cz - r - 0.2), (cx + r + 0.2, y0 + 0.3, cz + r + 0.2), mat)
    m.prisma(cx, cz, y0 + 0.3, ys - 0.45, r, r * 0.92, 12, mat, tapas=(False, False))
    m.prisma(cx, cz, ys - 0.45, ys - 0.12, r * 0.95, r + 0.25, 4, mat, giro=math.pi / 4, liso=False)
    m.caja((cx - r - 0.32, ys - 0.12, cz - r - 0.32), (cx + r + 0.32, ys + 0.05, cz + r + 0.32), mat)

def media_columna(mu, m, u, y0, ys, r=0.2, mat='Sillar'):
    """Baqueton adosado a un muro (recoge los nervios)."""
    p = mu.p(u, 0, -r * 0.6)
    m.prisma(p[0], p[2], y0 + 0.4, ys - 0.3, r, r, 10, mat, tapas=(False, False))
    mu.caja(m, u - r - 0.12, u + r + 0.12, y0, y0 + 0.4, -r * 0.6 - r - 0.12, 0.02, mat)
    mu.caja(m, u - r - 0.14, u + r + 0.14, ys - 0.3, ys, -r * 0.6 - r - 0.16, 0.02, mat)

# ---------- metas de Unity
def guid_de(path):
    meta = path + '.meta'
    if os.path.exists(meta):
        g = re.search(r'guid: (\w+)', open(meta).read())
        if g: return g.group(1)
    return uuid.uuid4().hex

MATERIALES_KIT = {}   # nombre en el .mtl -> guid del material (lo rellena materiales.py)

def meta_obj(path, colisiones=True, sombras=True, legible=False):
    g = guid_de(path)
    ext = ''.join(f"""  - first:
      type: UnityEngine:Material
      assembly: UnityEngine.CoreModule
      name: {n}
    second: {{fileID: 2100000, guid: {mg}, type: 2}}
""" for n, mg in sorted(MATERIALES_KIT.items()))
    open(path + '.meta', 'w', newline='\n').write(f"""fileFormatVersion: 2
guid: {g}
ModelImporter:
  serializedVersion: 22200
  internalIDToNameTable: []
  externalObjects:
{ext}  materials:
    materialImportMode: 1
    materialName: 1
    materialSearch: 1
    materialLocation: 1
  animations:
    importAnimation: 0
    isReadable: {1 if legible else 0}
  meshes:
    lODScreenPercentages: []
    globalScale: 1
    meshCompression: 0
    addColliders: {1 if colisiones else 0}
    useSRGBMaterialColor: 1
    importVisibility: 0
    importBlendShapes: 0
    importCameras: 0
    importLights: 0
    swapUVChannels: 0
    generateSecondaryUV: 0
    useFileUnits: 1
    keepQuads: 0
    weldVertices: 1
    bakeAxisConversion: 0
    useFileScale: 1
  tangentSpace:
    normalSmoothAngle: 60
    normalImportMode: 0
    tangentImportMode: 3
    normalCalculationMode: 4
  importAnimation: 0
  animationType: 0
  userData:
  assetBundleName:
  assetBundleVariant:
""")
    return g

def guardar_obj(m, path, colisiones=True, legible=False):
    """legible: la malla se puede leer en tiempo de juego (Escombros.cs combina las LOD1 para su colision)."""
    os.makedirs(os.path.dirname(path), exist_ok=True)
    m.save(path); return meta_obj(path, colisiones, legible=legible)
