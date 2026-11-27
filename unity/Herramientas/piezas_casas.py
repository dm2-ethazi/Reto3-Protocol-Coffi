"""Objetos propios de cada casa (generados, sin Tripo). Pivote en el suelo y frente hacia -Z, como el kit;
los que se apoyan en un muro tienen la espalda en z = 0 (la cara del muro).
Gryffindor: armero, armaduras y tapiz rojo. Slytherin: mesas de frascos y serpientes de piedra.
Ravenclaw: esfera armilar, telescopio y mesa de pergaminos. Hufflepuff: macetas, tarros de miel y utensilios."""
import math, random, numpy as np
from geo import M, nrm, rot

def colocar(m, o, R=None, t=(0, 0, 0)):
    """Mete la malla o en m girada R y movida t (giro de vertices y normales)."""
    R = np.eye(3) if R is None else R
    o.v = [R @ np.asarray(p, float) + np.asarray(t, float) for p in o.v]
    o.vn = [R @ np.asarray(n, float) for n in o.vn]
    m.unir(o)

def eje_a(d):
    """Giro que lleva el eje Y a la direccion d (Rodrigues)."""
    d = nrm(np.asarray(d, float)); y = np.array([0.0, 1.0, 0.0]); v = np.cross(y, d); c = float(y @ d)
    if np.linalg.norm(v) < 1e-8: return np.eye(3) if c > 0 else np.diag([1.0, -1.0, -1.0])
    K = np.array([[0, -v[2], v[1]], [v[2], 0, -v[0]], [-v[1], v[0], 0]])
    return np.eye(3) + K + K @ K * (1 / (1 + c))

def tubo(m, p0, p1, r0, r1, lados, mat, tapas=(True, True)):
    p0 = np.asarray(p0, float); p1 = np.asarray(p1, float); L = float(np.linalg.norm(p1 - p0))
    o = M(); o.prisma(0, 0, 0, L, r0, r1, lados, mat, tapas=tapas)
    colocar(m, o, eje_a(p1 - p0), p0)

def anillo(m, c, normal, radio, ancho, grueso, mat, n=28):
    """Aro (banda) de radio dado alrededor de c en el plano perpendicular a normal."""
    nn = nrm(np.asarray(normal, float)); a = nrm(np.cross(nn, [0.3, 1, 0.2])); b = np.cross(nn, a)
    pts = [np.asarray(c) + radio * (math.cos(t) * a + math.sin(t) * b) for t in np.linspace(0, math.tau, n + 1)]
    outs = [nrm(p - np.asarray(c)) for p in pts]
    m.barrido(pts, outs, ancho, grueso, mat, off=grueso / 2, tapas=False)

# ---------------- Gryffindor
def espada(m, x, z, alto, giro=0.0):
    """Espada de pie, punta abajo, apoyada en el armero."""
    o = M()
    o.caja((-0.022, 0.0, -0.005), (0.022, alto * 0.74, 0.005), 'Hierro')              # hoja
    o.caja((-0.11, alto * 0.74, -0.018), (0.11, alto * 0.77, 0.018), 'Hierro')        # guarda
    o.prisma(0, 0, alto * 0.77, alto * 0.95, 0.016, 0.016, 6, 'Madera')              # puno
    o.prisma(0, 0, alto * 0.95, alto, 0.03, 0.025, 8, 'Hierro')                      # pomo
    colocar(m, o, rot(0, giro, 0), (x, 0.06, z))

def armero():
    """Armero de pared: bastidor de madera con cuatro espadas, dos lanzas y un escudo colgado."""
    m = M(); W, H, D = 1.6, 1.9, 0.38
    for x in (-W / 2, W / 2):
        m.caja((x - 0.05, 0, -D), (x + 0.05, H, -0.02), 'Madera')
    m.caja((-W / 2 - 0.05, 0, -D), (W / 2 + 0.05, 0.08, -0.02), 'Madera')            # zocalo
    m.caja((-W / 2, 1.05, -D), (W / 2, 1.11, -0.3), 'Madera')                        # travesano de apoyo
    m.caja((-W / 2, H - 0.12, -0.12), (W / 2, H - 0.04, -0.02), 'Madera')
    for k, x in enumerate((-0.55, -0.3, 0.3, 0.55)):
        espada(m, x, -D + 0.1, 1.18 + 0.05 * (k % 2), giro=8 * (k - 1.5))
    for x in (-0.05, 0.12):                                                         # lanzas
        tubo(m, (x, 0.08, -0.2), (x, 2.3, -0.12), 0.018, 0.016, 6, 'Madera')
        tubo(m, (x, 2.3, -0.12), (x, 2.55, -0.11), 0.03, 0.0, 4, 'Hierro', tapas=(True, False))
    # escudo redondo con umbo, colgado al centro y de cara a la sala
    o = M(); o.prisma(0, 0, 0, 0.07, 0.34, 0.33, 16, 'Madera'); o.prisma(0, 0, 0.07, 0.12, 0.08, 0.05, 10, 'Hierro')
    anillo(o, (0, 0.035, 0), (0, 1, 0), 0.34, 0.05, 0.02, 'Hierro')
    colocar(m, o, rot(-90, 0, 0), (0.04, 1.45, -0.03))                               # escudo de cara a la sala
    return m

def armadura(semilla=0):
    """Armadura de placas en su soporte de madera."""
    m = M(); r = random.Random(semilla)
    m.prisma(0, 0, 0, 0.08, 0.32, 0.3, 8, 'Madera', liso=False)                     # peana
    m.prisma(0, 0, 0.08, 0.95, 0.035, 0.035, 6, 'Madera')                           # poste
    for sx in (-1, 1):                                                              # grebas y quijotes
        m.prisma(sx * 0.1, 0, 0.08, 0.5, 0.06, 0.07, 10, 'Hierro')
        m.prisma(sx * 0.1, 0, 0.5, 0.95, 0.075, 0.09, 10, 'Hierro')
    m.prisma(0, 0, 0.92, 1.05, 0.2, 0.2, 12, 'Hierro')                               # faldar
    m.prisma(0, 0, 1.05, 1.42, 0.17, 0.22, 12, 'Hierro')                             # peto
    m.prisma(0, 0, 1.42, 1.5, 0.22, 0.12, 12, 'Hierro')
    for sx in (-1, 1):                                                              # hombreras y brazos
        o = M(); o.prisma(0, 0, -0.08, 0.08, 0.1, 0.12, 10, 'Hierro'); colocar(m, o, rot(0, 0, sx * 80), (sx * 0.27, 1.4, 0))
        tubo(m, (sx * 0.29, 1.36, 0), (sx * 0.33, 1.05, -0.04), 0.055, 0.05, 8, 'Hierro')
        tubo(m, (sx * 0.33, 1.05, -0.04), (sx * 0.3, 0.86, -0.16), 0.05, 0.045, 8, 'Hierro')
    m.prisma(0, 0, 1.5, 1.56, 0.06, 0.07, 8, 'Hierro')                               # gola
    m.prisma(0, 0, 1.56, 1.78, 0.12, 0.13, 12, 'Hierro')                             # yelmo
    m.prisma(0, 0, 1.78, 1.84, 0.13, 0.05, 12, 'Hierro')
    m.caja((-0.09, 1.66, -0.135), (0.09, 1.68, -0.11), 'Grieta')                     # rendija del visor
    tubo(m, (0, 1.84, 0), (0, 1.98, 0.06), 0.012, 0.004, 4, 'Terciopelo')            # penacho rojo
    return m

def tapiz(ancho=1.6, alto=2.7):
    """Tapiz rojo colgado de una barra (pivote arriba, en la cara del muro) con pliegues y flecos."""
    m = M(); N = 20
    tubo(m, (-ancho / 2 - 0.12, 0, -0.08), (ancho / 2 + 0.12, 0, -0.08), 0.022, 0.022, 8, 'Hierro')
    for x in (-ancho / 2 - 0.12, ancho / 2 + 0.12): m.prisma(x, -0.08, -0.03, 0.03, 0.035, 0.035, 8, 'Hierro')
    def z(x, y): return -0.06 - 0.03 * (0.6 + 0.4 * y / alto) * (1 + math.sin(x / ancho * math.pi * 9))
    for i in range(N):
        x0 = -ancho / 2 + ancho * i / N; x1 = x0 + ancho / N
        for j in range(6):
            y0 = -alto * j / 6; y1 = -alto * (j + 1) / 6
            pts = [(x0, y0, z(x0, -y0)), (x0, y1, z(x0, -y1)), (x1, y1, z(x1, -y1)), (x1, y0, z(x1, -y0))]
            m.cara(pts, 'Tapiz', n=(0, 0, -1), uvs=[(i / N, 1 + y0 / alto), (i / N, 1 + y1 / alto), ((i + 1) / N, 1 + y1 / alto), ((i + 1) / N, 1 + y0 / alto)])
    for i in range(N):                                                               # flecos dorados
        x = -ancho / 2 + ancho * (i + 0.5) / N
        m.caja((x - 0.012, -alto - 0.09, z(x, alto) - 0.005), (x + 0.012, -alto, z(x, alto) + 0.005), 'Laton')
    return m

# ---------------- Slytherin
def frasco(m, r, x, z, y0, pocion='Pocion'):
    h = r.uniform(0.12, 0.3); rb = r.uniform(0.04, 0.08); tipo = r.random()
    if tipo < 0.4:      # redondo de cuello largo
        m.prisma(x, z, y0, y0 + h * 0.5, rb * 0.7, rb, 10, pocion); m.prisma(x, z, y0 + h * 0.5, y0 + h * 0.6, rb, rb * 0.3, 10, pocion)
        m.prisma(x, z, y0 + h * 0.6, y0 + h, rb * 0.25, rb * 0.25, 8, pocion)
    elif tipo < 0.75:   # botella recta
        m.prisma(x, z, y0, y0 + h * 0.7, rb, rb, 8, pocion); m.prisma(x, z, y0 + h * 0.7, y0 + h * 0.85, rb, rb * 0.35, 8, pocion)
        m.prisma(x, z, y0 + h * 0.85, y0 + h, rb * 0.3, rb * 0.3, 6, pocion)
    else:               # tarro de vidrio oscuro
        m.prisma(x, z, y0, y0 + h * 0.8, rb, rb, 10, 'Cristal'); m.prisma(x, z, y0 + h * 0.8, y0 + h * 0.85, rb * 1.05, rb * 1.05, 10, 'Madera')
    m.prisma(x, z, y0 + h, y0 + h + 0.025, rb * 0.3, rb * 0.25, 6, 'Madera')         # tapon

def mesa_frascos(semilla=0):
    """Mesa baja de madera con frascos de pocion verde, un mortero y un libro."""
    m = M(); r = random.Random(semilla); W, D, H = 1.3, 0.65, 0.78
    m.caja((-W / 2, H - 0.06, -D / 2), (W / 2, H, D / 2), 'Madera')
    for sx in (-1, 1):
        for sz in (-1, 1): m.caja((sx * (W / 2 - 0.08) - 0.04, 0, sz * (D / 2 - 0.08) - 0.04), (sx * (W / 2 - 0.08) + 0.04, H - 0.06, sz * (D / 2 - 0.08) + 0.04), 'Madera')
    m.caja((-W / 2 + 0.1, 0.18, -D / 2 + 0.1), (W / 2 - 0.1, 0.22, D / 2 - 0.1), 'Madera')
    for k in range(9):
        frasco(m, r, r.uniform(-W / 2 + 0.12, W / 2 - 0.12), r.uniform(-D / 2 + 0.1, D / 2 - 0.1), H)
    for k in range(4): frasco(m, r, r.uniform(-W / 2 + 0.15, W / 2 - 0.15), r.uniform(-D / 2 + 0.15, D / 2 - 0.15), 0.22)
    m.prisma(0.42, -0.1, H, H + 0.08, 0.06, 0.08, 10, 'PiedraOscura')               # mortero
    m.caja((-0.5, H, 0.05), (-0.22, H + 0.05, 0.25), 'Terciopelo')                   # libro
    return m

def serpiente(semilla=0):
    """Serpiente de piedra enroscada sobre una peana, con la cabeza alzada hacia el frente (-Z)."""
    m = M(); r = random.Random(semilla)
    m.prisma(0, 0, 0, 0.45, 0.38, 0.34, 8, 'PiedraOscura', liso=False)
    m.prisma(0, 0, 0.45, 0.52, 0.42, 0.42, 8, 'PiedraOscura', liso=False)
    pts = []; n = 46
    for i in range(n):
        t = i / (n - 1); a = t * math.tau * 2.3; rad = 0.3 - 0.17 * t
        pts.append(np.array([rad * math.cos(a), 0.58 + 0.28 * t, rad * math.sin(a)]))
    for i in range(14):                                                              # cuello que sube y se adelanta
        t = (i + 1) / 14; pts.append(pts[n - 1] + np.array([0, 0.45 * t, -0.25 * t * t]))
    for i in range(len(pts) - 1):
        k = i / (len(pts) - 1); g = 0.07 * (1 - 0.55 * k)
        tubo(m, pts[i], pts[i + 1], g, 0.07 * (1 - 0.55 * (i + 1) / (len(pts) - 1)), 8, 'PiedraOscura', tapas=(i == 0, False))
    c = pts[-1]
    o = M(); o.caja((-0.06, -0.035, -0.14), (0.06, 0.035, 0.02), 'PiedraOscura')     # cabeza
    o.caja((-0.035, -0.02, -0.2), (0.035, 0.02, -0.14), 'PiedraOscura')
    for sx in (-1, 1): o.caja((sx * 0.045 - 0.012, 0.02, -0.11), (sx * 0.045 + 0.012, 0.04, -0.08), 'Pocion')   # ojos
    colocar(m, o, rot(-15, 0, 0), c)
    return m

# ---------------- Ravenclaw
def esfera_armilar():
    """Esfera armilar de laton sobre un pie de madera."""
    m = M()
    m.prisma(0, 0, 0, 0.06, 0.28, 0.26, 12, 'Madera')
    m.prisma(0, 0, 0.06, 0.75, 0.04, 0.03, 8, 'Madera')
    m.prisma(0, 0, 0.75, 0.82, 0.12, 0.05, 10, 'Laton')
    c = np.array([0, 1.12, 0]); R = 0.3
    anillo(m, c, (0, 1, 0), R + 0.03, 0.05, 0.015, 'Laton')                          # horizonte
    anillo(m, c, (1, 0, 0), R, 0.04, 0.015, 'Laton')                                 # meridiano
    inc = math.radians(23.4)
    anillo(m, c, (0, math.cos(inc), math.sin(inc)), R * 0.9, 0.035, 0.012, 'Laton')   # ecuador
    anillo(m, c, (math.sin(0.6), math.cos(0.6) * math.cos(inc), math.sin(inc)), R * 0.82, 0.06, 0.01, 'Laton')   # ecliptica
    tubo(m, c + np.array([0, -R - 0.05, 0]), c + np.array([0, R + 0.05, 0]), 0.01, 0.01, 6, 'Laton')
    m.prisma(0, 0, 1.06, 1.18, 0.06, 0.06, 10, 'Cristal')                            # tierra en el centro
    tubo(m, (0, 0.82, 0), c + np.array([0, -R - 0.03, 0]), 0.025, 0.02, 8, 'Laton')
    return m

def telescopio():
    """Telescopio de laton en tripode de madera, apuntando a la boveda."""
    m = M(); cab = np.array([0, 1.25, 0])
    for k in range(3):
        a = k * math.tau / 3 + 0.4; tubo(m, (0.45 * math.cos(a), 0, 0.45 * math.sin(a)), cab, 0.025, 0.02, 6, 'Madera')
    m.prisma(0, 0, 1.2, 1.3, 0.07, 0.07, 10, 'Laton')
    d = nrm(np.array([0, 0.75, -0.66])); a0 = cab + np.array([0, 0.05, 0]) - d * 0.45
    tubo(m, a0, a0 + d * 0.5, 0.06, 0.06, 12, 'Laton')
    tubo(m, a0 + d * 0.5, a0 + d * 1.0, 0.052, 0.052, 12, 'Madera')
    tubo(m, a0 + d * 1.0, a0 + d * 1.25, 0.065, 0.07, 12, 'Laton')
    tubo(m, a0 - d * 0.12, a0, 0.025, 0.04, 8, 'Laton')                               # ocular
    return m

def mesa_pergaminos(semilla=0):
    """Mesita con pergaminos enrollados, uno abierto, tintero y pluma."""
    m = M(); r = random.Random(semilla); W, D, H = 1.1, 0.6, 0.76
    m.caja((-W / 2, H - 0.05, -D / 2), (W / 2, H, D / 2), 'Madera')
    for sx in (-1, 1): m.caja((sx * (W / 2 - 0.1) - 0.05, 0, -D / 2 + 0.06), (sx * (W / 2 - 0.1) + 0.05, H - 0.05, D / 2 - 0.06), 'Madera')
    m.caja((-W / 2 + 0.1, 0.1, -0.04), (W / 2 - 0.1, 0.16, 0.04), 'Madera')
    for k in range(5):
        x = r.uniform(-0.4, 0.4); zz = r.uniform(-0.15, 0.2); L = r.uniform(0.35, 0.5); g = r.uniform(-30, 30)
        a = math.radians(g); d = np.array([math.cos(a), 0, math.sin(a)]) * L / 2; rr = r.uniform(0.025, 0.04)
        y = H + rr + (0.07 if k == 4 else 0)
        tubo(m, np.array([x, y, zz]) - d, np.array([x, y, zz]) + d, rr, rr, 10, 'Pergamino')
    m.cara([(-0.3, H + 0.004, -0.26), (-0.3, H + 0.004, -0.02), (0.1, H + 0.004, -0.02), (0.1, H + 0.004, -0.26)], 'Pergamino', n=(0, 1, 0))
    m.prisma(0.32, -0.18, H, H + 0.07, 0.035, 0.03, 8, 'Cristal')                     # tintero
    tubo(m, (0.32, H + 0.05, -0.18), (0.36, H + 0.27, -0.12), 0.006, 0.002, 4, 'Pergamino')
    return m

# ---------------- Hufflepuff
def maceta(semilla=0, alto=0.45):
    """Maceta de barro con una mata de hojas largas (doble cara)."""
    m = M(); r = random.Random(semilla); rp = 0.22 + 0.06 * r.random()
    m.prisma(0, 0, 0, alto, rp * 0.75, rp, 12, 'Terracota')
    m.prisma(0, 0, alto, alto + 0.05, rp + 0.03, rp + 0.03, 12, 'Terracota', liso=False)
    m.prisma(0, 0, alto - 0.04, alto + 0.0, rp * 0.95, rp * 0.95, 12, 'Tierra', tapas=(False, True))
    for k in range(r.randint(14, 20)):
        a = r.uniform(0, math.tau); inc = math.radians(r.uniform(15, 55)); L = r.uniform(0.35, 0.75); w = r.uniform(0.04, 0.07)
        b = np.array([math.cos(a) * rp * 0.4, alto, math.sin(a) * rp * 0.4])
        d = np.array([math.cos(a) * math.sin(inc), math.cos(inc), math.sin(a) * math.sin(inc)])
        lado = nrm(np.cross(d, [0, 1, 0]) if abs(d[1]) < 0.99 else np.array([1.0, 0, 0]))
        mid = b + d * L * 0.55 + np.array([0, -0.05 * L, 0]); tip = b + d * L + np.array([0, -0.25 * L * math.sin(inc), 0])
        m.cara([b - lado * w * 0.3, mid - lado * w, mid + lado * w, b + lado * w * 0.3], 'Hoja')
        m.cara([mid - lado * w, tip, mid + lado * w], 'Hoja')
    return m

def tarros_miel(semilla=0):
    """Caja de madera abierta con tarros de miel tapados con tela y un cazo de madera."""
    m = M(); r = random.Random(semilla); W, D, H = 0.9, 0.6, 0.32
    m.caja((-W / 2, 0, -D / 2), (W / 2, 0.03, D / 2), 'Madera')
    for (a, b) in (((-W / 2, 0, -D / 2), (W / 2, H, -D / 2 + 0.03)), ((-W / 2, 0, D / 2 - 0.03), (W / 2, H, D / 2)),
                   ((-W / 2, 0, -D / 2), (-W / 2 + 0.03, H, D / 2)), ((W / 2 - 0.03, 0, -D / 2), (W / 2, H, D / 2))):
        m.caja(a, b, 'Madera')
    for i in range(3):
        for j in range(2):
            x = -W / 2 + 0.16 + i * 0.29; zz = -D / 2 + 0.16 + j * 0.28; h = r.uniform(0.2, 0.26)
            m.prisma(x, zz, 0.03, 0.03 + h, 0.1, 0.11, 12, 'Miel')
            m.prisma(x, zz, 0.03 + h, 0.06 + h, 0.115, 0.08, 12, 'Tela')
    m.prisma(0.65, 0.05, 0, 0.55, 0.15, 0.17, 12, 'Miel')                           # tarro grande al lado
    m.prisma(0.65, 0.05, 0.55, 0.6, 0.17, 0.12, 12, 'Tela')
    return m

def utensilios():
    """Escurridor de cocina de pie (contra el muro) con sartenes, cazos y cucharones colgados."""
    m = M(); W, H = 1.4, 1.85
    for x in (-W / 2, W / 2):
        m.caja((x - 0.04, 0, -0.32), (x + 0.04, H, -0.24), 'Madera')
        m.caja((x - 0.04, 0, -0.32), (x + 0.04, 0.06, -0.02), 'Madera')
    m.caja((-W / 2, H - 0.06, -0.32), (W / 2, H, -0.24), 'Madera')
    tubo(m, (-W / 2, 1.55, -0.28), (W / 2, 1.55, -0.28), 0.012, 0.012, 6, 'Hierro')
    m.caja((-W / 2, 0.5, -0.32), (W / 2, 0.54, -0.04), 'Madera')                    # balda baja con ollas
    for k, x in enumerate((-0.5, -0.2, 0.12, 0.45)):
        tubo(m, (x, 1.55, -0.28), (x, 1.47, -0.28), 0.006, 0.006, 4, 'Hierro')
        if k % 2 == 0:   # sarten colgada de canto
            o = M(); o.prisma(0, 0, -0.025, 0.025, 0.13, 0.12, 14, 'Hierro')
            tubo(o, (0, 0, -0.13), (0, 0, -0.42), 0.012, 0.012, 6, 'Hierro')
            colocar(m, o, rot(90, 0, 0) @ rot(0, 0, 0), (x, 1.04, -0.28))
        else:            # cucharon
            tubo(m, (x, 1.47, -0.28), (x, 1.12, -0.28), 0.008, 0.008, 6, 'Madera')
            m.prisma(x, -0.28, 1.04, 1.12, 0.035, 0.05, 10, 'Madera')
    for x, rr in ((-0.4, 0.17), (0.25, 0.2)):
        m.prisma(x, -0.18, 0.54, 0.54 + rr * 1.1, rr, rr * 0.9, 12, 'Hierro')
    return m

def esfera(m, c, R, mat, nlat=10, nlon=18):
    """Esfera de caras (latitud-longitud) con normales suaves hacia fuera."""
    c = np.asarray(c, float)
    def p(i, j):
        t = math.pi * i / nlat; f = math.tau * j / nlon
        return np.array([math.sin(t) * math.cos(f), math.cos(t), math.sin(t) * math.sin(f)])
    for i in range(nlat):
        for j in range(nlon):
            q = [p(i, j), p(i + 1, j), p(i + 1, j + 1), p(i, j + 1)]
            m.cara([c + R * v for v in q], mat, n=sum(q), vns=q)

BOLA = dict(centro=1.12, radio=0.2)   # BolaCristal.cs (alturaBola, radioBola) lo lee de aqui (props.py)

def bola_cristal():
    """Bola de cristal de Ravenclaw: pie de piedra oscura con anillos de laton gastado y una esfera de vidrio
    que brilla tenue en azul (M_Cristal). Sustituye al modelo de Tripo, demasiado de dibujo animado."""
    m = M(); cy, R = BOLA['centro'], BOLA['radio']
    m.prisma(0, 0, 0, 0.12, 0.34, 0.32, 8, 'PiedraOscura', liso=False)
    m.prisma(0, 0, 0.12, 0.2, 0.26, 0.22, 8, 'PiedraOscura', liso=False)
    m.prisma(0, 0, 0.2, 0.78, 0.11, 0.09, 8, 'PiedraOscura', liso=False)                  # fuste
    m.prisma(0, 0, 0.78, 0.86, 0.16, 0.2, 8, 'PiedraOscura', liso=False)
    for y in (0.2, 0.74): m.prisma(0, 0, y, y + 0.04, 0.13, 0.13, 12, 'Laton')
    for k in range(4):                                                                     # garras de laton
        a = k * math.tau / 4 + math.pi / 4; d = np.array([math.cos(a), 0, math.sin(a)])
        tubo(m, np.array([0, 0.86, 0]) + d * 0.15, np.array([0, cy - 0.05, 0]) + d * (R * 0.75), 0.018, 0.01, 6, 'Laton')
    m.prisma(0, 0, 0.86, 0.9, 0.12, 0.08, 12, 'Laton')
    esfera(m, (0, cy, 0), R, 'VidrioBola')
    return m

def mesa_estudio(semilla=0):
    """Mesa de estudio de madera oscura (0,78 m) con libros apilados, uno abierto, vela y pergamino.
    Sustituye a la mesa de libros de Tripo (1,45 m de alto y de otro estilo)."""
    m = M(); r = random.Random(semilla); W, D, H = 1.6, 0.8, 0.78
    m.caja((-W / 2, H - 0.06, -D / 2), (W / 2, H, D / 2), 'Madera')
    m.caja((-W / 2 + 0.05, H - 0.14, -D / 2 + 0.05), (W / 2 - 0.05, H - 0.06, D / 2 - 0.05), 'Madera')
    for sx in (-1, 1):
        for sz in (-1, 1):
            m.prisma(sx * (W / 2 - 0.1), sz * (D / 2 - 0.1), 0, H - 0.14, 0.04, 0.045, 8, 'Madera', liso=False)
    m.caja((-W / 2 + 0.1, 0.12, -0.03), (W / 2 - 0.1, 0.17, 0.03), 'Madera')
    for x0 in (-0.55, 0.45):                                                               # dos pilas de libros
        y = H
        for k in range(r.randint(3, 5)):
            w, d, h = r.uniform(0.22, 0.3), r.uniform(0.16, 0.22), r.uniform(0.04, 0.07)
            m.caja_or((x0 + r.uniform(-0.03, 0.03), y + h / 2, r.uniform(0, 0.1)), (w, h, d), r.uniform(-15, 15), r.choice(('Terciopelo', 'Tapiz', 'Madera', 'Tela')))
            y += h
    for sg in (-1, 1):                                                                     # libro abierto
        m.caja_or((sg * 0.13, H + 0.02, -0.1), (0.25, 0.03, 0.34), sg * 3, 'Pergamino', rz=-sg * 4)
    m.prisma(0.05, 0.25, H, H + 0.03, 0.07, 0.07, 10, 'Laton')                             # palmatoria con vela
    m.prisma(0.05, 0.25, H + 0.03, H + 0.18, 0.025, 0.025, 8, 'Cera')
    m.cara([(-0.6, H + 0.004, -0.32), (-0.6, H + 0.004, -0.1), (-0.25, H + 0.004, -0.1), (-0.25, H + 0.004, -0.32)], 'Pergamino', n=(0, 1, 0))
    return m

def estante_frascos(tipo='venenos', semilla=0, W=1.6, H=2.0, D=0.4):
    """Estanteria de pared de madera oscura con frascos (Slytherin: venenos que brillan; Hufflepuff: despensa de
    tarros y miel). Pivote en el suelo y en el muro (z = 0), frente -Z. Abajo deja un rebaje de 0,48 x 0,16 m
    para el zocalo del muro: asi el mueble toca la pared por encima y apoya en el suelo por delante."""
    m = M(); r = random.Random(f'{tipo}-{semilla}'); a = W / 2; t = 0.045; zb = -0.16; yz = 0.48
    for sx in (-1, 1):                                                                   # laterales con el rebaje
        x0 = -a if sx < 0 else a - t
        m.caja((x0, yz, -D), (x0 + t, H, 0), 'Madera'); m.caja((x0, 0, -D), (x0 + t, yz, zb), 'Madera')
    m.caja((-a, yz, -0.02), (a, H, 0), 'Madera', skip=('+z',))                         # trasera
    m.caja((-a, 0.1, zb - 0.02), (a, yz, zb), 'Madera', skip=('+z',))
    m.caja((-a + t, 0, -D), (a - t, 0.1, zb), 'Madera')                                 # zocalo del mueble
    m.caja((-a - 0.04, H, -D - 0.04), (a + 0.04, H + 0.06, 0), 'Madera', skip=('+z',))  # tapa
    baldas = [0.1, 0.62, 1.08, 1.54]
    for k, y in enumerate(baldas):
        z0 = zb if y < yz else -0.02
        m.caja((-a + t, y, -D), (a - t, y + 0.035, z0), 'Madera', skip=('+z',))
        top = (baldas[k + 1] if k + 1 < len(baldas) else H) - 0.05; y0 = y + 0.035; x = -a + t + 0.07
        while x < a - t - 0.07:
            zz = -D + r.uniform(0.09, 0.14) if y < yz else r.uniform(-D + 0.09, -0.12)
            if tipo == 'venenos':
                frasco(m, r, x, zz, y0, 'Pocion' if r.random() < 0.15 else 'PocionTenue')   # pocas brillan de verdad
                if r.random() < 0.25 and zz + 0.12 < z0 - 0.06: frasco(m, r, x + 0.02, zz + 0.12, y0, 'PocionTenue')
                x += r.uniform(0.13, 0.22)
            else:                                                                        # despensa: tarros y orzas
                h = min(r.uniform(0.16, 0.3), top - y0 - 0.04); rb = r.uniform(0.06, 0.1)
                mat = r.choice(('Miel', 'Terracota', 'Terracota', 'Cera'))
                m.prisma(x, zz, y0, y0 + h, rb * 0.85, rb, 10, mat)
                m.prisma(x, zz, y0 + h, y0 + h + 0.03, rb * 1.02, rb * 0.7, 10, 'Tela' if mat == 'Miel' else mat)
                x += 2 * rb + r.uniform(0.04, 0.1)
    if tipo == 'venenos':                                                                # una calavera y un libro
        m.prisma(a - 0.3, -0.25, 1.115, 1.26, 0.07, 0.085, 8, 'Hueso')
        m.caja((-a + 0.12, 1.575, -0.3), (-a + 0.42, 1.62, -0.08), 'Terciopelo')
    return m

PIEZAS_CASAS = {
    'SM_Bola_Cristal': bola_cristal,
    'SM_Mesa_Estudio': lambda: mesa_estudio(9),
    'SM_Estante_Venenos': lambda: estante_frascos('venenos', 1),
    'SM_Alacena_Despensa': lambda: estante_frascos('despensa', 2),
    'SM_Armero': armero,
    'SM_Armadura': lambda: armadura(1),
    'SM_Tapiz': tapiz,
    'SM_Mesa_Frascos_A': lambda: mesa_frascos(5),
    'SM_Mesa_Frascos_B': lambda: mesa_frascos(6),
    'SM_Serpiente': lambda: serpiente(2),
    'SM_Esfera_Armilar': esfera_armilar,
    'SM_Telescopio': telescopio,
    'SM_Mesa_Pergaminos': lambda: mesa_pergaminos(3),
    'SM_Maceta_A': lambda: maceta(7),
    'SM_Maceta_B': lambda: maceta(8, 0.55),
    'SM_Tarros_Miel': lambda: tarros_miel(4),
    'SM_Utensilios': utensilios,
}
