"""Piezas de decorado generadas (sin Tripo): brasero, sarcofagos, trono, altar, grupos de velas,
estatua, mesa de cocina, huesos y haces de luz. Pivote en el suelo, frente hacia -Z (como el kit)."""
import math, random, numpy as np
from geo import M, nrm, rot

def llama(m, x, y, z, alto, ancho, giro=0.0, mat='Llama'):
    """Llama: dos rombos cruzados (material emisivo de doble cara)."""
    for k in range(2):
        a = giro + k * math.pi / 2; d = np.array([math.cos(a), 0, math.sin(a)]) * ancho / 2
        c = np.array([x, y, z]); n = np.cross(d, [0, 1, 0])
        m.cara([c, c + d + [0, alto * 0.35, 0], c + [0, alto, 0], c - d + [0, alto * 0.35, 0]], mat, n=n)

def brasero(frio=False):
    m = M()
    m.prisma(0, 0, 0, 0.12, 0.42, 0.4, 8, 'PiedraOscura', liso=False)
    m.prisma(0, 0, 0.12, 0.3, 0.3, 0.16, 8, 'Hierro', liso=False)
    m.prisma(0, 0, 0.3, 0.82, 0.09, 0.09, 8, 'Hierro')
    for k in range(3):                       # patas en voluta
        a = k * 2 * math.pi / 3
        m.caja_or((0.22 * math.cos(a), 0.45, 0.22 * math.sin(a)), (0.05, 0.75, 0.05), -math.degrees(a), 'Hierro', rz=18)
    m.prisma(0, 0, 0.82, 1.08, 0.2, 0.5, 10, 'Hierro')
    m.prisma(0, 0, 1.08, 1.12, 0.5, 0.52, 10, 'Hierro', liso=False)
    m.prisma(0, 0, 1.0, 1.06, 0.47, 0.47, 10, 'PiedraOscura' if frio else 'Brasa', tapas=(False, True))
    r = random.Random(3)
    for i in range(6):
        a = r.random() * math.tau; d = r.random() * 0.25
        llama(m, d * math.cos(a), 1.04, d * math.sin(a), 0.35 + r.random() * 0.4, 0.16 + r.random() * 0.1, r.random(), 'LlamaFria' if frio else 'Llama')
    return m

def sarcofago(abierto=False, semilla=0):
    m = M(); r = random.Random(semilla)
    L, W = 2.3, 0.95
    m.caja((-W / 2 - 0.08, 0, -L / 2 - 0.08), (W / 2 + 0.08, 0.18, L / 2 + 0.08), 'PiedraOscura')
    m.caja((-W / 2, 0.18, -L / 2), (W / 2, 0.82, L / 2), 'PiedraOscura', skip=('+y',) if abierto else ())
    m.caja((-W / 2 - 0.04, 0.72, -L / 2 - 0.04), (W / 2 + 0.04, 0.8, L / 2 + 0.04), 'PiedraOscura')
    # paneles en relieve en los costados
    for z in (-0.62, 0, 0.62):
        for sx in (-1, 1):
            m.caja((sx * W / 2 - 0.02 if sx > 0 else -W / 2 - 0.03, 0.32, z - 0.24), (W / 2 + 0.03 if sx > 0 else -W / 2 + 0.02, 0.62, z + 0.24), 'PiedraOscura')
    if abierto:
        # hueco interior y tapa desplazada y caida de lado
        m.caja((-W / 2 + 0.1, 0.3, -L / 2 + 0.1), (W / 2 - 0.1, 0.82, L / 2 - 0.1), 'Piedra', skip=('+y',))
        for i in range(7):
            m.caja_or((r.uniform(-0.25, 0.25), 0.85, r.uniform(-0.8, 0.8)), (0.05, 0.05, r.uniform(0.25, 0.45)), r.uniform(0, 180), 'Hueso')
        tapa_c, tapa_r = (0.42, 0.62, 0.35), (0, 25, 0)
        tz = 22
    else:
        tapa_c, tapa_r, tz = (0, 0.88, 0), (0, 0, 0), 0
    t = M()
    t.caja((-W / 2 - 0.05, -0.06, -L / 2 - 0.05), (W / 2 + 0.05, 0.06, L / 2 + 0.05), 'PiedraOscura')
    # tapa a dos aguas con cruz en relieve
    for sx in (-1, 1):
        t.cara([(0, 0.2, -L / 2), (0, 0.2, L / 2), (sx * (W / 2 + 0.05), 0.06, L / 2), (sx * (W / 2 + 0.05), 0.06, -L / 2)], 'PiedraOscura', n=(sx * 0.3, 1, 0))
    for sz in (-1, 1):
        t.cara([(-W / 2 - 0.05, 0.06, sz * L / 2), (0, 0.2, sz * L / 2), (W / 2 + 0.05, 0.06, sz * L / 2)], 'PiedraOscura', n=(0, 0, sz))
    t.caja((-0.05, 0.16, -0.75), (0.05, 0.24, 0.65), 'PiedraOscura'); t.caja((-0.3, 0.16, 0.25), (0.3, 0.24, 0.35), 'PiedraOscura')
    R = rot(0, tapa_r[1], tz)
    for i, p in enumerate(t.v): t.v[i] = R @ np.asarray(p) + np.array(tapa_c)
    for i, n in enumerate(t.vn): t.vn[i] = R @ np.asarray(n)
    m.unir(t)
    return m

def trono():
    m = M(); S = 'PiedraOscura'
    m.caja((-0.75, 0, -0.55), (0.75, 0.45, 0.45), S)
    m.caja((-0.62, 0.45, -0.45), (0.62, 0.6, 0.35), 'Terciopelo')
    for sx in (-1, 1):
        m.caja((sx * 0.62 - 0.13, 0.45, -0.5), (sx * 0.62 + 0.13, 1.05, 0.4), S)
        m.caja((sx * 0.62 - 0.16, 1.05, -0.56), (sx * 0.62 + 0.16, 1.14, 0.42), S)
    m.caja((-0.75, 0.45, 0.35), (0.75, 2.9, 0.6), S)
    # remate del respaldo: cornisa plana y pilares rematados en bola (sin picos)
    m.caja((-0.82, 2.9, 0.3), (0.82, 3.02, 0.65), S)
    for sx in (-1, 1):
        m.prisma(sx * 0.82, 0.48, 0, 3.0, 0.14, 0.12, 6, S)          # pilares
        m.prisma(sx * 0.82, 0.48, 3.0, 3.1, 0.16, 0.16, 8, S)
        m.prisma(sx * 0.82, 0.48, 3.1, 3.22, 0.16, 0.06, 8, S)
    m.caja((-0.5, 0.9, 0.33), (0.5, 2.5, 0.36), 'Terciopelo')
    return m

def altar():
    m = M(); S = 'Piedra'
    m.caja((-1.2, 0, -0.65), (1.2, 0.15, 0.65), S)
    m.caja((-1.05, 0.15, -0.5), (1.05, 0.95, 0.5), S)
    m.caja((-1.15, 0.95, -0.6), (1.15, 1.07, 0.6), S)
    for x in (-0.7, 0, 0.7):
        m.caja((x - 0.22, 0.3, -0.52), (x + 0.22, 0.8, -0.49), S)
    m.caja((-0.9, 1.07, -0.35), (0.9, 1.1, 0.35), 'Terciopelo')
    return m

def llama_vela(m, x, y, z):
    """Quad diminuto en la punta de la mecha: el shader Anuario/LlamaVela lo convierte en una llama animada."""
    e = 0.001
    m.cara([(x - e, y, z), (x - e, y + 2 * e, z), (x + e, y + 2 * e, z), (x + e, y, z)], 'LlamaVela', n=(0, 0, -1),
           uvs=[(0, 0), (0, 1), (1, 1), (1, 0)])

def velas(semilla, n, radio, alto_max, peana=None):
    """Grupo de velas de cera derretida (estilo catacumba). peana=(ancho, alto) para un bloque bajo."""
    m = M(); r = random.Random(semilla); y0 = 0.0
    if peana:
        w, h = peana; m.caja((-w / 2, 0, -w / 3), (w / 2, h, w / 3), 'Piedra'); y0 = h
    m.prisma(0, 0, y0, y0 + 0.02, radio + 0.06, radio + 0.02, 12, 'Cera')   # charco de cera
    for i in range(n):
        a = r.random() * math.tau; d = radio * math.sqrt(r.random())
        x, z = d * math.cos(a), d * math.sin(a)
        rv = r.uniform(0.025, 0.055); h = r.uniform(0.06, alto_max) * (1.0 if i % 3 else 0.6)
        m.prisma(x, z, y0, y0 + h, rv * 1.08, rv, 8, 'Cera')
        m.prisma(x, z, y0, y0 + 0.03, rv * 1.8, rv * 1.1, 8, 'Cera', tapas=(False, False))
        m.caja((x - 0.003, y0 + h, z - 0.003), (x + 0.003, y0 + h + 0.02, z + 0.003), 'Hierro')
        llama_vela(m, x, y0 + h + 0.012, z)
    return m

def estatua():
    """Caballero encapuchado con la espada clavada delante (piedra oscura, ~2.5 m)."""
    m = M(); S = 'PiedraOscura'
    m.caja((-0.55, 0, -0.5), (0.55, 0.35, 0.5), S)
    m.prisma(0, 0.05, 0.35, 1.55, 0.5, 0.3, 10, S)                          # tunica
    m.prisma(0, 0.05, 1.55, 1.95, 0.3, 0.33, 10, S)                         # torso
    m.caja((-0.46, 1.78, -0.12), (0.46, 1.98, 0.22), S)                     # hombros
    m.prisma(0, 0.08, 1.98, 2.08, 0.13, 0.13, 8, S)
    m.prisma(0, 0.08, 2.08, 2.42, 0.2, 0.16, 8, S)                          # capucha
    m.prisma(0, 0.1, 2.42, 2.55, 0.16, 0.05, 8, S, tapas=(False, False))
    m.caja((-0.12, 2.12, -0.13), (0.12, 2.34, -0.1), 'Hierro')              # sombra de la cara
    for sx in (-1, 1):                                                      # brazos hacia la empunadura
        m.caja_or((sx * 0.25, 1.55, -0.2), (0.13, 0.5, 0.13), 0, S, rx=-35, rz=sx * 20)
    m.caja((-0.035, 0.38, -0.42), (0.035, 1.22, -0.39), 'Hierro')           # hoja
    m.caja((-0.22, 1.22, -0.45), (0.22, 1.27, -0.36), S)                    # guarda
    m.caja((-0.03, 1.27, -0.43), (0.03, 1.45, -0.38), S)
    m.prisma(0, -0.405, 1.45, 1.52, 0.05, 0.04, 6, S)
    # capa cayendo por detras
    m.cara([(-0.42, 1.95, 0.22), (0.42, 1.95, 0.22), (0.55, 0.38, 0.5), (-0.55, 0.38, 0.5)], S, n=(0, 0.2, 1))
    return m

def mesa_larga():
    m = M(); W = 'Madera'
    m.caja((-1.6, 0.78, -0.5), (1.6, 0.86, 0.5), W)
    for sx in (-1.25, 1.25):
        m.caja((sx - 0.06, 0, -0.4), (sx + 0.06, 0.78, 0.4), W)
        m.caja((sx - 0.08, 0, -0.45), (sx + 0.08, 0.08, 0.45), W)
    m.caja((-1.25, 0.25, -0.05), (1.25, 0.33, 0.05), W)
    for sz in (-0.85, 0.85):                                                # bancos
        m.caja((-1.4, 0.43, sz - 0.17), (1.4, 0.48, sz + 0.17), W)
        for sx in (-1.1, 1.1): m.caja((sx - 0.05, 0, sz - 0.13), (sx + 0.05, 0.43, sz + 0.13), W)
    # restos sobre la mesa: jarras y cuencos
    for x, z, r_, h in ((-0.9, 0.1, 0.07, 0.2), (-0.6, -0.2, 0.1, 0.06), (0.4, 0.15, 0.06, 0.16), (1.1, -0.1, 0.12, 0.07)):
        m.prisma(x, z, 0.86, 0.86 + h, r_, r_ * 1.15, 10, 'Hierro' if h < 0.1 else 'Madera')
    return m

def craneo(m, x, y, z, s=1.0, giro=0.0):
    m.prisma(x, z, y, y + 0.07 * s, 0.07 * s, 0.085 * s, 8, 'Hueso', giro=giro)
    m.prisma(x, z, y + 0.07 * s, y + 0.15 * s, 0.085 * s, 0.05 * s, 8, 'Hueso', giro=giro)
    m.caja((x - 0.05 * s, y + 0.06 * s, z - 0.09 * s), (x - 0.015 * s, y + 0.09 * s, z - 0.07 * s), 'Hierro')
    m.caja((x + 0.015 * s, y + 0.06 * s, z - 0.09 * s), (x + 0.05 * s, y + 0.09 * s, z - 0.07 * s), 'Hierro')

def huesos(semilla, ancho=1.1, fondo=0.35):
    m = M(); r = random.Random(semilla)
    for i in range(r.randint(6, 10)):
        m.caja_or((r.uniform(-ancho / 2, ancho / 2), 0.03 + 0.03 * (i % 3), r.uniform(-fondo / 2, fondo / 2)),
                  (0.045, 0.045, r.uniform(0.25, 0.45)), r.uniform(0, 180), 'Hueso', rz=r.uniform(-8, 8))
    craneo(m, r.uniform(-ancho / 4, ancho / 4), 0.0, 0, 1.0, r.random())
    if r.random() < 0.5: craneo(m, r.uniform(-ancho / 3, ancho / 3), 0.0, r.uniform(-0.05, 0.05), 0.9, r.random())
    return m

def rayo(largo, ancho0, ancho1):
    """Haz de luz: tres planos cruzados a lo largo de +Z local, desde la ventana (z=0)."""
    m = M()
    for k in range(3):
        a = k * math.pi / 3; d = np.array([math.cos(a), math.sin(a), 0])
        q = [-d * ancho0 / 2, d * ancho0 / 2, d * ancho1 / 2 + [0, 0, largo], -d * ancho1 / 2 + [0, 0, largo]]
        uvs = [(0, 0), (1, 0), (1, 1), (0, 1)]
        m.cara(q, 'Rayo', n=np.cross(d, [0, 0, 1]), uvs=uvs)
    return m

def cristales(semilla, n=7):
    """Racimo de cristales luminosos que brotan de una roca (brillo frio del subterraneo)."""
    m = M(); r = random.Random(semilla)
    m.caja_or((0, 0.12, 0), (0.7, 0.3, 0.55), r.uniform(0, 90), 'PiedraOscura', rx=8, rz=-6)
    for i in range(n):
        c = M(); h = r.uniform(0.25, 0.75); rr = r.uniform(0.04, 0.09)
        c.prisma(0, 0, 0, h, rr, rr * 0.9, 6, 'Cristal', liso=False); c.prisma(0, 0, h, h + rr * 2.2, rr * 0.9, 0, 6, 'Cristal', tapas=(False, False), liso=False)
        R = rot(r.uniform(-35, 35), r.uniform(0, 360), r.uniform(-35, 35)); off = np.array([r.uniform(-0.25, 0.25), 0.2, r.uniform(-0.18, 0.18)])
        c.v = [R @ np.asarray(p) + off for p in c.v]; c.vn = [R @ np.asarray(n_) for n_ in c.vn]
        m.unir(c)
    return m

def hongos(semilla, n=9):
    """Hongos palidos con el sombrero luminoso, creciendo en la humedad."""
    m = M(); r = random.Random(semilla)
    for i in range(n):
        a = r.random() * math.tau; d = 0.3 * math.sqrt(r.random()); x, z = d * math.cos(a), d * math.sin(a)
        h = r.uniform(0.06, 0.24); rs = r.uniform(0.012, 0.025); rc = rs * r.uniform(2.5, 4)
        m.prisma(x, z, 0, h, rs * 1.2, rs, 6, 'Hueso')
        m.prisma(x, z, h, h + rc * 0.25, rc, rc * 0.85, 10, 'Hongo')
        m.prisma(x, z, h + rc * 0.25, h + rc * 0.6, rc * 0.85, 0.0, 10, 'Hongo', tapas=(False, False))
    return m

def llamas(frio=False, y0=0.8, radio=0.28):
    """Solo las llamas: van encima del brasero de Tripo (su cuenco de brasas)."""
    m = M(); r = random.Random(5 if frio else 3)
    for i in range(5):
        a = r.random() * math.tau; d = radio * math.sqrt(r.random())
        llama(m, d * math.cos(a), y0, d * math.sin(a), 0.14 + r.random() * 0.22, 0.12 + r.random() * 0.08, r.random(), 'LlamaFria' if frio else 'Llama')
    return m

def lienzo(ancho=1.0, alto=0.98):
    """Lienzo del retrato (por defecto 1,0 x 0,98 m) mirando a -Z."""
    m = M(); a, b = ancho / 2, alto / 2
    m.cara([(-a, -b, 0), (-a, b, 0), (a, b, 0), (a, -b, 0)], 'Lienzo', n=(0, 0, -1), uvs=[(0, 0), (0, 1), (1, 1), (1, 0)])
    return m

def marco():
    """Marco dorado del retrato (sustituye al de Tripo, que tenia los bordes deformes): molduras escalonadas
    alrededor del lienzo de 1,0 x 0,98 m, rosetas en las esquinas y una crestería arriba.
    Centro en el centro del lienzo, muro en z = 0 y frente hacia -Z (10 cm de fondo)."""
    m = M(); a, b = 0.5, 0.49

    def anillo(ai, bi, ao, bo, z0, z1, mat='Laton'):
        """Cuatro listones que rodean el hueco (ai, bi) hasta (ao, bo), de z0 (frente) a z1 (fondo)."""
        m.caja((-ao, bi, z0), (ao, bo, z1), mat)
        m.caja((-ao, -bo, z0), (ao, -bi, z1), mat)
        m.caja((-ao, -bi, z0), (-ai, bi, z1), mat)
        m.caja((ai, -bi, z0), (ao, bi, z1), mat)

    anillo(a - 0.01, b - 0.01, a + 0.15, b + 0.15, -0.05, 0.0)          # tabla de fondo
    anillo(a + 0.03, b + 0.03, a + 0.115, b + 0.115, -0.085, -0.05)     # moldura alta
    anillo(a - 0.01, b - 0.01, a + 0.025, b + 0.025, -0.065, -0.05)     # filete junto al lienzo
    anillo(a + 0.125, b + 0.125, a + 0.15, b + 0.15, -0.07, -0.05)      # junquillo exterior
    adornos = M()
    for sx in (-1, 1):
        for sy in (-1, 1):                                              # rosetas: disco y boton
            adornos.prisma(sx * (a + 0.072), sy * (b + 0.072), 0.05, 0.1, 0.055, 0.05, 10, 'Laton')
            adornos.prisma(sx * (a + 0.072), sy * (b + 0.072), 0.1, 0.12, 0.03, 0.012, 8, 'Laton')
    R = rot(-90, 0, 0)                                                  # los prismas crecen en +Y: girarlos para que salgan hacia -Z
    adornos.v = [R @ np.asarray(p) for p in adornos.v]; adornos.vn = [R @ np.asarray(n) for n in adornos.vn]
    m.unir(adornos)
    m.caja((-0.16, b + 0.15, -0.06), (0.16, b + 0.2, -0.01), 'Laton')     # cresteria
    m.caja((-0.07, b + 0.2, -0.05), (0.07, b + 0.25, -0.02), 'Laton')
    m.caja((-0.12, -b - 0.18, -0.06), (0.12, -b - 0.15, -0.01), 'Laton')  # remate inferior
    return m

def varita(largo=0.45, r0=0.019, r1=0.007):
    """Varita tallada para el brazo del jugador (en unidades del modelo del brazo, que va a escala 0,5: ~27 cm).
    Empieza en z = 0 (dentro del puño) y crece hacia +Z: empuñadura con tres anillos y un pomo, vástago que se
    afila con una ligera curva y nudos de la madera."""
    m = M()
    def tramo(y0, y1, ra, rb, mat='Madera', lados=10): m.prisma(0, 0, y0, y1, ra, rb, lados, mat)
    tramo(-0.06, -0.02, 0.026, 0.028)                     # pomo (queda tras el puño)
    tramo(-0.08, -0.06, 0.012, 0.026)
    for k, y in enumerate((0.03, 0.075, 0.12)):          # anillos tallados de la empuñadura
        tramo(y - 0.012, y + 0.012, r0 * 1.25, r0 * 1.25)
    tramo(-0.02, 0.15, r0 * 1.05, r0)
    n = 10; y = 0.15
    for i in range(n):                                     # vástago: se afila y se curva un poco
        t0, t1 = i / n, (i + 1) / n
        ya, yb = 0.15 + (largo - 0.15) * t0, 0.15 + (largo - 0.15) * t1
        ra, rb = r0 + (r1 - r0) * t0, r0 + (r1 - r0) * t1
        m.prisma(0.004 * t0 * t0, 0, ya, yb, ra, rb, 8, 'Madera', tapas=(False, i == n - 1))
        if i in (3, 6): m.prisma(0.004 * t0 * t0, 0, ya, ya + 0.01, ra * 1.35, ra, 8, 'Madera')   # nudos
    R = rot(90, 0, 0)                                      # el prisma crece en +Y: girarlo para que apunte a +Z
    m.v = [R @ np.asarray(p) for p in m.v]; m.vn = [R @ np.asarray(n_) for n_ in m.vn]
    return m

def columna_tumbada(largo=3.4, r=0.4, trozos=3):
    """Fuste caido y partido en tambores, tumbado a lo largo de X con la base en y = 0 (medida de referencia para
    el modelo de TRELLIS que lo sustituye: modelos_trellis.SM_Columna_Caida)."""
    m = M(); seg = largo / trozos; x = -largo / 2
    for i in range(trozos):
        c = M(); c.prisma(0, 0, 0, seg * 0.95, r, r * 0.97, 10, 'Piedra')
        R = rot(0, 0, -90); c.v = [R @ np.asarray(p) + np.array([x, r, 0]) for p in c.v]; c.vn = [R @ np.asarray(n_) for n_ in c.vn]
        m.unir(c); x += seg
    return m

def antorcha():
    """Antorcha de pared sin llama (la pone FuegoParticulas): placa y argolla de hierro, mango de madera y cabeza de brea.
    Pivote en la cara del muro, frente hacia -Z; la boca de la antorcha queda en (0, 0.22, -0.3)."""
    m = M()
    m.caja((-0.07, -0.16, -0.025), (0.07, 0.16, 0.0), 'Hierro')                 # placa
    for y in (-0.1, 0.1): m.prisma(0, -0.012, y - 0.012, y + 0.012, 0.018, 0.018, 6, 'Hierro')
    m.caja_or((0, -0.02, -0.13), (0.03, 0.03, 0.26), 0, 'Hierro', rx=-35)        # brazo
    m.prisma(0, -0.27, 0.02, 0.06, 0.06, 0.06, 10, 'Hierro', tapas=(False, False))   # argolla
    mango = M(); mango.prisma(0, 0, -0.32, 0.12, 0.028, 0.035, 8, 'Madera')
    mango.prisma(0, 0, 0.12, 0.24, 0.05, 0.062, 8, 'Brasa')                        # cabeza de brea encendida
    mango.prisma(0, 0, 0.1, 0.14, 0.066, 0.066, 8, 'Hierro', tapas=(False, False))
    R = rot(-12, 0, 0)
    mango.v = [R @ np.asarray(p) + np.array([0, 0.0, -0.27]) for p in mango.v]; mango.vn = [R @ np.asarray(n) for n in mango.vn]
    m.unir(mango)
    return m

def chimenea_sitio():
    """Bloque del tamano de la chimenea de TRELLIS (SM_Chimenea): trasera en z = 0, frente hacia -Z."""
    m = M(); m.caja((-1.0, 0, -2.0), (1.0, 3.0, 0), 'Piedra'); return m

def troncos_sitio():
    """Bloque del tamano de los troncos con morillo de TRELLIS (SM_Troncos), centrado."""
    m = M(); m.caja((-0.3, 0, -0.27), (0.3, 0.55, 0.27), 'Madera'); return m

def sillon_sitio():
    """Bloque del tamano del sillon de TRELLIS (SM_Sillon), centrado."""
    m = M(); m.caja((-0.42, 0, -0.45), (0.42, 1.1, 0.45), 'Madera'); return m

def nota():
    """Pergamino del inicio: hoja algo ondulada con los bordes enrollados, tirada en el suelo."""
    m = M()
    for i in range(8):                                         # hoja en tiras con una ligera onda
        x0, x1 = -0.16 + 0.04 * i, -0.16 + 0.04 * (i + 1)
        y0, y1 = 0.006 + 0.005 * math.sin(i * 0.9), 0.006 + 0.005 * math.sin((i + 1) * 0.9)
        m.cara([(x0, y0, -0.12), (x0, y0, 0.12), (x1, y1, 0.12), (x1, y1, -0.12)], 'Pergamino', n=(0, 1, 0))
    for sx in (-1, 1): m.caja((sx * 0.17 - 0.016, 0, -0.125), (sx * 0.17 + 0.016, 0.03, 0.125), 'Pergamino')   # bordes enrollados
    return m

# huecos de sitio de los modelos de TRELLIS (modelos_trellis.pieza los sustituye por el modelo escalado)
def cascotes_a_sitio():
    m = M(); m.caja((-0.8, 0, -0.8), (0.8, 0.5, 0.8), 'Piedra'); return m

def cascotes_b_sitio():
    m = M(); m.caja((-1.2, 0, -1.1), (1.2, 0.9, 1.1), 'Piedra'); return m

def losa_partida_sitio():
    m = M(); m.caja((-0.55, 0, -0.55), (0.55, 0.1, 0.55), 'Piedra'); return m

def raices_sitio():
    m = M(); m.caja((-0.45, 0, -0.3), (0.45, 1.8, 0), 'Piedra'); return m

def emblema_sitio():
    m = M(); m.caja((-0.125, 0, -0.02), (0.125, 0.3, 0.02), 'Piedra'); return m

def banco_sitio():
    m = M(); m.caja((-0.95, 0, -0.275), (0.95, 0.5, 0.275), 'Piedra'); return m

def pozo_sitio():
    m = M(); m.caja((-0.85, 0, -0.85), (0.85, 1.8, 0.85), 'Piedra'); return m

def urnas_sitio():
    m = M(); m.caja((-0.45, 0, -0.175), (0.45, 0.7, 0.175), 'Piedra'); return m

def mesita_sitio():
    m = M(); m.caja((-0.3, 0, -0.3), (0.3, 0.7, 0.3), 'Piedra'); return m

def marco_gotico_sitio():
    m = M(); m.caja((-0.9, 0, -0.35), (0.9, 2.6, 0), 'Piedra'); return m

def sello_anuario_sitio():
    m = M(); m.caja((-0.22, 0, -0.05), (0.22, 0.5, 0), 'Laton'); return m

PIEZAS = {
    'SM_Marco_Gotico': marco_gotico_sitio, 'SM_Sello_Anuario': sello_anuario_sitio,
    'SM_Cascotes_A': cascotes_a_sitio, 'SM_Cascotes_B': cascotes_b_sitio, 'SM_Losa_Partida': losa_partida_sitio,
    'SM_Raices_Colgantes': raices_sitio, 'SM_Raices_Boveda': raices_sitio, 'SM_Raices_Muro': raices_sitio, 'SM_Emblema_Hufflepuff': emblema_sitio, 'SM_Emblema': emblema_sitio,
    'SM_Emblema_Gryffindor': emblema_sitio, 'SM_Emblema_Ravenclaw': emblema_sitio, 'SM_Emblema_Slytherin': emblema_sitio, 'SM_Banco_Piedra': banco_sitio, 'SM_Pozo': pozo_sitio,
    'SM_Urnas': urnas_sitio, 'SM_Mesita': mesita_sitio,
    'SM_Nota': nota,
    'SM_Sillon': sillon_sitio,
    'SM_Chimenea': chimenea_sitio,
    'SM_Troncos': troncos_sitio,
    'SM_Libreria_Obra': lambda: libreria(1.34),   # tramo de libreria de la torre de Ravenclaw (lo sustituye el de TRELLIS)
    'SM_Brasero': brasero,
    'SM_Brasero_Frio': lambda: brasero(True),
    'SM_Llamas': lambda: llamas(False),
    'SM_Fuego_Hogar': lambda: llamas(False, y0=0.06, radio=0.22),
    'SM_Llamas_Frias': lambda: llamas(True),
    'SM_Cristales_A': lambda: cristales(31),
    'SM_Cristales_B': lambda: cristales(32, 11),
    'SM_Hongos_A': lambda: hongos(41),
    'SM_Hongos_B': lambda: hongos(42, 14),
    'SM_Sarcofago': lambda: sarcofago(False, 1),
    'SM_Sarcofago_Abierto': lambda: sarcofago(True, 2),
    'SM_Trono': trono,
    'SM_Altar': altar,
    'SM_Velas_A': lambda: velas(11, 7, 0.22, 0.32),
    'SM_Velas_B': lambda: velas(12, 12, 0.32, 0.4, peana=(0.8, 0.35)),
    'SM_Velas_C': lambda: velas(13, 4, 0.12, 0.22),
    'SM_Estatua': estatua,
    'SM_Mesa_Larga': mesa_larga,
    'SM_Huesos_A': lambda: huesos(21),
    'SM_Huesos_B': lambda: huesos(22, 0.9),
    'SM_Columna_Caida': columna_tumbada,
}
RAYOS = {}   # sin haces de luz del cielo: todo es subterraneo

def libreria(ancho, alto=2.9, fondo=0.42, semilla=0):
    """Libreria de obra de pared a pared (torre de Ravenclaw): zocalo, laterales, montantes cada ~1,1 m, baldas,
    cornisa y filas de libros. Cada tramo de libros es una caja de paginas con el frente texturizado de lomos
    (M_Lomos): pocos triangulos y se ve llena. Pivote en el suelo y en el muro (z = 0), frente hacia -Z."""
    m = M(); r = random.Random(f'libreria-{semilla}'); a = ancho / 2; t = 0.05; yb, yt = 0.14, alto - 0.14
    m.caja((-a, 0, -fondo - 0.03), (a, yb, 0), 'Madera')                                   # zocalo
    m.caja((-a, yb, -0.025), (a, yt, 0), 'Madera', skip=('+z',))                            # trasera
    m.caja((-a - 0.05, yt, -fondo - 0.07), (a + 0.05, alto, 0), 'Madera', skip=('+z',))     # cornisa
    m.caja((-a - 0.02, yt - 0.06, -fondo - 0.03), (a + 0.02, yt, 0), 'Madera', skip=('+z',))
    nmod = max(1, round(ancho / 1.1)); xs = [-a + ancho * i / nmod for i in range(nmod + 1)]
    for i, x in enumerate(xs):                                                              # laterales y montantes
        x0 = x if i == 0 else (x - t if i == nmod else x - t / 2)
        m.caja((x0, yb, -fondo - (0.02 if i in (0, nmod) else 0)), (x0 + t, yt, -0.02), 'Madera', skip=('+z',))
    nb = 6; ys = [yb + (yt - yb) * k / nb for k in range(nb + 1)]
    for k, y in enumerate(ys[:-1]):
        if k: m.caja((-a + t, y - 0.03, -fondo), (a - t, y, -0.025), 'Madera', skip=('+z',))  # balda
        hueco = ys[k + 1] - 0.03 - y
        for i in range(nmod):
            x, xf = xs[i] + (t if i == 0 else t / 2), xs[i + 1] - (t if i == nmod - 1 else t / 2)
            while xf - x > 0.12:
                w = min(r.uniform(0.25, 0.8), xf - x)
                if r.random() < 0.12:                                                       # hueco con un libro caido
                    g = min(r.uniform(0.12, 0.28), xf - x); h = hueco * r.uniform(0.6, 0.8)
                    m.caja_or((x + g / 2, y + 0.03, -fondo + 0.17), (h, 0.05, 0.22), r.uniform(-8, 8), 'Lomos', rz=r.choice((-1, 1)) * r.uniform(2, 6))
                    x += g; continue
                h = hueco * r.uniform(0.78, 0.95); d = r.uniform(0.2, 0.3); zf = -fondo + r.uniform(0.02, 0.06)
                m.caja((x, y, zf), (x + w, y + h, zf + d), 'Paginas', skip=('-z', '-y', '+z'))
                u0 = r.random()
                m.cara([(x, y, zf), (x, y + h, zf), (x + w, y + h, zf), (x + w, y, zf)], 'Lomos', n=(0, 0, -1),
                       uvs=[(u0, 0), (u0, 1), (u0 + w, 1), (u0 + w, 0)])
                x += w + r.uniform(0, 0.015)
    return m
