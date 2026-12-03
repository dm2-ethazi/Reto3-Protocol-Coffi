import os
"""Plano de la mazmorra (rediseno): un gran salon central y cuatro alas con identidad propia,
unidas por pasillos con escaleras. Todo es SUBTERRANEO: no hay ventanas ni luz de fuera; la luz es fuego, velas y el brillo frio
de grietas, cristales y llamas espectrales. Cada sala se genera como una malla completa (OBJ) con sus
muros, huecos, molduras, pilares y bovedas, para que encaje sin rendijas.

  Vestibulo  : salon gotico 20x20 m, 4 pilares en haz, cruceria a 10.6 m, ventanas altas, hornacinas con estatuas.
  Gryffindor : (norte, +1.8 m) capilla / salon del trono en ruinas, tres naves, boveda derrumbada, trono en tarima.
  Hufflepuff : (este, -1.6 m) bodega-cocina con dos bovedas de canon de ladrillo, arcada central y chimenea.
  Ravenclaw  : (sur, +0.9 m) torre-biblioteca dodecagonal de 14 m con boveda de paraguas.
  Slytherin  : (oeste, -2.4 m) cripta baja de piedra oscura, nichos funerarios, sarcofagos y agua estancada.

construir() devuelve {zona: Zona}; cada Zona tiene las mallas, el decorado (por clave de prefab)
y las luces. modular.py convierte eso en prefabs MOD_<zona> y en la escena."""
import math, random, numpy as np
from geo import (M, Muro, nrm, rot, cargar_obj, arco, suelo_rect, boveda_cruceria, boveda_canon, altura_boveda, perfil_n,
                 perfil_n_der, columna_haz, columna_baja, media_columna)

T = 0.6
PUERTA = dict(w=3.2, ys=2.6, R=2.56)      # puerta grande (y perfil del pasillo)
PUERTA_CRIPTA = dict(w=2.6, ys=1.6, R=2.08)
FUEGO = (1.0, 0.62, 0.3); VELA = (1.0, 0.7, 0.42)

def ry_hacia(fx, fz):
    """Giro en Y para que el frente de un prefab (su -Z local) mire hacia (fx, fz)."""
    return round(math.degrees(math.atan2(-fx, -fz))) % 360

def r3(p): return tuple(round(float(v), 3) for v in p)

class Zona:
    def __init__(s, nombre):
        s.nombre = nombre; s.m = M(); s.extra = []; s.deco = []; s.luces = []; s.niebla = []; s.sondas = []; s.haces = []; s.grietas = []
        s.sucio = M(); _geo.SUCIEDAD = s.sucio      # los muros de esta zona dejan aqui su mugre; aqui va tambien el hollin
        # rocas, sillares y raices: no se hornean en la malla de la sala, se apuntan como instancias (Escombros.cs)
        s.esc = []; s.fantasma = []
        global _ZONA; _ZONA = s
    def d(s, p, n, pos, ry=0, esc=1.0, rx=0, pared=None, tam=None, arco=None, hollin=True):
        """pared: si el prefab se apoya en un muro, modular.py lo separa medio fondo del modelo (por defecto para estandartes, emblemas y estanterias)."""
        if pared is None: pared = p.split('_')[0] in ('estandarte', 'emblema', 'estanteria', 'estante', 'antorcha')
        s.deco.append(dict(p=p, n=n, pos=r3(pos), ry=round(ry, 2) % 360, s=esc, rx=rx, pared=pared, tam=tam, arco=arco))
        if p == 'antorcha' and hollin: s.hollin(pos, ry)   # en una columnilla la mancha plana quedaria al aire
    def hollin(s, pos, ry, ancho=1.0, alto=1.9):
        """Mancha de humo en el muro sobre una antorcha (el pivote de la antorcha esta en la cara del muro)."""
        a = math.radians(ry); f = np.array([-math.sin(a), 0, -math.cos(a)]); lado = np.array([math.cos(a), 0, -math.sin(a)])
        c = np.array(pos, float) + f * 0.014 + np.array([0, -0.15, 0])
        pts = [c - lado * ancho / 2, c - lado * ancho / 2 + [0, alto, 0], c + lado * ancho / 2 + [0, alto, 0], c + lado * ancho / 2]
        s.sucio.cara(pts, 'Hollin', n=tuple(f), uvs=[(0, 0), (0, 1), (1, 1), (1, 0)])
    def luz(s, n, pos, col, i, r, tipo='punto', rx=0, ry=0, ang=50, sombra=False, parpadeo=(0.3, 2.5)):
        s.luces.append(dict(n=n, pos=r3(pos), col=col, i=i, r=r, tipo=tipo, rx=rx, ry=ry, ang=ang, sombra=sombra, parpadeo=parpadeo))
    def en_muro(s, mu, u, y, sep=0.0):
        """Posicion en la cara de un muro (y absoluta) y giro para mirar hacia la sala."""
        return mu.p(u, y, -sep), ry_hacia(mu.din[0], mu.din[2])

def colocar(m, pieza, pos, ry):
    """Mete en la malla de la sala una pieza hecha en su marco local (pivote en el suelo, frente -Z) girada ry y movida."""
    R = rot(0, ry, 0); off = np.asarray(pos, float)
    pieza.v = [R @ np.asarray(p) + off for p in pieza.v]; pieza.vn = [R @ np.asarray(n_) for n_ in pieza.vn]
    m.unir(pieza)

ZOCALO = 0.16       # los muebles de pie contra un muro se separan lo que sobresale el zocalo (si no, la trasera lo pisa y flotan por delante)
LIBRERIA_W = 1.54   # ancho de un mueble de libreria (KIT_Pieza_Libreria_Obra, de TRELLIS, variante E) a escala 1

def librerias(z, mu, uc, ancho, y, nombre):
    """Muebles de libreria seguidos pegados al muro, centrados en uc y ocupando 'ancho' (escala uniforme, nunca mas de 1)."""
    real = ancho * ESCALA                                   # ancho que tendra el tramo cuando se agrande el mapa
    n = max(1, round(real / LIBRERIA_W)); esc = round(min(1.0, real / (n * LIBRERIA_W)), 3)
    for i in range(n):
        p, r = z.en_muro(mu, uc - ancho / 2 + (i + 0.5) * ancho / n, y, sep=ZOCALO)
        z.d('libreria_obra', f'Libreria_{nombre}_{i}', p, r, esc=esc, pared=False)

def piezas_libreria(ancho, semilla=0):
    import piezas; return piezas.libreria(ancho, semilla=semilla)

def muros_rect(x0, x1, z0, z1, y0, y1):
    return {'S': Muro((x0, z0), (x1, z0), (0, 1), y0, y1, T), 'N': Muro((x1, z1), (x0, z1), (0, -1), y0, y1, T),
            'O': Muro((x0, z1), (x0, z0), (1, 0), y0, y1, T), 'E': Muro((x1, z0), (x1, z1), (-1, 0), y0, y1, T)}

def u_de(lado, x0, x1, z0, z1, v):
    return {'S': v - x0, 'N': x1 - v, 'O': z1 - v, 'E': v - z0}[lado]

def comprobar_hueco(mu, h, techo, nombre):
    """Que el hueco quede por debajo de la boveda en la cara del muro. techo(u) -> altura absoluta."""
    a = h['w'] / 2
    for k in range(21):
        u = h['u'] - a + 2 * a * k / 20
        top = mu.tope(h, u)
        assert top < techo(u) - 0.05, f'{nombre}: el hueco en u={u:.2f} ({top:.2f}) toca la boveda ({techo(u):.2f})'

def esquinas(m, x0, x1, z0, z1, y0, y1, r=0.22):
    for x, z, sx, sz in ((x0, z0, 1, 1), (x1, z0, -1, 1), (x1, z1, -1, -1), (x0, z1, 1, -1)):
        m.prisma(x + sx * r * 0.55, z + sz * r * 0.55, y0 + 0.4, y1 - 0.3, r, r, 10, 'Piedra', tapas=(False, False))
        m.caja((min(x, x + sx * 0.6), y0, min(z, z + sz * 0.6)), (max(x, x + sx * 0.6), y0 + 0.4, max(z, z + sz * 0.6)), 'Piedra')
        m.caja((min(x, x + sx * 0.62), y1 - 0.3, min(z, z + sz * 0.62)), (max(x, x + sx * 0.62), y1, max(z, z + sz * 0.62)), 'Piedra')

import glob as _glob, os as _os
import geo as _geo
_DIR_ROCAS = _os.path.join(_os.path.dirname(_os.path.abspath(__file__)), 'rocas')
ROCAS = [cargar_obj(f) for f in sorted(_glob.glob(_os.path.join(_DIR_ROCAS, 'roca_*.obj')))]
SILLARES = [cargar_obj(f) for f in sorted(_glob.glob(_os.path.join(_DIR_ROCAS, 'sillar_*.obj')))]
RAICES = [cargar_obj(f) for f in sorted(_glob.glob(_os.path.join(_DIR_ROCAS, 'raiz_*.obj')))]
CATALOGO = ROCAS + SILLARES + RAICES          # indice de malla en Escombros.cs (modular.py crea un OBJ LOD0/LOD1 de cada una)
_IDX = {id(mm): k for k, mm in enumerate(CATALOGO)}
_ZONA = None

def poner(malla, pos, ry=0.0, esc=1.0, mat='Roca', rx=0.0, rz=0.0):
    """Coloca una roca, sillar o raiz de la coleccion. Antes se copiaba dentro de la malla de la sala (110.000 caras
    por sala); ahora se apunta como instancia y Escombros.cs la dibuja con GPU instancing, LOD y descarte por distancia.
    Sus vertices se guardan aparte para que sitio_libre() siga esquivandola."""
    z = _ZONA; p = np.asarray(pos, float)
    # sillares y ladrillos sueltos fuera (Ivan, dic. 2026: se metian unos en otros): se sigue apuntando su hueco
    # (fantasma) para que sitio_libre() y el resto de la sala no cambien de sitio
    if not SILLARES_SUELTOS and any(malla is s_ for s_ in SILLARES):
        z.fantasma.append(malla['v'] * esc @ rot(rx, ry, rz).T + p); return
    z.esc.append(dict(k=_IDX[id(malla)], mat=mat, pos=r3(p), rot=(round(float(rx), 2), round(float(ry), 2) % 360, round(float(rz), 2)), esc=round(float(esc), 4)))
    z.fantasma.append(malla['v'] * esc @ rot(rx, ry, rz).T + p)

def charcos(rng, y, sitios):
    """Charcos poco profundos sobre la losa (1 cm): agua negra que refleja y suena al pisarla.
    sitios: [(x, z, radio)]. Forma irregular hecha con triangulos desde el centro."""
    m = M()
    for cx, cz, r in sitios:
        n = 18; fase = [rng.uniform(0, 6.3) for _ in range(3)]
        rad = [r * (1 + 0.18 * math.sin(2 * a + fase[0]) + 0.1 * math.sin(3 * a + fase[1]) + 0.05 * math.sin(5 * a + fase[2]))
               for a in (k * math.tau / n for k in range(n))]
        borde = [(cx + rad[k] * math.cos(k * math.tau / n), y + 0.01, cz + rad[k] * 0.75 * math.sin(k * math.tau / n)) for k in range(n)]
        for k in range(n):
            m.cara([(cx, y + 0.01, cz), borde[k], borde[(k + 1) % n]], 'AguaCharco', n=(0, 1, 0))
    return m

def tarima_madera(m, rng, x0, x1, z0, z1, y, ancho=0.22):
    """Suelo de tablones (2 cm sobre la losa) con juntas finas y tablas de largo desigual."""
    zz = z0
    while zz < z1 - 0.05:
        zb = min(zz + ancho, z1); xx = x0
        while xx < x1 - 0.05:
            xb = min(xx + rng.uniform(1.2, 2.6), x1)
            m.caja((xx + 0.004, y, zz + 0.004), (xb - 0.004, y + 0.02 + rng.uniform(-0.003, 0.003), zb - 0.004), 'Madera')
            xx = xb
        zz = zb

def sitio_libre(z, x, zz, mx, mz, y, alto=1.8, ry=0.0, max_r=1.6):
    """Busca, en espiral desde (x, zz), un sitio donde una pieza de media planta (mx, mz) girada ry no toque
    la malla de la sala (escombros, raices, zocalos, muros) ni otro decorado. Devuelve (x, zz)."""
    import numpy as _np
    V = _np.vstack([_np.array(z.m.v, float)] + z.fantasma)   # la sala y las rocas/raices colocadas como instancias
    a = math.radians(ry); ca, sa = math.cos(a), math.sin(a)
    sel = V[(V[:, 1] > y + 0.03) & (V[:, 1] < y + alto)]
    otros = [(d['pos'][0], d['pos'][2]) for d in z.deco]
    def ok(px, pz):
        d = sel[:, [0, 2]] - (px, pz)
        u = d[:, 0] * ca - d[:, 1] * sa; w = d[:, 0] * sa + d[:, 1] * ca
        if ((abs(u) < mx + 0.05) & (abs(w) < mz + 0.05)).any(): return False
        return all(math.hypot(px - ox, pz - oz) > max(mx, mz) + 0.45 for ox, oz in otros)
    for r in [0.0] + [0.15 * k for k in range(1, int(max_r / 0.15) + 1)]:
        for k in range(max(1, int(r * 40))):
            t_ = k / max(1, int(r * 40)) * math.tau
            px, pz = x + r * math.cos(t_), zz + r * math.sin(t_)
            if ok(px, pz): return round(px, 2), round(pz, 2)
    print('AVISO sin sitio libre para pieza en', x, zz); return x, zz

RAICES_ALTO = 1.8   # alto del modelo de raices de TRELLIS (SM_Raices_Colgantes) a escala 1

def _nombre(z, base):
    z.cuenta = getattr(z, 'cuenta', {}); z.cuenta[base] = z.cuenta.get(base, 0) + 1
    return f'{base}_{z.cuenta[base]}'

def raiz(m, rng, mu, u, y_arriba, esc=1.0):
    """Raices de TRELLIS que asoman por arriba y cuelgan pegadas a la cara del muro (antes, mallas hechas por codigo)."""
    z = _ZONA; e = round(0.75 * esc, 3)
    # el modelo de muro (0,5 de ancho por 1 de alto) no puede caer delante de un hueco: se corre al lado libre mas cercano
    medio = 0.5 * RAICES_ALTO * e * 0.5 + 0.35
    for _ in range(8):
        h = next((h for h in mu.huecos if abs(u - h['u']) < h['w'] / 2 + medio), None)
        if h is None: break
        izq, der = h['u'] - h['w'] / 2 - medio, h['u'] + h['w'] / 2 + medio
        u = izq if abs(u - izq) <= abs(u - der) and izq > medio else der
    # tierra con raices que ha entrado por una grieta y se derrama al pie del muro (escaneo real de Sketchfab, CC-BY;
    # las de TRELLIS colgadas del muro no pegaban). El escaneo mide 2,3 x 1,6 m y unos 40 cm de alto.
    p = mu.p(u, mu.y0, -0.75)
    z.d('raices_escaneo', _nombre(z, 'Raices'), (p[0], mu.y0, p[2]), ry_hacia(mu.din[0], mu.din[2]) + (u * 37) % 30 - 15, esc=round(0.85 + 0.3 * ((u * 13) % 1), 3), pared=False)

def raices_colgando(m, rng, cx, cz, y, radio, n):
    """Raices que cuelgan del borde de una boveda hundida (una o dos, segun el tamano del hueco)."""
    z = _ZONA
    for k in range(min(n, 2)):
        a = k * math.pi + rng.uniform(-0.4, 0.4); e = round(rng.uniform(0.6, 0.8), 3)
        z.d('raices_boveda', _nombre(z, 'Raices'), (cx + radio * 0.8 * math.cos(a), y - RAICES_ALTO * e, cz + radio * 0.8 * math.sin(a)),
            math.degrees(-a) + 90, esc=e, pared=False)


class Apoyo:
    """Altura del suelo mas los escombros ya colocados (rejilla de 10 cm): cada piedra nueva se apoya en lo que tiene debajo."""
    def __init__(s, y, cono=None):
        s.y = y; s.h = {}
        s.cono = cono   # (cx, cz, R, H): perfil de monton; ninguna piedra apoya por encima de y + H * (1 - d / R)
    def _celdas(s, x, z, r):
        k = max(1, int(r / 0.1))
        for i in range(-k, k + 1):
            for j in range(-k, k + 1):
                if i * i + j * j <= k * k: yield (round(x / 0.1) + i, round(z / 0.1) + j)
    def alto(s, x, z, r): return max([s.h.get(cl, s.y) for cl in s._celdas(x, z, r)] + [s.y])
    def poner(s, x, z, r, top):
        for cl in s._celdas(x, z, r): s.h[cl] = max(s.h.get(cl, s.y), top)

def piedra(m, rng, apoyo, x, zz, tam, mat='Roca', sillar=False, hundir=0.2):
    """Una roca o un sillar roto (modelados en Blender) apoyado sobre el suelo o sobre otras piedras."""
    malla = rng.choice(SILLARES if sillar else ROCAS)
    esc = tam / max(2 * malla['radio'], 0.1); r = malla['radio'] * esc; h = malla['alto'] * esc
    base = apoyo.alto(x, zz, r * 0.5)
    if apoyo.cono:   # monton natural (cono tendido), no torres: si se apilaria demasiado alto, rueda hacia fuera
        cx, cz, R, H = apoyo.cono
        for _ in range(12):
            d = math.hypot(x - cx, zz - cz)
            if base <= apoyo.y + H * max(0.0, 1 - d / R) + 0.05: break
            k = (d + 0.14) / max(d, 1e-3) if d > 1e-3 else 1.0
            if d <= 1e-3: x += 0.14
            else: x, zz = cx + (x - cx) * k, cz + (zz - cz) * k
            base = apoyo.alto(x, zz, r * 0.5)
    y = base - hundir * h
    poner(malla, (x, y, zz), ry=rng.uniform(0, 360), esc=esc, mat=mat, rx=rng.uniform(-7, 7), rz=rng.uniform(-7, 7))
    apoyo.poner(x, zz, r * 0.75, y + h)

CASCOTES_TRELLIS = True   # cascotes de TRELLIS en lugar de piedras sueltas (Ivan, dic. 2026: los escombros por codigo se veian mal)

def ruina(m, rng, cx, cz, y, radio, n, mat='Piedra', losas=0, apoyo=None):
    """Cascotes alrededor de (cx, cz): un monton de TRELLIS (SM_Cascotes_A) a la medida y, si se piden, una losa partida.
    Con apoyo (dentro de un derrumbe) no pone nada: el monton grande ya lo pone derrumbe_techo."""
    if CASCOTES_TRELLIS:
        if apoyo is not None: return
        z = _ZONA
        z.d('cascotes_a', _nombre(z, 'Cascotes'), (cx, y, cz), rng.uniform(0, 360), esc=round(max(0.35, radio * 2 / 1.6), 3))
        if losas: rng.uniform(0, 360)   # sin losa partida (Ivan, dic. 2026); se gasta el mismo numero para no mover la sala
        return
    apoyo = apoyo or Apoyo(y, cono=(cx, cz, radio * 1.4, 0.2 + 0.25 * radio))
    for k in range(n):
        a = rng.random() * math.tau; d = radio * math.sqrt(rng.random())
        piedra(m, rng, apoyo, cx + d * math.cos(a), cz + d * math.sin(a), rng.uniform(0.22, 0.55),
               mat if k % 3 == 0 else 'Roca', sillar=k % 3 == 0)
    for _ in range(losas):
        a = rng.random() * math.tau; d = radio * 0.8 * math.sqrt(rng.random())
        m.caja_or((cx + d * math.cos(a), y + 0.03, cz + d * math.sin(a)), (rng.uniform(0.5, 0.9), 0.08, rng.uniform(0.4, 0.7)),
                  rng.uniform(0, 90), 'Losa', rx=rng.uniform(-5, 5), rz=rng.uniform(-5, 5))

LOSAS_SUELTAS = False

def losas_rotas(m, rng, x0, x1, z0, z1, y, n, evita=()):
    """Losas levantadas o hundidas sueltas por el suelo (relieve de 2-5 cm, no molesta al andar).
    Desactivado: se veian como parches con relieve encima del suelo (Ivan, dic. 2026)."""
    if not LOSAS_SUELTAS: return
    k = 0
    while k < n:
        x, z = rng.uniform(x0, x1), rng.uniform(z0, z1)
        if any(f(x, z) for f in evita): continue
        m.caja_or((x, y - 0.01, z), (rng.uniform(0.6, 1.0), 0.06, rng.uniform(0.45, 0.66)), rng.choice((0, 90)) + rng.uniform(-6, 6),
                  'Losa', rx=rng.uniform(-3, 3), rz=rng.uniform(-3, 3))
        k += 1

def arcadas_ciegas(mu, m, ua, ub, y_base, alto, n=2, mat='Piedra'):
    """n arcos ciegos repartidos en el tramo [ua, ub] del muro (alturas relativas al pie del muro)."""
    ancho = (ub - ua) / n
    for k in range(n):
        uc = ua + ancho * (k + 0.5); w = ancho - 0.35
        if w < 0.6: continue
        mu.arco_ciego(m, uc, w, y_base, y_base + alto, R=w * 0.75, mat=mat)


# ---------------------------------------------------------------- ruina: derrumbes, brechas, grietas
FRIA = (0.42, 0.62, 1.0)    # brillo frio (grietas, cristales): muy tenue, la luz de verdad es la del fuego

# ---------------------------------------------------------------- progreso: llaves aladas y jaulas (Scripts/Juego)
def llaves(z, casa, n, escondidas=()):
    """Llaves aladas de una casa (LlaveAlada.cs): n que revolotean por la sala (su zona de vuelo es la sonda de reflejos
    que las contiene, asi que se llama despues de z.sondas.append) y las escondidas en un cofre o sello (salen al abrirlo)."""
    c, t = z.sondas[-1]
    for k in range(n):
        a = k * math.tau / n + 0.4
        z.d('llave_alada', f'Llave_{casa}_{k}', (c[0] + 0.25 * t[0] * math.cos(a), c[1], c[2] + 0.25 * t[2] * math.sin(a)), 0)
    for j, p in enumerate(escondidas): z.d('llave_alada', f'Llave_{casa}_{n + j}', p, 0)

def jaula(z, casa, x, zz, y):
    """Jaula colgante con el emblema de la casa dentro (JaulaEmblema.cs): sube cuando caen todas sus llaves.
    Se busca un sitio despejado cerca (sin escombros, columnas ni muebles debajo)."""
    x, zz = sitio_libre(z, x, zz, 0.7, 0.7, y, alto=2.2, max_r=3.5)
    z.d('jaula', f'Jaula_{casa}', (x, y + 0.75, zz), 0)
    z.d(f'emblema_{casa}', f'Emblema_{casa}', (x, y + 0.95, zz), 0)

SILLARES_SUELTOS = False   # montones de sillares/ladrillos sueltos (Escombros.cs); fuera desde dic. 2026

def rocas(m, rng, cx, cz, y0, y1, rx, rz, n, tam=(0.5, 1.3), mat='Roca', apoyo=None, sillar=False):
    """Piedras en una elipse. Con apoyo: amontonadas sobre el suelo/escombros. Sin apoyo: encajadas entre y0 e y1 (tapon de un hueco)."""
    for _ in range(n):
        a = rng.random() * math.tau; d = math.sqrt(rng.random()); x, zz = cx + rx * d * math.cos(a), cz + rz * d * math.sin(a)
        s = rng.uniform(*tam)
        if apoyo is not None: piedra(m, rng, apoyo, x, zz, s, mat, sillar=sillar)
        else:
            malla = rng.choice(ROCAS); esc = s / max(2 * malla['radio'], 0.1)
            poner(malla, (x, rng.uniform(y0, y1), zz), ry=rng.uniform(0, 360), esc=esc, mat=mat, rx=rng.uniform(-40, 40), rz=rng.uniform(-40, 40))
    if sillar and apoyo is not None and not SILLARES_SUELTOS:   # en lugar del monton de sillares, cascotes de TRELLIS
        z = _ZONA; z.d('cascotes_a', _nombre(z, 'Cascotes'), (cx, apoyo.y, cz), (cx * 37.0 + cz * 11.0) % 360, esc=round(max(0.35, max(rx, rz) * 2 / 1.6), 3))

def derrumbe_techo(z, m, rng, cx, cz, rx, rz, y_hueco, y_suelo, nombre):
    """Boveda hundida: el hueco queda taponado por roca (no se ve cielo) y debajo, el monton de lo que cayo."""
    m.caja((cx - rx - 1.2, y_hueco + 2.6, cz - rz - 1.2), (cx + rx + 1.2, y_hueco + 3.4, cz + rz + 1.2), 'Roca')
    for capa in range(3):                      # tapon encajado en el hueco, de la boveda hacia arriba (pocas rocas grandes)
        rocas(m, rng, cx, cz, y_hueco - 0.15 + capa * 0.8, y_hueco + 0.45 + capa * 0.8, rx * 1.1, rz * 1.1, 8, (1.0, 1.7))
    raices_colgando(m, rng, cx, cz, y_hueco - 0.1, max(rx, rz) * 0.9, 3)
    # lo que cayo: un monton grande de TRELLIS, dos pequenos alrededor y una losa partida
    r = max(rx, rz)
    z.d('cascotes_b', f'Cascotes_{nombre}', (cx, y_suelo, cz), rng.uniform(0, 360), esc=round(min(r * 2.2 / 2.4, 1.5), 3))   # mas grande se ve la textura estirada
    for k in range(2):
        a = rng.uniform(0, math.tau)
        z.d('cascotes_a', f'Cascotes_{nombre}_{k}', (cx + r * 1.25 * math.cos(a), y_suelo, cz + r * 1.25 * math.sin(a)), rng.uniform(0, 360), esc=round(r * 0.55, 3))
    a = rng.uniform(0, math.tau)
    rng.uniform(0, 360)   # sin losa partida (Ivan, dic. 2026)

GRIETAS_DECAL = 4   # tiras del atlas de grietas.py (T_Grieta_Albedo): cada una 0,55 x 2,2 m, alto = 4 x ancho

def grieta(mu, m, rng, u, y, n=7, mat='Grieta', ancho=0.045, sube=True):
    """Grieta sobre la cara de un muro (y absoluta): un decal (Materiales/Decals/M_Grieta_Decal) que se proyecta
    contra el muro, con el alto del zigzag de antes. Se siguen sacando los mismos numeros de rng que cuando era una
    malla, para no mover el resto de la sala."""
    us, ys = [], []; uu = u; yy = y
    for i in range(n):
        us.append(uu); ys.append(yy); uu += rng.uniform(-0.32, 0.32); yy += rng.uniform(0.15, 0.38) * (1 if sube else -1)
    rng.randrange(2, n - 2)
    for i in range(3): rng.uniform(0.15, 0.3); rng.choice((-1, 1)); rng.uniform(0.1, 0.3)
    alto = max(1.0, (max(ys) - min(ys)) * 1.15); uc, yc = (min(us) + max(us)) / 2, (min(ys) + max(ys)) / 2
    p = mu.p(uc, yc, -0.10)   # la caja empieza 10 cm delante: cruza las impostas que sobresalen del muro
    tira = int(abs(p[0] * 7.31 + p[1] * 3.17 + p[2] * 5.53) * 10) % GRIETAS_DECAL   # variante fija por sitio, sin tocar rng
    _ZONA.grietas.append(dict(pos=r3(p), ry=ry_hacia(mu.din[0], mu.din[2]), alto=round(alto, 2), ancho=round(alto / 4, 2), tira=tira))

def brecha(z, mu, m, rng, u, ancho, alto, nombre, luz=True, y_rel=0.0):
    """Boquete en el muro que deja ver la roca de detras, con piedras asomando y cascotes delante.
    Si luz: una veta de la roca brilla en azul tenue (la unica luz fria del subterraneo)."""
    mu.hueco(u=u, w=ancho, yb=y_rel, ys=y_rel + alto * 0.6, R=ancho * 0.55, tipo='nicho', fondo=0.56, mat_fondo='Roca')
    y0 = mu.y0 + y_rel
    ap = Apoyo(y0)
    for k in range(4):                         # roca madre que empuja desde detras del muro y asoma con volumen
        uu = u + rng.uniform(-ancho * 0.3, ancho * 0.3); yy = y0 + rng.uniform(0.3, alto * 0.75)
        malla = rng.choice(ROCAS); s = rng.uniform(1.1, 1.7); esc = s / (2 * malla['radio'])
        poner(malla, mu.p(uu, yy - malla['alto'] * esc * 0.5, rng.uniform(0.35, 0.65)), ry=rng.uniform(0, 360), esc=esc, mat='Roca', rx=rng.uniform(-30, 30), rz=rng.uniform(-30, 30))
    for sg in (-1, 1):                         # sillares medio sueltos en los bordes del hueco
        for k in range(2):
            yy = y0 + alto * rng.uniform(0.15, 0.8); pu = mu.p(u + sg * (ancho / 2 + rng.uniform(-0.1, 0.15)), yy, rng.uniform(-0.05, 0.25))
            mm = rng.choice(SILLARES); e2 = rng.uniform(0.45, 0.65) / (2 * mm['radio'])
            poner(mm, pu, ry=ry_hacia(mu.din[0], mu.din[2]) + rng.uniform(-25, 25), esc=e2, mat='Piedra', rx=rng.uniform(-15, 15), rz=rng.uniform(-20, 20))
    raiz(m, rng, mu, u + rng.uniform(-0.3, 0.3), y0 + alto * 0.95, esc=0.8)
    for k in range(6):                         # roca suelta dentro del boquete, amontonada desde su fondo
        uu = u + rng.uniform(-ancho / 2 + 0.25, ancho / 2 - 0.25); p = mu.p(uu, y0, rng.uniform(0.05, 0.45))
        piedra(m, rng, ap, p[0], p[2], rng.uniform(0.35, 0.75), 'Roca' if k % 3 else 'PiedraOscura', sillar=k % 3 == 0)
    pf = mu.p(u, y0, -0.8)
    rocas(m, rng, pf[0], pf[2], 0, 0, 0.7, 0.7, 4, (0.45, 0.75), apoyo=ap)
    ruina(m, rng, pf[0], pf[2], y0, 1.2, 7, losas=2, apoyo=ap)
    for sg in (-1, 1): grieta(mu, m, rng, u + sg * (ancho / 2 + 0.1), y0 + alto * 0.7, n=6)
    if luz:
        pts = []; uu = u - ancho * 0.3; yy = y0 + 0.4
        for i in range(8):
            pts.append(mu.p(uu, yy, 0.52)); uu += ancho * 0.6 / 7 + rng.uniform(-0.1, 0.1); yy += rng.uniform(0.05, 0.3)
        m.barrido(pts, [mu.din] * 8, 0.09, 0.05, 'GrietaLuz', off=0.0)
        p = mu.p(u, y0 + 1.0, -0.35)
        z.luz(f'Luz_Grieta_{nombre}', p, FRIA, 0.4, 3, parpadeo=(0.12, 0.6))
        # (sin haz de luz fria: la sala solo se ilumina con fuego)
        if False: z.haces.append(dict(pos=r3(mu.p(u, y0 + alto * 0.5, 0.45)), ry=round(math.degrees(math.atan2(mu.din[0], mu.din[2])), 1), ancho=round(ancho * 0.7, 2), alto=round(alto * 0.6, 2)))

COLUMNAS_CAIDAS = False

def columna_caida(m, rng, x, zz, y, largo, r, yaw, trozos=3, mat='Piedra', z=None):
    """Fuste caido y partido en tambores. Con z, se pone el modelo (KIT_Pieza_Columna_Caida, de TRELLIS) escalado al
    largo pedido; sin z, se mete en la malla de la sala hecho con prismas.
    Desactivada: a Ivan no le convencia el modelo (dic. 2026)."""
    if not COLUMNAS_CAIDAS: return
    if z is not None:
        z.n_col = getattr(z, 'n_col', 0) + 1
        z.d('columna_caida', f'Columna_Caida_{z.n_col}', (x + math.sin(math.radians(yaw)) * largo / 2, y, zz + math.cos(math.radians(yaw)) * largo / 2),
            yaw - 90, esc=round(largo / 3.4, 3))
        return
    t = 0.0; seg = largo / trozos
    for i in range(trozos):
        c = M(); c.prisma(0, 0, 0, seg * 0.95, r, r * 0.97, 10, mat)
        R = rot(90 + rng.uniform(-4, 4), yaw + rng.uniform(-14, 14))
        off = np.array([x, y + r * 0.95, zz]) + rot(0, yaw) @ np.array([0, 0, t])
        c.v = [R @ np.asarray(p) + off for p in c.v]; c.vn = [R @ np.asarray(n_) for n_ in c.vn]
        m.unir(c); t += seg + rng.uniform(0.05, 0.4)

def nervio_caido(m, rng, x, zz, y, yaw, R=1.7, ang=75, mat='Piedra'):
    """Trozo de nervio (arco roto) tirado en el suelo."""
    a0 = math.radians(yaw); pts = []
    for i in range(9):
        a = a0 + math.radians(ang) * i / 8; pts.append(np.array([x + R * math.cos(a), y + 0.01, zz + R * math.sin(a)]))
    m.barrido(pts, [(0, 1, 0)] * 9, 0.32, 0.27, mat)
    rocas(m, rng, x, zz, 0, 0, R, R, 3, (0.25, 0.4), 'Piedra', apoyo=Apoyo(y), sillar=True)

def bahias(us):
    return list(zip(us[:-1], us[1:]))

def caja_eje(m, A, d, s, t0, t1, u0, u1, y0, y1, mat):
    def p(t, u, y): return (A[0] + d[0] * t + s[0] * u, y, A[1] + d[1] * t + s[1] * u)
    m.caja8([p(t1 if i & 1 else t0, u1 if i & 4 else u0, y1 if i & 2 else y0) for i in range(8)], mat)

REJA_W, REJA_H = 3.05, 3.28   # rastrillo de TRELLIS (Modelos/Mobiliario/rastrillo) a escala 1

def pasillo(z, nombre, A, B, ancho, ya, yb, t1, t2, perfil, antorchas=(), reja=None, mat='Piedra', mat_boveda=None, bloqueo=None, semilla=0):
    """Pasillo de A a B (puntos xz en las caras exteriores de los muros de las salas que une).
    El suelo pasa de ya a yb con escalones entre t1 y t2 (huella ~0.4, tabica <= 0.18)."""
    m = M(); A = np.array(A, float); B = np.array(B, float); L = float(np.linalg.norm(B - A)); d = (B - A) / L
    s = np.array([d[1], -d[0]]); a = ancho / 2; ys, R = perfil['ys'], perfil['R']
    dy = yb - ya; n = max(1, math.ceil(abs(dy) / 0.18 - 1e-6)) if abs(dy) > 1e-6 else 0
    ybajo = min(ya, yb) - 0.35
    # el suelo del pasillo empieza y acaba en la cara exterior de los muros: el de cada sala ya llega hasta ahi
    # (antes se metia por el hueco y se solapaba con el de la sala a la misma altura: parpadeo y junta fea)
    caja_eje(m, A, d, s, 0.0, t1, -a - 0.05, a + 0.05, ybajo, ya, 'Losa')
    for i in range(n):
        ta, tb = t1 + (t2 - t1) * i / n, t1 + (t2 - t1) * (i + 1) / n
        caja_eje(m, A, d, s, ta, tb, -a - 0.05, a + 0.05, ybajo, ya + dy * (i + 1) / n, 'Losa')
    caja_eje(m, A, d, s, t2 if n else t1, L, -a - 0.05, a + 0.05, ybajo, yb, 'Losa')
    def ysuelo(t):
        if t <= t1: return ya
        if t >= t2: return yb
        return ya + dy * (t - t1) / (t2 - t1)
    top = max(ya, yb) + ys + arco(0, a, R) + 0.6
    lados = []
    for sg in (-1, 1):
        P0 = A + s * sg * a; P1 = B + s * sg * a
        mu = Muro((P0[0], P0[1]), (P1[0], P1[1]), (-sg * s[0], -sg * s[1]), ybajo, top, T)
        mu.construir(m, mat)
        # sin zocalo ni mamperlanes: parecian bordillos de acera a lo largo del pasillo (Ivan, dic. 2026)
        lados.append(mu)
    nf = max(1, int(L // 2.6)); fajones = [L * i / (nf + 1) for i in range(1, nf + 1)]
    boveda_canon(m, A, B, ancho, ysuelo, ys, R, nt=max(8, int(L * 2)), ns=14, mat=mat_boveda or ('Boveda' if mat == 'Piedra' else mat), fajones=fajones)
    for mu in lados:   # pilastra bajo cada fajon, con basa y capitel
        for tf in fajones:
            yf = ysuelo(tf)
            mu.caja(m, tf - 0.2, tf + 0.2, ybajo, yf + ys - 0.12, -0.12, 0.02, mat)
            mu.caja(m, tf - 0.26, tf + 0.26, yf + ys - 0.14, yf + ys + 0.02, -0.18, 0.02, mat)
            mu.caja(m, tf - 0.24, tf + 0.24, ybajo, yf + 0.12, -0.14, 0.02, mat)   # basa baja de la pilastra
    # impostas a la altura del arranque, siguiendo el suelo por tramos
    for mu in lados:
        for t0_, t1_ in ((0, t1), (t2 if n else t1, L)):
            if t1_ - t0_ > 0.2:
                mu.caja(m, t0_, t1_, ysuelo(t0_) + ys - 0.1, ysuelo(t0_) + ys + 0.05, -0.12, 0.02, mat)
    juntas = [0.0] + fajones + [L]; medios = [(p + q) / 2 for p, q in zip(juntas[:-1], juntas[1:])]
    for k, (t, lado) in enumerate(antorchas):
        mu = lados[0 if lado < 0 else 1]
        t = min(medios, key=lambda q: abs(q - t))          # en el centro del tramo entre dos arcos
        pos, ry = z.en_muro(mu, t, ysuelo(t) + min(2.0, ys - 0.6))
        z.d('antorcha', f'Antorcha_{nombre}_{k}', pos, ry)
    if reja is not None:
        tr, casa = reja; yr = ysuelo(tr)
        # el rastrillo mide REJA_W x REJA_H: el mayor tamano (escala uniforme) que entra bajo el arco
        prop = REJA_H / REJA_W; x = a
        while x > 0.3 and prop * 2 * x > ys + arco(x, a, R) - 0.1: x -= 0.02
        esc_r = round(2 * x / REJA_W, 3); w_r, h_r = REJA_W * esc_r, REJA_H * esc_r
        # muro de cierre de 30 cm con un hueco rectangular justo a la medida de la reja
        P0 = A + d * tr + s * (-a - 0.05); P1 = A + d * tr + s * (a + 0.05)
        cierre = Muro((P0[0], P0[1]), (P1[0], P1[1]), (-d[0], -d[1]), yr - 0.05, yr + ys + arco(0, a, R) + 0.4, 0.3)
        cierre.hueco(u=a + 0.05, w=w_r + 0.06, ys=h_r + 0.09, R=None, tipo='paso', marco=False)
        cierre.construir(m, mat)
        cierre.caja(m, a + 0.05 - w_r / 2 - 0.25, a + 0.05 + w_r / 2 + 0.25, yr + h_r + 0.04, yr + h_r + 0.24, -0.08, 0.38, mat)   # dintel
        c = A + d * (tr + 0.15)
        z.d('reja', f'Reja_{casa}', (c[0], yr, c[1]), ry_hacia(d[0], d[1]), esc=esc_r)
    rng = random.Random(f'pasillo-{nombre}-{semilla}')
    def wp(t, u, y_): return (A[0] + d[0] * t + s[0] * u, y_, A[1] + d[1] * t + s[1] * u)
    for t in (max(t1 * 0.6, 1.9), (t2 + L) / 2 if L - t2 > 1.0 else max(t1 * 0.85, 2.0)):          # cascotes al pie de los muros (lejos de la reja)
        sg = rng.choice((-1, 1)); p = wp(t, sg * (a - 0.35), 0)
        ruina(m, rng, p[0], p[2], ysuelo(t), 0.35, 4)
    for mu in lados:
        tg = rng.uniform(1, L - 1); grieta(mu, m, rng, tg, ysuelo(tg) + 1.0, n=6)
    if bloqueo is not None:   # medio pasillo hundido: queda un paso de ~1.5 m pegado al otro muro
        tb, sg = bloqueo; bw = ancho - 1.5; yb_ = ysuelo(tb)
        pm = wp(tb, sg * (a - 0.1), yb_)                                 # monton apoyado en el muro, bajando hacia el paso
        ap = Apoyo(yb_, cono=(pm[0], pm[2], bw + 0.9, 1.7))
        for capa, (n_, tam_) in enumerate(((10, (0.75, 1.15)), (8, (0.45, 0.8)), (4, (0.3, 0.55)))):
            for k in range(n_):
                prof_ = rng.uniform(0, bw) * (1 - 0.25 * capa)       # mas alto junto al muro, bajando hacia el paso
                p = wp(tb + rng.uniform(-1.1, 1.1), sg * (a - 0.2) - sg * prof_, yb_)
                piedra(m, rng, ap, p[0], p[2], rng.uniform(*tam_), 'Roca' if k % 3 else (mat_boveda or mat), sillar=k % 3 == 0)
        pc = wp(tb + 1.6, sg * (a - 0.9), yb_)
        nervio_caido(m, rng, pc[0], pc[2], yb_, math.degrees(math.atan2(d[1], d[0])) + 200, R=1.4, ang=60)
    z.extra.append((f'SM_Pasillo_{nombre}', m, True))   # una zona puede tener varios pasillos
    return lados, ysuelo

# ---------------------------------------------------------------- vestibulo
def vestibulo():
    z = Zona('Vestibulo'); m = z.m; rng = random.Random('vestibulo')
    x0, x1, z0, z1, y = -10, 10, -10, 10, 0.0
    xs = zs = [-10, -10 / 3, 10 / 3, 10]; ys, alz = 6.0, 4.6
    suelo_rect(m, x0 - T, x1 + T, z0 - T, z1 + T, y)
    mu = muros_rect(x0, x1, z0, z1, y, y + ys + alz + 0.8)
    for lado in 'NSEO':
        mu[lado].hueco(u=10, tipo='paso', **(PUERTA_CRIPTA if lado == 'O' else PUERTA))
    brecha(z, mu['O'], m, rng, 16.6, 2.3, 3.1, 'Salon_O')                 # boquete en el muro oeste
    hornacinas = []
    for lado in 'NS':
        for uc in (20 / 6, 20 - 20 / 6):
            hornacinas.append((lado, uc, mu[lado].hueco(u=uc, w=1.7, yb=0.55, ys=3.2, R=1.3, tipo='nicho', fondo=0.48)))
    for lado, w_ in mu.items():
        techo = lambda u, w_=w_: altura_boveda(xs, zs, y + ys, alz, *(lambda p: (p[0], p[2]))(w_.p(u, 0, 0)))
        for h in w_.huecos: comprobar_hueco(w_, h, techo, f'Vestibulo {lado}')
        w_.construir(m)
        w_.moldura(m, y, 0.35, 0.14); w_.moldura(m, y + 0.35, 0.08, 0.08)
        w_.moldura(m, y + 4.45, 0.2, 0.16)                       # imposta del triforio
        w_.moldura(m, y + ys - 0.12, 0.22, 0.2)                  # cornisa
        # sin lancetas ni arquillos ciegos: bajo tierra parecian ventanas tapiadas sin sentido (Ivan, dic. 2026)
        for k, g in enumerate((20 / 3, 40 / 3)):
            media_columna(w_, m, g, y, y + ys, r=0.24)
    esquinas(m, x0, x1, z0, z1, y, y + ys)
    for px in (-10 / 3, 10 / 3):
        for pz in (-10 / 3, 10 / 3): columna_haz(m, px, pz, y, y + ys, r=0.55)
    hundido = lambda x, zz: ((x + 6.7) / 1.5) ** 2 + ((zz - 5.6) / 1.5) ** 2 < 1.0
    boveda_cruceria(m, xs, zs, y + ys, alz, Rn=1.5, n=10, huecos=(hundido,))
    derrumbe_techo(z, m, rng, -6.7, 5.6, 1.5, 1.5, altura_boveda(xs, zs, y + ys, alz, -6.7, 5.6) - 0.3, y, 'Boveda_NO')
    nervio_caido(m, rng, -8.3, 2.6, y, 20)
    z.d('nota', 'Nota_Inicio', (-3.6, y, 2.4), 200)      # progreso: el pergamino que explica que hay que buscar
    for lado, u_, yy in (('N', 4.6, 5.3), ('E', 7.9, 6.3), ('S', 14.8, 4.9), ('N', 16.2, 6.4)):
        grieta(mu[lado], m, rng, u_, y + yy, n=8)
    columna_caida(m, rng, 5.5, -7.8, y, 3.3, 0.24, 270, z=z)
    for lado, u_ in (('E', 2.2), ('E', 18.3), ('O', 4.0), ('N', 9.0)):
        raiz(m, rng, mu[lado], u_, y + ys - 0.05, esc=1.1)
    for k, (cx, cz) in enumerate(((6.67, 6.67), (-6.67, -6.67))):
        z.d('cadenas', f'Cadenas_{k}', (cx, altura_boveda(xs, zs, y + ys, alz, cx, cz) - 2.92, cz), 40 * k)
    z.sondas.append(((0, y + 3.0, 0), (20.5, 11, 20.5)))
    # tarima octogonal del atril y anillo de piedra oscura en el suelo
    m.prisma(0, 0, y, y + 0.15, 2.1, 2.1, 8, 'PiedraOscura', giro=math.pi / 8, liso=False)
    m.prisma(0, 0, y + 0.15, y + 0.3, 1.5, 1.5, 8, 'Piedra', giro=math.pi / 8, liso=False)
    for k in range(16):
        a0, a1 = k * math.tau / 16, (k + 0.6) * math.tau / 16
        q = [(r_ * math.cos(a), y + 0.012, r_ * math.sin(a)) for r_, a in ((4.2, a0), (4.6, a0), (4.6, a1), (4.2, a1))]
        m.cara(q, 'PiedraOscura', n=(0, 1, 0))
    losas_rotas(m, rng, -9, 9, -9, 9, y, 14, evita=(lambda x, z_: math.hypot(x, z_) < 4.8,))
    # cadena del candelabro central
    yc = y + ys + alz
    m.caja((-0.03, y + 7.4, -0.03), (0.03, yc - 0.4, 0.03), 'Hierro')
    z.d('candelabro', 'Candelabro_Central', (0, y + 4.8, 0), 0)     # 2,6 m de alto: arriba llega a la cadena (7,4 m)
    z.d('atril', 'Atril', (0, y + 0.3, 0), 0)
    # braseros en circulo alrededor del atril
    for k, (bx, bz) in enumerate(((-2.0, -2.0), (2.0, -2.0), (2.0, 2.0), (-2.0, 2.0))):
        z.d('brasero', f'Brasero_{k}', (bx, y, bz), 45 + 90 * k)
        z.luz(f'Luz_Brasero_{k}', (bx, y + 1.6, bz), FUEGO, 2.6, 8.5, sombra=k in (0, 2), parpadeo=(0.35, 3))
    # estatuas en las hornacinas, cada una con su grupo de velas distinto
    velas_k = ['velas_c', 'velas_a', 'velas_c', 'velas_a']   # pequenas: van sobre el pedestal, a los pies de la estatua
    for k, (lado, uc, h) in enumerate(hornacinas):
        w_ = mu[lado]
        w_.caja(m, uc - 0.7, uc + 0.7, y, y + 0.55, -0.6, 0.48, 'Piedra')            # pedestal de la estatua
        w_.caja(m, uc - 0.76, uc + 0.76, y + 0.5, y + 0.58, -0.66, 0.48, 'Piedra')
        pos, ry = z.en_muro(w_, uc, y + 0.58, sep=0.12)
        z.d('estatua_caballero', f'Estatua_{lado}_{k}', pos, ry)
        pv, _ = z.en_muro(w_, uc + (0.5 if k % 2 else -0.5), y + 0.58, sep=0.4)
        z.d(velas_k[k], f'Velas_Hornacina_{k}', pv, ry + 23 * k, esc=0.6)
        z.luz(f'Luz_Velas_{k}', (pv[0], y + 1.0, pv[2]), VELA, 1.1, 3.2, parpadeo=(0.2, 2))
    # estandartes de cada casa flanqueando su salida
    for lado, casa in (('N', 'Gryffindor'), ('E', 'Hufflepuff'), ('S', 'Ravenclaw'), ('O', 'Slytherin')):
        for sg in (-1, 1):
            pos, ry = z.en_muro(mu[lado], 10 + sg * 2.45, y + 1.9)
            z.d(f'estandarte_casa_{casa}', f'Estandarte_{casa}_{"ID"[sg > 0]}', pos, ry)
    # brillo frio: cristales que asoman junto al boquete
    pc, ryc = z.en_muro(mu['O'], 13.9, y, sep=1.6); z.d('cristales_a', 'Cristales_Boquete', pc, ryc + 30)
    z.luz('Luz_Cristales_Boquete', (pc[0] + 0.3, y + 0.6, pc[2]), FRIA, 0.35, 2.5, parpadeo=(0.1, 0.5))
    # suciedad: cascotes junto a los pilares y al pie de un muro
    ruina(m, rng, 8.6, 7.9, y, 0.8, 9, losas=1)               # cascotes del rincon NE (antes el monton de Tripo)
    ruina(m, rng, 8.9, -7.4, y, 0.6, 5)
    z.d('cofre', 'Cofre_SE', (7.4, y, -8.9), ry_hacia(0, 1) + 15)
    z.d('pagina', 'Pagina_0', (7.4, y + 0.35, -8.9), 0)   # pagina suelta del anuario (coleccionable)
    return z

# ---------------------------------------------------------------- Gryffindor: capilla en ruinas
def gryffindor():
    z = Zona('Gryffindor'); m = z.m; rng = random.Random('gryffindor')
    y = 1.8; x0, x1, z0, z1 = -7, 7, 22, 42
    xs = [-7, -3.5, 3.5, 7]; zs = [22, 27, 32, 37, 42]; ys, alz = 6.0, 4.5
    agujero = lambda x, zz: ((x - 5.4) / 1.9) ** 2 + ((zz - 29.6) / 2.3) ** 2 < 1.0
    pasillo(z, 'Gryffindor', (0, 10.6), (0, 21.4), PUERTA['w'], 0.0, y, 3.2, 3.2 + 10 * 0.4, PUERTA, antorchas=((1.8, -1), (8.6, 1)))
    suelo_rect(m, x0 - T, x1 + T, z0 - T, z1 + T, y)
    mu = muros_rect(x0, x1, z0, z1, y, y + ys + alz + 0.8)
    mu['S'].hueco(u=7, tipo='paso', **PUERTA)
    mu['E'].hueco(u=u_de('E', x0, x1, z0, z1, 34.5), tipo='paso', **PUERTA)       # al claustro
    mu['O'].hueco(u=u_de('O', x0, x1, z0, z1, 24.5), tipo='paso', **PUERTA)       # a la sala comun
    brecha(z, mu['E'], m, rng, u_de('E', x0, x1, z0, z1, 29.5), 2.6, 3.3, 'Capilla_E')
    for lado, w_ in mu.items():
        techo = lambda u, w_=w_: altura_boveda(xs, zs, y + ys, alz, *(lambda p: (p[0], p[2]))(w_.p(u, 0, 0)))
        for h in w_.huecos: comprobar_hueco(w_, h, techo, f'Gryffindor {lado}')
        w_.construir(m)
        w_.moldura(m, y, 0.4, 0.14); w_.moldura(m, y + ys - 0.12, 0.22, 0.2); w_.moldura(m, y + 5.0, 0.12, 0.1)
    mu['N'].arco_ciego(m, 7, 3.0, 3.4, 7.4, R=2.3, ancho=0.24, vuelo=0.16)   # gran arco ciego tras el trono
    mu['N'].arco_ciego(m, 7, 2.2, 3.7, 7.2, R=1.7, ancho=0.12, vuelo=0.1)
    for lado in 'EO':
        for zz in zs[1:-1]: media_columna(mu[lado], m, u_de(lado, x0, x1, z0, z1, zz), y, y + ys)
    for xx in xs[1:-1]:
        media_columna(mu['S'], m, u_de('S', x0, x1, z0, z1, xx), y, y + ys); media_columna(mu['N'], m, u_de('N', x0, x1, z0, z1, xx), y, y + ys)
    esquinas(m, x0, x1, z0, z1, y, y + ys)
    for px in (-3.5, 3.5):
        for pz in (27, 32, 37): columna_haz(m, px, pz, y, y + ys, r=0.5)
    boveda_cruceria(m, xs, zs, y + ys, alz, Rn=1.5, n=10, huecos=(agujero,))
    derrumbe_techo(z, m, rng, 5.4, 29.6, 1.9, 2.3, altura_boveda(xs, zs, y + ys, alz, 5.4, 29.6) - 0.3, y, 'Boveda_Capilla')
    columna_caida(m, rng, -5.3, 24.2, y, 3.6, 0.42, 8, z=z)
    for lado, u_ in (('E', 5.6), ('E', 9.4), ('O', 2.4), ('S', 2.3)):
        raiz(m, rng, mu[lado], u_, y + ys - 0.05, esc=1.2)
    for k, (cx, cz) in enumerate(((0.0, 34.5), (-5.25, 29.5))):
        z.d('cadenas', f'Cadenas_{k}', (cx, altura_boveda(xs, zs, y + ys, alz, cx, cz) - 2.92, cz), 70 * k)
    nervio_caido(m, rng, 2.4, 33.6, y, 140)
    for lado, zc, yy in (('O', 24.5, 4.2), ('N', None, 2.2), ('E', 36.0, 3.0), ('O', 39.0, 5.6)):
        u_ = 3.2 if zc is None else u_de(lado, x0, x1, z0, z1, zc); grieta(mu[lado], m, rng, u_, y + yy, n=9)
    # muro del lado oeste: los retratos van en los tramos 2 y 3
    for k, zc in enumerate((24.5, 29.5, 34.5, 39.5)):
        u = u_de('O', x0, x1, z0, z1, zc)
        if k in (1, 2):
            pos, ry = z.en_muro(mu['O'], u, y + 1.75)
            z.d('marco', f'Retrato_Gryffindor_{k}', pos, ry)
            for sg in (-1, 1):
                pa, ra = z.en_muro(mu['O'], u + sg * 1.45, y + 2.5); z.d('antorcha', f'Antorcha_Retrato_{k}_{sg}', pa, ra)
    z.sondas.append(((0, y + 3.0, 32), (14.5, 11, 20.5)))
    # tarima del trono (tres escalones) y trono bajo el gran arco ciego
    for i in range(3):
        m.caja((x0, y, 38.2 + i * 0.4), (x1, y + 0.18 * (i + 1), z1), 'Piedra')
    yt = y + 0.54
    m.caja((-1.6, yt, 39.6), (1.6, yt + 0.18, 41.4), 'PiedraOscura')
    z.d('trono', 'Trono', (0, yt + 0.18, 40.6), 0)
    z.d('altar', 'Altar_Lateral', (-4.9, yt, 40.4), 0)
    z.d('velas_b', 'Velas_Altar', (-4.9, yt + 1.1, 40.4), 15, esc=0.8)
    z.luz('Luz_Velas_Altar', (-4.9, yt + 1.7, 40.2), VELA, 1.4, 4)
    for k, bx in enumerate((-2.4, 2.4)):
        z.d('brasero', f'Brasero_Trono_{k}', (bx, yt, 39.2), 30 * k)
        z.luz(f'Luz_Brasero_Trono_{k}', (bx, yt + 1.6, 39.2), FUEGO, 3.0, 9, sombra=k == 0, parpadeo=(0.35, 3))
    # estandartes de la casa colgados entre los pilares de la nave
    for k, pz in enumerate((27, 32, 37)):
        if k == 1: continue
        for sg in (-1, 1):
            z.d('estandarte_casa_Gryffindor', f'Estandarte_Nave_{k}_{sg}', (sg * 3.5 - sg * 0.8, y + 2.7, pz), ry_hacia(-sg, 0))
    z.d('emblema_casa_Gryffindor', 'Emblema_Trono', (0, y + 5.3, 41.72), 0)   # dentro del gran arco ciego, por encima del trono
    # derrumbe bajo la boveda rota: cascotes, losas y escombros
    # brasero junto al derrumbe: alumbra la mitad de la nave que no llega el fuego del trono
    z.d('brasero', 'Brasero_Derrumbe', (0.3, y, 31.6), 10)
    z.luz('Luz_Brasero_Derrumbe', (0.3, y + 1.6, 31.6), FUEGO, 2.4, 8, sombra=True, parpadeo=(0.35, 3))
    z.d('cristales_b', 'Cristales_Derrumbe', (5.9, y, 24.6), 200)
    z.luz('Luz_Cristales_Derrumbe', (5.7, y + 0.6, 24.8), FRIA, 0.3, 2.5)
    losas_rotas(m, rng, -6.5, 6.5, 22.5, 37.5, y, 16, evita=(agujero,))
    ruina(m, rng, 6.0, 22.9, y, 0.6, 6)          # junto a los cristales (el muro oeste tiene la puerta de la sala comun)
    z.d('cofre', 'Cofre_Ofrendas', (-6.1, y, 36.0), ry_hacia(1, 0) + 10)
    z.d('pagina', 'Pagina_1', (-6.1, y + 0.35, 36.0), 0)
    # progreso: el Rayo rompe los escombros que tapan el cofre, y dentro hay una llave alada; el emblema esta en su jaula
    z.d('escombros_rompibles', 'Escombros_Rompibles_Gryffindor', (-5.9, y, 36.0), 30, esc=1.15)
    llaves(z, 'Gryffindor', 3, escondidas=[(-6.1, y + 0.35, 36.0)])
    jaula(z, 'Gryffindor', 0.0, 30.0, y)   # en medio de la nave, lejos del derrumbe
    z.d('candelabro_pie', 'Candelabro_Retratos', (-5.9, y, 32.0), 0)
    # objetos propios de Gryffindor: armas, armaduras y tapices rojos
    pa, ra = z.en_muro(mu['E'], u_de('E', x0, x1, z0, z1, 26.3), y, sep=0.2); z.d('armero', 'Armero_Capilla', pa, ra, pared=False)   # la puerta del claustro ocupa el tramo 32-37
    z.d('armadura', 'Armadura_0', (-6.35, y, 27.6), ry_hacia(1, 0))   # contra el muro oeste, junto a la puerta de la sala comun
    sx, sz = sitio_libre(z, 5.3, 37.2, 0.4, 0.35, y); z.d('armadura', 'Armadura_1', (sx, y, sz), ry_hacia(-1, -0.3))
    pt, rt = z.en_muro(mu['E'], u_de('E', x0, x1, z0, z1, 24.6), y + 5.3, sep=0.03); z.d('tapiz', 'Estandarte_Tapiz_E', pt, rt, pared=False)
    pt, rt = z.en_muro(mu['O'], u_de('O', x0, x1, z0, z1, 38.6), y + 5.3, sep=0.03); z.d('tapiz', 'Estandarte_Tapiz_O', pt, rt, pared=False)
    return z

# ---------------------------------------------------------------- Hufflepuff: bodega-cocina de ladrillo
def hufflepuff():
    z = Zona('Hufflepuff'); m = z.m; rng = random.Random('hufflepuff')
    y = -1.6; x0, x1, z0, z1 = 20, 34, -3, 9
    pasillo(z, 'Hufflepuff', (10.6, 0), (19.4, 0), PUERTA['w'], 0.0, y, 3.0, 3.0 + 9 * 0.4, PUERTA,
            antorchas=((2.0, 1), (7.4, -1)), reja=(0.6, 'Hufflepuff'))
    suelo_rect(m, x0 - T, x1 + T, z0 - T, z1 + T, y)
    tarima_madera(m, random.Random('tarima'), 24.0, 30.6, 4.2, 9.0, y)        # zona de la cocina: tablones (suenan a madera)
    ysv = 3.2; top = y + ysv + 2.85 + 0.6
    mu = muros_rect(x0, x1, z0, z1, y, top)
    mu['O'].hueco(u=9, tipo='paso', **PUERTA)
    naves = [(-3, 2.7), (3.3, 9)]
    def techo_fin(w_):
        def f(u):
            p = w_.p(u, 0, 0); zz = p[2]
            for a_, b_ in naves:
                if a_ <= zz <= b_: return y + ysv + arco(zz - (a_ + b_) / 2, (b_ - a_) / 2, (b_ - a_) / 2)
            return y + ysv
        return f
    for lado in 'OE':
        for h in mu[lado].huecos: comprobar_hueco(mu[lado], h, techo_fin(mu[lado]), f'Hufflepuff {lado}')
    for h in mu['N'].huecos: comprobar_hueco(mu['N'], h, lambda u: y + ysv, 'Hufflepuff N')
    mu['N'].hueco(u=2.2, tipo='paso', **PUERTA_CRIPTA)                               # pasillo al claustro (antes un boquete)
    for lado, w_ in mu.items():
        w_.construir(m); w_.moldura(m, y, 0.3, 0.1)
        if lado in 'NS': w_.moldura(m, y + ysv - 0.15, 0.18, 0.16)
    # arcada central entre las dos naves
    arc = Muro((x0, 2.7), (x1, 2.7), (0, -1), y, top, T)
    for k, uc in enumerate((1.75, 5.25, 8.75, 12.25)):
        arc.hueco(u=uc, w=2.6, ys=1.9, R=1.3, tipo='paso', marco=False)
    for h in arc.huecos: comprobar_hueco(arc, h, lambda u: y + ysv + 0.06, 'Hufflepuff arcada')
    arc.construir(m); arc.moldura(m, y, 0.3, 0.1)
    for u in (3.5, 7, 10.5):   # pilares de la arcada con capitel
        for dd in (-0.12, T + 0.12):
            arc.caja(m, u - 0.5, u + 0.5, y + 1.75, y + 1.92, dd - 0.06 if dd < 0 else dd - 0.06, dd + 0.06, 'Piedra')
    for a_, b_ in naves:
        boveda_canon(m, (x0, (a_ + b_) / 2), (x1, (a_ + b_) / 2), b_ - a_, lambda t: y, ysv, None, nt=28, ns=18,
                     mat='Ladrillo', fajones=[3.5, 7.0, 10.5], mat_fajon='Piedra', fajon_ancho=0.45)
    for lado, us in (('N', (3.5, 7.0, 10.5)), ('S', (3.5, 7.0, 10.5))):   # pilastras de los fajones en los muros largos
        for u in us:
            mu[lado].caja(m, u - 0.25, u + 0.25, y, y + ysv - 0.1, -0.16, 0.02, 'Piedra')
            mu[lado].caja(m, u - 0.32, u + 0.32, y + ysv - 0.14, y + ysv + 0.02, -0.22, 0.02, 'Piedra')
    z.sondas.append(((27, y + 2.0, 3), (14.5, 6.5, 12.5)))
    # chimenea de TRELLIS (elegida por Ivan) con troncos y morillo dentro; el fuego son particulas
    E = mu['E']; pch, rch = z.en_muro(E, 9.15, y); z.d('chimenea', 'Chimenea_Hufflepuff', pch, rch, pared=False)
    pf = E.p(9.15, y, -0.95); z.d('troncos', 'Troncos_Hufflepuff', (pf[0], y + 0.1, pf[2]), rch)
    z.d('fuego_hogar', 'Fuego_Hogar', (pf[0], y + 0.25, pf[2]), 0)
    z.luz('Luz_Hogar', (pf[0] - 0.9, y + 1.0, pf[2]), FUEGO, 4.5, 11, sombra=True, parpadeo=(0.4, 3.5))
    z.d('caldero', 'Caldero_Hogar', (pf[0] - 1.7, y, pf[2] - 2.0), ry_hacia(-1, 0))   # al lado de la chimenea, no delante
    # cocina y despensa: cada cosa una sola vez y agrupada como se usaria
    z.d('mesa_larga', 'Mesa_Cocina', (27.2, y, 6.1), 90)
    z.d('velas_c', 'Velas_Mesa', (27.0, y + 0.86, 5.6), 40)
    z.luz('Luz_Velas_Mesa', (27.0, y + 1.3, 5.6), VELA, 1.3, 4)
    z.d('barriles', 'Barriles_Despensa', (21.7, y, -2.25), ry_hacia(0, 1) + 15)
    z.d('cajas', 'Cajas_Despensa', (21.4, y, 4.9), ry_hacia(1, 0) - 8)
    pos, ry = z.en_muro(mu['N'], 8.75, y, sep=ZOCALO); z.d('alacena_despensa', 'Alacena', pos, ry, pared=False)
    z.d('cofre', 'Cofre_Sellado_Hufflepuff', (22.7, y, 7.95), ry_hacia(0, -1) + 12)   # progreso: solo se abre con el hechizo Abrir
    z.d('pagina', 'Pagina_2', (22.7, y + 0.35, 7.95), 0)
    llaves(z, 'Hufflepuff', 3, escondidas=[(22.7, y + 0.35, 7.95)])   # una llave dentro del cofre sellado (hechizo Abrir)
    jaula(z, 'Hufflepuff', 30.5, 0.5, y)
    z.d('candelabro_pie', 'Candelabro_Bodega', (33.2, y, -1.9), 0)
    z.d('emblema_casa_Hufflepuff', 'Emblema_Chimenea', E.p(9.15, y + 4.4, -0.05), ry_hacia(-1, 0))   # en el muro, por encima de la chimenea
    for k, u in enumerate((6.9, 12.0)):
        pos, ry = z.en_muro(mu['N'], u, y + 0.5); z.d('estandarte_casa_Hufflepuff', f'Estandarte_{k}', pos, ry)
    for k, u in enumerate((5.25, 12.25)):
        pos, ry = z.en_muro(mu['S'], u, y + 1.6); z.d('marco', f'Retrato_Hufflepuff_{k}', pos, ry)
        for sg in (-1, 1):
            pa, ra = z.en_muro(mu['S'], u + sg * 1.2, y + 2.35); z.d('antorcha', f'Antorcha_Retrato_{k}_{sg}', pa, ra)
    # humedad: hongos luminosos junto al boquete y ladrillos caidos de la boveda
    ph, ryh = z.en_muro(mu['N'], 5.6, y, sep=0.35); z.d('hongos_a', 'Hongos_Boquete', ph, ryh)
    z.luz('Luz_Hongos', (ph[0], y + 0.4, ph[2] - 0.3), (0.35, 0.95, 0.75), 0.9, 3.2, parpadeo=(0.1, 0.4))
    rocas(m, rng, 28.3, -2.3, 0, 0, 0.7, 0.45, 12, (0.2, 0.4), 'Ladrillo', apoyo=Apoyo(y), sillar=True)
    for lado, u_, yy in (('S', 1.6, 0.8), ('O', 3.2, 1.0), ('N', 13.0, 0.6)):
        grieta(mu[lado], m, rng, u_, y + yy, n=7)
    losas_rotas(m, rng, 20.5, 33.5, -2.5, 8.5, y, 10, evita=(lambda x, zz: 2.4 < zz < 3.6,))
    for lado, u_ in (('S', 9.0), ('N', 11.0)):
        raiz(m, rng, mu[lado], u_, y + ysv - 0.05, esc=0.9)
    # objetos propios de Hufflepuff: plantas, miel y utensilios de cocina
    # sin macetas: parecian de terraza moderna (Ivan, dic. 2026)
    sx, sz = sitio_libre(z, 31.4, 7.85, 0.85, 0.32, y); z.d('tarros_miel', 'Tarros_Miel', (sx, y, sz), ry_hacia(0, -1))
    pu, ru = z.en_muro(mu['E'], u_de('E', x0, x1, z0, z1, 1.6), y + 1.45); z.d('utensilios', 'Utensilios_Cocina', pu, ru, pared=False)   # barra colgada en el muro
    return z

# ---------------------------------------------------------------- Ravenclaw: torre-biblioteca
def ravenclaw():
    z = Zona('Ravenclaw'); m = z.m; rng = random.Random('ravenclaw')
    y = 0.9; C = np.array([0.0, -28.6]); NL = 12; Rc = 8.0; ap = Rc * math.cos(math.pi / NL)
    ys, alz = 8.2, 5.0; top = y + ys + alz + 0.8
    zpuerta = C[1] + ap
    pasillo(z, 'Ravenclaw', (0, -10.6), (0, zpuerta + T), PUERTA['w'], 0.0, y, 3.4, 3.4 + 5 * 0.4, PUERTA,
            antorchas=((2.0, -1), (8.9, 1)), reja=(0.6, 'Ravenclaw'), bloqueo=(7.4, -1))
    # suelo dodecagonal
    ang = [math.pi / 2 + (k - 0.5) * math.tau / NL for k in range(NL)]       # esquinas (k-1/2, k+1/2) del lado k
    esq = [C + Rc * np.array([math.cos(a), math.sin(a)]) for a in ang]
    esq_ext = [C + (Rc + 1.0) * np.array([math.cos(a), math.sin(a)]) for a in ang]
    m.cara([(p[0], y, p[1]) for p in esq_ext], 'Losa', n=(0, 1, 0))
    # rosa de losas oscuras en el suelo
    for k in range(NL):
        a0, a1 = ang[k] + 0.08, ang[(k + 1) % NL] - 0.08 + (math.tau if k == NL - 1 else 0)
        q = [(C[0] + r_ * math.cos(a), y + 0.01, C[1] + r_ * math.sin(a)) for r_, a in ((2.0, a0), (5.2, (a0 + a1) / 2), (2.0, a1))]
        m.cara(q, 'PiedraOscura', n=(0, 1, 0))
    muros = []
    for k in range(NL):
        A = esq[k]; B = esq[(k + 1) % NL]; nk = np.array([math.cos(math.pi / 2 + k * math.tau / NL), math.sin(math.pi / 2 + k * math.tau / NL)])
        # A->B con la sala a la izquierda o derecha: dentro = -nk
        w_ = Muro((B[0], B[1]), (A[0], A[1]), (-nk[0], -nk[1]), y, top, T); muros.append((k, w_, nk))
    L = muros[0][1].L
    for k, w_, nk in muros:
        if k in (0, 3): w_.hueco(u=L / 2, tipo='paso', **PUERTA)          # 3: a la galeria
        if k == 10: brecha(z, w_, m, rng, L / 2, 2.2, 3.0, 'Torre')
        for h in w_.huecos: comprobar_hueco(w_, h, lambda u: y + ys, f'Ravenclaw lado {k}')
        w_.construir(m)
        w_.moldura(m, y, 0.35, 0.12); w_.moldura(m, y + ys - 0.15, 0.25, 0.22)
        if k != 0: w_.moldura(m, y + 3.75, 0.14, 0.12)            # imposta sobre las estanterias
        if k in (2, 11): grieta(w_, m, rng, L / 2 + 1.2, y + 4.2, n=9)
    # columnillas en las esquinas que suben hasta el arranque de la boveda
    for p in esq:
        dd = nrm(np.array([C[0] - p[0], 0, C[1] - p[1]]))
        q = np.array([p[0], 0, p[1]]) + dd * 0.18
        m.prisma(q[0], q[2], y + 0.35, y + ys - 0.3, 0.17, 0.17, 10, 'Piedra', tapas=(False, False))
        m.prisma(q[0], q[2], y + ys - 0.3, y + ys, 0.2, 0.32, 8, 'Piedra')
    # boveda de paraguas: un pano por lado que sube hasta la clave central, con nervios en las esquinas
    yc = y + ys + alz; Rn = 1.25
    def H(q, nk):
        rho = ((q[0] - C[0]) * nk[0] + (q[2] - C[1]) * nk[1]) / ap
        return y + ys + alz * perfil_n(min(max(rho, 0), 1), Rn)
    def Nn(q, nk):
        rho = ((q[0] - C[0]) * nk[0] + (q[2] - C[1]) * nk[1]) / ap
        g = alz * perfil_n_der(min(max(rho, 0), 1 - 1e-4), Rn) / ap
        return nrm(np.array([g * nk[0], -1.0, g * nk[1]]))
    cen = np.array([C[0], 0, C[1]]); n_ = 12
    for k, w_, nk in muros:
        A3 = np.array([w_.A[0], 0, w_.A[2]]); B3 = np.array([w_.B[0], 0, w_.B[2]])
        for a in range(n_):
            for b in range(n_):
                def pt(u, v):
                    q = (A3 + (B3 - A3) * u) * (1 - v) + cen * v; return np.array([q[0], H(q, nk), q[2]])
                quad = [pt(b / n_, a / n_), pt((b + 1) / n_, a / n_), pt((b + 1) / n_, (a + 1) / n_), pt(b / n_, (a + 1) / n_)]
                m.cara(quad, 'Boveda', n=(0, -1, 0), vns=[Nn(q, nk) for q in quad], uvn=(0, -1, 0))
    for i, p in enumerate(esq):
        k = i; k2 = (i - 1) % NL
        n1 = muros[k][2]; n2 = muros[k2][2]
        pts = []; outs = []
        for t in np.linspace(0, 1, 15):
            q = np.array([p[0], 0, p[1]]) * (1 - t) + cen * t
            pts.append(np.array([q[0], H(q, n1), q[2]])); outs.append(nrm(Nn(q, n1) + Nn(q, n2)))
        m.barrido(pts, outs, 0.26, 0.22, 'Piedra', off=0.05, bisel=0.045)
    m.prisma(C[0], C[1], yc - 0.45, yc + 0.05, 0.6, 0.65, 12, 'Piedra')
    m.prisma(C[0], C[1], yc - 0.85, yc - 0.45, 0.15, 0.45, 12, 'Piedra')
    m.caja((C[0] - 0.03, y + 6.3, C[1] - 0.03), (C[0] + 0.03, yc - 0.8, C[1] + 0.03), 'Hierro')
    z.d('candelabro', 'Candelabro_Torre', (C[0], y + 3.7, C[1]), 15)
    # librerias de obra de pared a pared (2,9 m) en todos los tramos menos la puerta y el boquete; en los dos tramos
    # con retrato, dos librerias a los lados del cuadro. Las antorchas van en las columnillas de las esquinas.
    libre = L - 2 * 0.42                                  # entre las columnillas de las esquinas
    for k, w_, nk in muros:
        if k in (0, 3, 10): continue
        if k in (4, 8):
            pos, ry = z.en_muro(w_, L / 2, y + 1.75); z.d('marco', f'Retrato_Ravenclaw_{k}', pos, ry)
            lado = (libre - 1.8) / 2
            for sg in (-1, 1): librerias(z, w_, L / 2 + sg * (0.9 + lado / 2), lado, y, f'{k}_{sg}')
        else:
            librerias(z, w_, L / 2, libre, y, f'{k}')
        if k in (5, 7):
            pos, ry = z.en_muro(w_, L / 2, y + 4.05); z.d('estandarte_casa_Ravenclaw', f'Estandarte_{k}', pos, ry)
    for i in (4, 5, 8, 9):                                # antorchas en las columnillas de los tramos con retrato
        p = esq[i]; dd = nrm(np.array([C[0] - p[0], 0, C[1] - p[1]]))
        pa = np.array([p[0], y + 2.5, p[1]]) + dd * (0.18 + 0.17)
        z.d('antorcha', f'Antorcha_Columna_{i}', pa, ry_hacia(dd[0], dd[2]), hollin=False)
    _, w10, _ = muros[10]
    pc, ryc = z.en_muro(w10, L / 2 + 0.6, y, sep=2.4); z.d('cristales_b', 'Cristales_Torre', pc, ryc)
    z.luz('Luz_Cristales_Torre', (pc[0], y + 0.6, pc[2]), FRIA, 0.35, 2.5)
    columna_caida(m, rng, C[0] - 4.4, C[1] - 3.0, y, 2.4, 0.17, 35, trozos=2, z=z)
    for k_ in (2, 6, 9):
        raiz(m, rng, muros[k_][1], L * 0.3, y + ys - 0.1, esc=1.3)
    z.sondas.append(((C[0], y + 3.0, C[1]), (16, 13, 16)))
    # centro: bola de cristal sobre un pedestal y mesas de estudio alrededor
    m.prisma(C[0], C[1], y, y + 0.2, 1.2, 1.2, 12, 'PiedraOscura', liso=False)
    m.prisma(C[0], C[1], y + 0.2, y + 0.3, 0.75, 0.75, 12, 'Piedra', liso=False)
    z.d('bola_cristal', 'Bola_Cristal', (C[0], y + 0.3, C[1]), 0)
    # rincon de estudio delante de las librerias de los tramos 2 y 3; el telescopio en el 6, mirando a la boveda
    def ante(k, u, sep, d=0.0):
        pos, ry = z.en_muro(muros[k][1], L / 2 + u, y, sep=sep); return (pos[0], y, pos[2]), ry + d
    p_, r_ = ante(9, 0.0, 0.95); z.d('mesa_libros', 'Mesa_Estudio_A', p_, r_)        # cajones hacia la sala: el alumno se sienta mirando a la libreria
    p_, r_ = ante(9, -1.45, 0.75); z.d('candelabro_pie', 'Candelabro_Lectura', p_, r_)
    p_, r_ = ante(9, 1.55, 0.85); z.d('esfera_armilar', 'Esfera_Armilar', p_, r_)
    p_, r_ = ante(2, 0.0, 0.9); z.d('mesa_pergaminos', 'Mesa_Pergaminos', p_, r_)
    p_, r_ = ante(6, 0.0, 1.1); z.d('telescopio', 'Telescopio', p_, r_)
    p_, r_ = ante(11, 0.4, 0.7); jaula(z, 'Ravenclaw', p_[0], p_[2], y)   # progreso: sus llaves solo se ven con Lumos
    llaves(z, 'Ravenclaw', 4)
    return z

# ---------------------------------------------------------------- Slytherin: cripta
def slytherin():
    z = Zona('Slytherin'); m = z.m; rng = random.Random('slytherin')
    y = -2.4; x0, x1, z0, z1 = -38, -22, -8, 8
    xs = [-38, -34, -30, -26, -22]; zs = [-8, -5, -2, 2, 5, 8]; ys, alz = 2.1, 2.0
    lados_p, ysuelo = pasillo(z, 'Slytherin', (-10.6, 0), (-21.4, 0), PUERTA_CRIPTA['w'], 0.0, y, 2.4, 2.4 + 14 * 0.38, PUERTA_CRIPTA,
                              antorchas=((1.6, 1), (8.4, -1)), reja=(0.6, 'Slytherin'), mat='PiedraOscura', bloqueo=(9.3, 1))
    # suelo con estanque central hundido y bordillo alto
    bx0, bx1, bz0, bz1 = -33.2, -26.8, -1.0, 1.0
    for (a0, a1, c0, c1) in ((x0 - T, x1 + T, z0 - T, bz0), (x0 - T, x1 + T, bz1, z1 + T), (x0 - T, bx0, bz0, bz1), (bx1, x1 + T, bz0, bz1)):
        suelo_rect(m, a0, a1, c0, c1, y, 'Losa')
    m.caja((bx0, y - 1.0, bz0), (bx1, y - 0.65, bz1), 'PiedraOscura', skip=('-y',))
    m.cara([(bx0, y - 0.65, bz0), (bx1, y - 0.65, bz0), (bx1, y, bz0), (bx0, y, bz0)], 'PiedraOscura', n=(0, 0, 1))
    m.cara([(bx0, y - 0.65, bz1), (bx1, y - 0.65, bz1), (bx1, y, bz1), (bx0, y, bz1)], 'PiedraOscura', n=(0, 0, -1))
    m.cara([(bx0, y - 0.65, bz0), (bx0, y - 0.65, bz1), (bx0, y, bz1), (bx0, y, bz0)], 'PiedraOscura', n=(1, 0, 0))
    m.cara([(bx1, y - 0.65, bz0), (bx1, y - 0.65, bz1), (bx1, y, bz1), (bx1, y, bz0)], 'PiedraOscura', n=(-1, 0, 0))
    for (a0, a1, c0, c1) in ((bx0 - 0.3, bx1 + 0.3, bz0 - 0.3, bz0), (bx0 - 0.3, bx1 + 0.3, bz1, bz1 + 0.3), (bx0 - 0.3, bx0, bz0, bz1), (bx1, bx1 + 0.3, bz0, bz1)):
        m.caja((a0, y, c0), (a1, y + 0.5, c1), 'PiedraOscura')
    agua = M(); agua.cara([(bx0, y - 0.2, bz0), (bx1, y - 0.2, bz0), (bx1, y - 0.2, bz1), (bx0, y - 0.2, bz1)], 'Agua', n=(0, 1, 0))
    z.extra.append(('SM_Agua_Cripta', agua, False))
    z.extra.append(('SM_Charcos_Cripta', charcos(random.Random('charcos'), y, [(-24.6, -2.9, 0.7), (-29.8, 3.9, 0.9), (-36.0, -3.3, 0.55), (-34.6, 5.6, 0.6)]), True))
    mu = muros_rect(x0, x1, z0, z1, y, y + ys + alz + 0.7)
    mu['E'].hueco(u=8, tipo='paso', **PUERTA_CRIPTA)
    # nichos funerarios (loculos) en tres alturas; dos tramos se reservan para los retratos
    retratos = {('N', 1), ('S', 2)}; reservados = {('O', 1), ('O', 2), ('O', 3), ('N', 2), ('S', 3)}   # estandarte, altar, estante, boquete
    loculos = []
    for lado, lineas in (('N', xs), ('S', xs), ('O', zs), ('E', zs)):
        w_ = mu[lado]; us = sorted(u_de(lado, x0, x1, z0, z1, v) for v in lineas)
        for k, (ua, ub) in enumerate(zip(us[:-1], us[1:])):
            if (lado, k) in retratos or (lado, k) in reservados or (lado == 'E' and ua <= 8 <= ub): continue
            n_h = 2 if ub - ua > 3.5 else 1; uc0 = (ua + ub) / 2
            for j in range(n_h):
                uc = uc0 + (j - (n_h - 1) / 2) * 1.65
                for fila, yb in enumerate((0.25, 1.05)):
                    h = w_.hueco(u=uc, w=1.35, yb=yb, ys=yb + 0.55, R=None, tipo='nicho', fondo=0.5)
                    loculos.append((lado, uc, yb, k))
    mu['S'].hueco(u=u_de('S', x0, x1, z0, z1, -24.0), tipo='paso', **PUERTA_CRIPTA)   # escalera a la galeria (antes un boquete)
    for lado, w_ in mu.items():
        techo = lambda u, w_=w_: altura_boveda(xs, zs, y + ys, alz, *(lambda p: (p[0], p[2]))(w_.p(u, 0, 0)), Rn=1.0)
        for h in w_.huecos: comprobar_hueco(w_, h, techo, f'Slytherin {lado}')
        w_.construir(m, 'PiedraOscura')
        w_.moldura(m, y, 0.18, 0.1, 'PiedraOscura'); w_.moldura(m, y + ys - 0.1, 0.16, 0.14, 'PiedraOscura')
    for lado, lineas in (('N', xs[1:-1]), ('S', xs[1:-1]), ('O', zs[1:-1]), ('E', zs[1:-1])):
        for v in lineas:
            u = u_de(lado, x0, x1, z0, z1, v); w_ = mu[lado]
            w_.caja(m, u - 0.3, u + 0.3, y, y + ys, -0.22, 0.02, 'PiedraOscura')
            w_.caja(m, u - 0.4, u + 0.4, y + ys - 0.18, y + ys, -0.32, 0.02, 'PiedraOscura')
    for px in xs[1:-1]:
        for pz in zs[1:-1]: columna_baja(m, px, pz, y, y + ys, r=0.36, mat='PiedraOscura')
    hundido = lambda x, zz: ((x + 36.1) / 1.3) ** 2 + ((zz - 3.5) / 1.05) ** 2 < 1.0
    boveda_cruceria(m, xs, zs, y + ys, alz, Rn=1.0, n=8, mat='PiedraOscura', nervio='PiedraOscura', ancho_nervio=0.22, ancho_fajon=0.36, huecos=(hundido,))
    derrumbe_techo(z, m, rng, -36.1, 3.5, 1.3, 1.05, altura_boveda(xs, zs, y + ys, alz, -36.1, 3.5, Rn=1.0) - 0.2, y, 'Boveda_Cripta')
    columna_caida(m, rng, -27.6, 6.7, y, 2.4, 0.3, 100, mat='PiedraOscura', z=z)
    for lado, u_ in (('N', 2.0), ('N', 14.0), ('S', 6.0), ('O', 1.5), ('O', 14.5), ('E', 1.5), ('E', 14.5)):
        raiz(m, rng, mu[lado], u_, y + ys + 0.6, esc=0.85)
    for k, (cx, cz) in enumerate(((-32, 0.0),)):
        z.d('cadenas', f'Cadenas_{k}', (cx, altura_boveda(xs, zs, y + ys, alz, cx, cz, Rn=1.0) - 2.92, cz), 55 * k)
    nervio_caido(m, rng, -30.5, -4.0, y, 300, R=1.3, ang=60, mat='PiedraOscura')
    for lado, u_, yy in (('N', 1.5, 0.3), ('O', 15.0, 0.2), ('E', 3.0, 0.4)):
        grieta(mu[lado], m, rng, u_, y + yy, n=7)
    # huesos en algunos loculos (no en todos, y nunca dos iguales seguidos)
    sel = rng.sample(loculos, k=min(9, len(loculos)))
    for i, (lado, uc, yb, k) in enumerate(sel):
        pos, ry = z.en_muro(mu[lado], uc + rng.uniform(-0.08, 0.08), y + yb + 0.03, sep=-0.25)
        z.d('huesos_a' if i % 2 else 'huesos_b', f'Huesos_{i}', pos, ry + rng.uniform(-5, 5), esc=0.62)
    # retratos de la casa
    for lado, k in sorted(retratos):
        us = sorted(u_de(lado, x0, x1, z0, z1, v) for v in xs); u = (us[k] + us[k + 1]) / 2
        pos, ry = z.en_muro(mu[lado], u, y + 1.12); z.d('marco', f'Retrato_Slytherin_{lado}', pos, ry, esc=0.8)
        pv, _ = z.en_muro(mu[lado], u - 1.15, y, sep=0.35); z.d('velas_c', f'Velas_Retrato_{lado}', pv, ry + 30)
        z.luz(f'Luz_Velas_Retrato_{lado}', (pv[0], y + 0.5, pv[2]), (0.75, 1.0, 0.65), 1.2, 3.5)
    # sarcofagos: uno abierto, dos cerrados, colocados a distinto angulo, y un altar con velas al fondo
    z.d('sarcofago', 'Sarcofago_A', (-36.0, y, -5.4), 90)
    z.d('sello', 'Sello_Slytherin', (-36.0, y + 1.02, -5.4), 90)                       # progreso: Lumos, Abrir y Rayo
    z.d('sarcofago_abierto', 'Sarcofago_Abierto', (-24.2, y, 5.6), 4)
    z.d('sarcofago', 'Sarcofago_B', (-32.0, y, -6.3), 82)
    z.d('altar', 'Altar_Cripta', (-37.1, y, 0), ry_hacia(1, 0))
    z.d('velas_b', 'Velas_Altar_Cripta', (-37.1, y + 1.07, 0), ry_hacia(1, 0) + 10, esc=0.7)
    z.luz('Luz_Altar_Cripta', (-36.6, y + 1.6, 0), (0.8, 1.0, 0.7), 1.8, 5.5, sombra=True)
    z.d('velas_a', 'Velas_Sarcofago', (-37.3, y, -4.0), 130, esc=0.8)
    z.luz('Luz_Velas_Sarcofago', (-37.3, y + 0.5, -4.0), VELA, 1.1, 3.5)
    pos, ry = z.en_muro(mu['N'], u_de('N', x0, x1, z0, z1, -32.0), y, sep=ZOCALO); z.d('estante_venenos', 'Estante_Venenos', pos, ry, pared=False)
    z.luz('Luz_Venenos', (pos[0], y + 1.2, pos[2] - 0.8), (0.4, 1.0, 0.45), 1.0, 3.5, parpadeo=(0.15, 1.2))
    z.d('emblema_casa_Slytherin', 'Emblema_Altar', mu['O'].p(8, y + 2.0, -0.1), ry_hacia(1, 0))
    for k, u in enumerate((11.5,)):
        pos, ry = z.en_muro(mu['O'], u, y + 0.15)
        z.d('estandarte_casa_Slytherin', f'Estandarte_{k}', pos, ry, esc=0.75)
    ruina(m, rng, -27.2, -6.9, y, 0.5, 6, 'PiedraOscura', losas=1)    # fuera del paso a la galeria
    losas_rotas(m, rng, -37.5, -22.5, -7.5, 7.5, y, 12, evita=(lambda x, zz: bx0 - 0.5 < x < bx1 + 0.5 and bz0 - 0.5 < zz < bz1 + 0.5,))
    z.sondas.append(((-30, y + 1.5, 0), (16.5, 4.5, 16.5)))
    llaves(z, 'Slytherin', 3, escondidas=[(-36.0, y + 1.2, -5.4)])   # una bajo el sello del sarcofago (Lumos, Abrir y Rayo)
    jaula(z, 'Slytherin', -26.0, 3.5, y)
    # brillo frio que se refleja en el agua negra del estanque
    z.d('cristales_a', 'Cristales_Estanque', (bx0 - 0.15, y + 0.5, bz0 - 0.15), 40, esc=0.8)
    z.luz('Luz_Cristales_Estanque', (bx0 + 0.4, y + 0.9, bz0 + 0.3), FRIA, 0.4, 3, parpadeo=(0.1, 0.5))
    z.d('hongos_b', 'Hongos_Cripta', (-37.2, y, -6.8), 60)
    z.luz('Luz_Hongos_Cripta', (-37.0, y + 0.4, -6.6), (0.35, 0.95, 0.75), 0.8, 3)
    z.niebla.append(dict(centro=(-30, y + 2, 0), tam=(17, 6, 17), densidad=0.09, color=(0.012, 0.016, 0.013)))
    z.niebla.append(dict(centro=(-16, -1, 0), tam=(11, 6, 4), densidad=0.06, color=(0.012, 0.015, 0.014)))
    # objetos propios de Slytherin: frascos de pocion y serpientes de piedra junto al altar
    fx, fz = sitio_libre(z, -22.9, 3.4, 0.68, 0.35, y, ry=ry_hacia(-1, 0)); z.d('mesa_frascos_a', 'Mesa_Frascos_0', (fx, y, fz), ry_hacia(-1, 0))
    sx, sz = sitio_libre(z, -34.7, 6.3, 0.68, 0.35, y); z.d('mesa_frascos_b', 'Mesa_Frascos_1', (sx, y, sz), ry_hacia(0, -1))
    z.luz('Luz_Frascos_0', (fx, y + 1.3, fz), (0.4, 1.0, 0.5), 0.7, 3.0)
    for sg in (-1, 1):
        sx, sz = sitio_libre(z, -36.6, sg * 2.7, 0.45, 0.45, y, max_r=0.6); z.d('serpiente', f'Serpiente_{"S" if sg < 0 else "N"}', (sx, y, sz), ry_hacia(1, 0))
    return z


# ================================================================ zonas nuevas (dic. 2026): mas mapa sin agrandar las salas
# Todas las uniones llevan el mismo marco de piedra (geo.Muro.marco) y, donde cambia la altura, un pasillo-antesala con
# escalones. Plano aprobado por Ivan: claustro al NE, galeria al SO, sala comun de Gryffindor al NO y criptas bajo el claustro.

def antorchas_muro(z, mu, us, y, alto, nombre, sep=0.0):
    """Antorchas en la cara de un muro; sep > 0 las adelanta (p. ej. sobre una media columna, sin mancha de hollin)."""
    for k, u in enumerate(us):
        pa, ra = z.en_muro(mu, u, y + alto, sep=sep); z.d('antorcha', f'Antorcha_{nombre}_{k}', pa, ra, hollin=sep == 0)

def claustro():
    """Claustro cubierto entre Gryffindor y Hufflepuff: crujias con boveda alrededor de un patio con arcada sobre antepecho.
    La boveda del centro se hundio: tapon de roca (no entra luz de fuera) y el monton de escombros en el patio."""
    z = Zona('Claustro'); m = z.m; rng = random.Random('claustro')
    y = 0.0; x0, x1, z0, z1 = 16, 34, 25.5, 43.5; c = 3.5
    px0, px1, pz0, pz1 = x0 + c, x1 - c, z0 + c, z1 - c          # patio
    xs = [x0, px0, px1, x1]; zs = [z0, pz0, pz1, z1]; ys, alz = 4.2, 3.0
    pasillo(z, 'Claustro_Gryffindor', (7.6, 34.5), (x0 - T, 34.5), PUERTA['w'], 1.8, y, 1.4, 1.4 + 10 * 0.4, PUERTA, antorchas=((3.9, 1),))
    pasillo(z, 'Claustro_Hufflepuff', (31.8, 9.6), (31.8, z0 - T), PUERTA_CRIPTA['w'], -1.6, y, 2.0, 2.0 + 9 * 0.4, PUERTA_CRIPTA,
            antorchas=((3.5, -1), (9.0, 1), (13.4, -1)), mat_boveda='Ladrillo', reja=(0.9, 'Hufflepuff_Claustro'))
    suelo_rect(m, x0 - T, x1 + T, z0 - T, z1 + T, y)
    m.cara([(px0, y + 0.012, pz0), (px0, y + 0.012, pz1), (px1, y + 0.012, pz1), (px1, y + 0.012, pz0)], 'TierraPatio', n=(0, 1, 0))   # patio de tierra con piedras y musgo
    mu = muros_rect(x0, x1, z0, z1, y, y + ys + alz + 0.8)
    mu['O'].hueco(u=u_de('O', x0, x1, z0, z1, 34.5), tipo='paso', **PUERTA)
    mu['S'].hueco(u=u_de('S', x0, x1, z0, z1, 31.8), tipo='paso', **PUERTA_CRIPTA)
    mu['N'].hueco(u=u_de('N', x0, x1, z0, z1, 25.0), tipo='paso', **PUERTA_CRIPTA)          # escalera a las criptas
    for lado, w_ in mu.items():
        techo = lambda u, w_=w_: altura_boveda(xs, zs, y + ys, alz, *(lambda p: (p[0], p[2]))(w_.p(u, 0, 0)), Rn=1.0)
        for h in w_.huecos: comprobar_hueco(w_, h, techo, f'Claustro {lado}')
        w_.construir(m)
        w_.moldura(m, y, 0.35, 0.12); w_.moldura(m, y + ys - 0.15, 0.2, 0.18)
    esquinas(m, x0, x1, z0, z1, y, y + ys)
    for lado, lineas in (('N', (px0, px1)), ('S', (px0, px1)), ('O', (pz0, pz1)), ('E', (pz0, pz1))):
        for v in lineas: media_columna(mu[lado], m, u_de(lado, x0, x1, z0, z1, v), y, y + ys)
    # arcada del patio: cinco arcos por lado sobre antepecho; el del centro baja hasta el suelo (entrada al patio)
    lados = [((px0, pz0 - 0.25), (px1, pz0 - 0.25), (0, -1)), ((px1, pz1 + 0.25), (px0, pz1 + 0.25), (0, 1)),
             ((px0 - 0.25, pz1), (px0 - 0.25, pz0), (-1, 0)), ((px1 + 0.25, pz0), (px1 + 0.25, pz1), (1, 0))]
    for A_, B_, d_ in lados:
        arc = Muro(A_, B_, d_, y, y + ys, 0.5); n_ = 5; paso_ = arc.L / n_
        for k in range(n_):
            arc.hueco(u=paso_ * (k + 0.5), w=paso_ - 0.6, yb=0.0 if k == 2 else 0.7, ys=2.5, tipo='paso', marco=False)
        arc.construir(m, 'Sillar'); arc.moldura(m, y + ys - 0.25, 0.25, 0.12, 'Sillar')
        for k in range(1, n_):                                                           # columnillas entre arcos
            q = arc.p(paso_ * k, 0, 0.25); m.prisma(q[0], q[2], y + 0.7, y + 2.5, 0.16, 0.16, 10, 'Sillar', tapas=(False, False))
    for px in (px0, px1):
        for pz in (pz0, pz1): columna_haz(m, px, pz, y, y + ys, r=0.42)
    hundido = lambda x, zz: math.hypot(x - 25.0, zz - 34.5) < 2.8
    boveda_cruceria(m, xs, zs, y + ys, alz, Rn=1.0, n=12, huecos=(hundido,))
    derrumbe_techo(z, m, rng, 25.0, 34.5, 2.8, 2.8, altura_boveda(xs, zs, y + ys, alz, 25.0, 34.5, Rn=1.0) - 0.3, y, 'Boveda_Claustro')
    for lado, u_, yy in (('E', 4.0, 2.1), ('N', 13.5, 1.4), ('S', 5.0, 2.6)):
        grieta(mu[lado], m, rng, u_, y + yy, n=8)
    for lado, u_ in (('E', 12.0), ('O', 3.0)):
        raiz(m, rng, mu[lado], u_, y + ys - 0.05, esc=1.0)
    # luz: antorchas en los muros de las crujias y un brasero en el patio, junto al derrumbe
    antorchas_muro(z, mu['O'], (u_de('O', x0, x1, z0, z1, 29.6), u_de('O', x0, x1, z0, z1, 39.4)), y, 2.3, 'Claustro_O')
    antorchas_muro(z, mu['E'], (u_de('E', x0, x1, z0, z1, 34.5),), y, 2.3, 'Claustro_E')
    antorchas_muro(z, mu['N'], (u_de('N', x0, x1, z0, z1, 20.0), u_de('N', x0, x1, z0, z1, 30.0)), y, 2.3, 'Claustro_N')
    antorchas_muro(z, mu['S'], (u_de('S', x0, x1, z0, z1, 22.0),), y, 2.3, 'Claustro_S')
    z.d('brasero', 'Brasero_Patio', (px0 + 1.6, y, pz0 + 1.6), 25)
    z.d('pozo', 'Pozo_Patio', (21.4, y, 38.2), 20)                                     # pozo seco en el patio, lejos del derrumbe
    for k, (lado, v) in enumerate((('N', 21.5), ('N', 28.5), ('E', 30.0), ('E', 39.0))):
        pb, rb = z.en_muro(mu[lado], u_de(lado, x0, x1, z0, z1, v), y, sep=ZOCALO + 0.3); z.d('banco_piedra', f'Banco_Claustro_{k}', pb, rb, pared=False)
    z.luz('Luz_Brasero_Patio', (px0 + 1.6, y + 1.6, pz0 + 1.6), FUEGO, 2.4, 8, sombra=True, parpadeo=(0.35, 3))
    z.sondas.append(((25, y + 2.5, 34.5), (18.5, 8, 18.5)))
    return z

def galeria():
    """Galeria abovedada al SO que une Slytherin (escalera que sube) con Ravenclaw: estatuas en hornacinas y tapices."""
    z = Zona('Galeria'); m = z.m; rng = random.Random('galeria')
    y = 0.0; x0, x1, z0, z1 = -27, -12, -32.6, -24.6
    xs = [-27, -22, -17, -12]; zs = [z0, z1]; ys, alz = 4.6, 3.2
    pasillo(z, 'Galeria_Slytherin', (-24.0, -8.6), (-24.0, z1 + T), PUERTA_CRIPTA['w'], -2.4, y, 4.0, 4.0 + 14 * 0.4, PUERTA_CRIPTA,
            antorchas=((2.0, 1), (12.0, -1)), mat='PiedraOscura', reja=(0.9, 'Slytherin_Galeria'))
    xr = -(8.0 * math.cos(math.pi / 12) + T)                                  # cara exterior del lado oeste de la torre
    pasillo(z, 'Galeria_Ravenclaw', (x1 + T, -28.6), (xr, -28.6), PUERTA['w'], y, 0.9, 0.4, 0.4 + 5 * 0.4, PUERTA)
    suelo_rect(m, x0 - T, x1 + T, z0 - T, z1 + T, y)
    mu = muros_rect(x0, x1, z0, z1, y, y + ys + alz + 0.8)
    mu['N'].hueco(u=u_de('N', x0, x1, z0, z1, -24.0), tipo='paso', **PUERTA_CRIPTA)
    mu['E'].hueco(u=u_de('E', x0, x1, z0, z1, -28.6), tipo='paso', **PUERTA)
    hornacinas = [mu['S'].hueco(u=u_de('S', x0, x1, z0, z1, xc), w=1.7, yb=0.55, ys=3.0, tipo='nicho', fondo=0.48) for xc in (-24.5, -19.5, -14.5)]
    for lado, w_ in mu.items():
        techo = lambda u, w_=w_: altura_boveda(xs, zs, y + ys, alz, *(lambda p: (p[0], p[2]))(w_.p(u, 0, 0)), Rn=1.0)
        for h in w_.huecos: comprobar_hueco(w_, h, techo, f'Galeria {lado}')
        w_.construir(m)
        w_.moldura(m, y, 0.35, 0.12); w_.moldura(m, y + ys - 0.15, 0.2, 0.18)
    esquinas(m, x0, x1, z0, z1, y, y + ys)
    for lado in 'NS':
        for xx in xs[1:-1]: media_columna(mu[lado], m, u_de(lado, x0, x1, z0, z1, xx), y, y + ys)
    boveda_cruceria(m, xs, zs, y + ys, alz, Rn=1.0, n=10)
    for k, h in enumerate(hornacinas):
        u = h['u']; w_ = mu['S']
        w_.caja(m, u - 0.7, u + 0.7, y, y + 0.55, -0.6, 0.48, 'Piedra'); w_.caja(m, u - 0.76, u + 0.76, y + 0.5, y + 0.58, -0.66, 0.48, 'Piedra')
        pos, ry = z.en_muro(w_, u, y + 0.58, sep=0.12); z.d('estatua_caballero', f'Estatua_Galeria_{k}', pos, ry)
    for k, xc in enumerate((-19.5, -14.5)):
        pt, rt = z.en_muro(mu['N'], u_de('N', x0, x1, z0, z1, xc), y + 4.3, sep=0.03); z.d('tapiz', f'Tapiz_Galeria_{k}', pt, rt, pared=False)
    antorchas_muro(z, mu['N'], [u_de('N', x0, x1, z0, z1, v) for v in (-22.0, -17.0)], y, 2.3, 'Galeria_N', sep=0.32)   # sobre las medias columnas
    antorchas_muro(z, mu['S'], [u_de('S', x0, x1, z0, z1, v) for v in (-22.0, -17.0)], y, 2.3, 'Galeria_S', sep=0.32)   # sobre las medias columnas
    antorchas_muro(z, mu['O'], (1.6, 6.4), y, 2.3, 'Galeria_O')
    pg, rg = z.en_muro(mu['O'], 4.0, y + 0.45); z.d('marco_gotico', 'Marco_Gotico_Galeria', pg, rg, pared=False)   # arco gotico de piedra al fondo
    for lado, u_, yy in (('S', 2.4, 3.6), ('N', 12.5, 1.2)):
        grieta(mu[lado], m, rng, u_, y + yy, n=7)
    ruina(m, rng, -26.0, -31.6, y, 0.5, 5)
    for k, v in enumerate((-19.5, -14.5)):
        pb, rb = z.en_muro(mu['N'], u_de('N', x0, x1, z0, z1, v), y, sep=ZOCALO + 0.3); z.d('banco_piedra', f'Banco_Galeria_{k}', pb, rb, pared=False)
    z.sondas.append(((-19.5, y + 2.5, -28.6), (15.5, 8, 8.5)))
    return z

def sala_comun():
    """Sala comun de Gryffindor al NO: techo de vigas, gran chimenea en el muro oeste, tapices rojos y alfombra."""
    z = Zona('SalaComun'); m = z.m; rng = random.Random('sala_comun')
    y = 1.8; x0, x1, z0, z1 = -24, -12, 18, 31; yt = y + 5.2
    pasillo(z, 'SalaComun', (-7.6, 24.5), (x1 + T, 24.5), PUERTA['w'], y, y, 1.9, 1.9, PUERTA, antorchas=((1.9, 1),))
    suelo_rect(m, x0 - T, x1 + T, z0 - T, z1 + T, y)
    tarima_madera(m, random.Random('tarima_sc'), x0 + 0.3, x1 - 0.3, z0 + 0.3, z1 - 0.3, y)
    mu = muros_rect(x0, x1, z0, z1, y, yt + 0.4)
    mu['E'].hueco(u=u_de('E', x0, x1, z0, z1, 24.5), tipo='paso', **PUERTA)
    for lado, w_ in mu.items():
        for h in w_.huecos: comprobar_hueco(w_, h, lambda u: yt - 0.3, f'SalaComun {lado}')
        w_.construir(m)
        w_.moldura(m, y, 0.3, 0.1); w_.moldura(m, yt - 0.35, 0.35, 0.2)
    m.caja((x0 - T, yt, z0 - T), (x1 + T, yt + 0.3, z1 + T), 'Madera')                 # entablado del techo
    for xb in np.arange(x0 + 1.5, x1 - 0.5, 2.0):                                     # vigas
        m.caja((xb - 0.16, yt - 0.3, z0), (xb + 0.16, yt, z1), 'Madera')
    esquinas(m, x0, x1, z0, z1, y, yt - 0.35)
    # chimenea de TRELLIS con troncos y morillo; el fuego son particulas
    O = mu['O']; uc = u_de('O', x0, x1, z0, z1, 24.5); pch, rch = z.en_muro(O, uc, y); z.d('chimenea', 'Chimenea_Sala_Comun', pch, rch, pared=False)
    pf = O.p(uc, y, -0.95); z.d('troncos', 'Troncos_Sala_Comun', (pf[0], y + 0.1, pf[2]), rch)
    z.d('fuego_hogar', 'Fuego_Sala_Comun', (pf[0], y + 0.25, pf[2]), 0)
    z.luz('Luz_Hogar_Sala_Comun', (pf[0] + 1.0, y + 1.0, pf[2]), FUEGO, 4.0, 11, sombra=True, parpadeo=(0.4, 3.5))
    m.cara([(x0 + 3.0, y + 0.03, 22.3), (x0 + 3.0, y + 0.03, 26.7), (x0 + 7.0, y + 0.03, 26.7), (x0 + 7.0, y + 0.03, 22.3)], 'Tapiz', n=(0, 1, 0))   # alfombra delante de la chimenea
    # sillones de cuero mirando al fuego, a los lados de la alfombra
    for k, (sx, sz, r_) in enumerate(((-18.6, 22.6, ry_hacia(-1, 0.45)), (-18.6, 26.4, ry_hacia(-1, -0.45)))):
        z.d('sillon', f'Sillon_Sala_Comun_{k}', (sx, y, sz), r_)
    z.d('mesita', 'Mesita_Sala_Comun', (-18.2, y, 24.5), 0)                             # entre los dos sillones
    z.d('mesa_larga', 'Mesa_Sala_Comun', (-16.0, y, 21.0), 0)
    z.d('velas_c', 'Velas_Sala_Comun', (-16.0, y + 0.86, 21.0), 30)
    z.luz('Luz_Velas_Sala_Comun', (-16.0, y + 1.3, 21.0), VELA, 1.2, 4)
    for k, xc in enumerate((-21.0, -15.0)):
        pt, rt = z.en_muro(mu['N'], u_de('N', x0, x1, z0, z1, xc), y + 4.4, sep=0.03); z.d('tapiz', f'Tapiz_Sala_Comun_{k}', pt, rt, pared=False)
    pos, ry = z.en_muro(mu['S'], u_de('S', x0, x1, z0, z1, -18.0), y + 1.75); z.d('marco', 'Retrato_Sala_Comun', pos, ry)
    pos, ry = z.en_muro(mu['N'], u_de('N', x0, x1, z0, z1, -18.0), y + 2.6); z.d('emblema_casa_Gryffindor', 'Emblema_Sala_Comun', pos, ry)
    librerias(z, mu['E'], u_de('E', x0, x1, z0, z1, 20.2), 2.6, y, 'SalaComun_S')
    librerias(z, mu['E'], u_de('E', x0, x1, z0, z1, 28.8), 2.6, y, 'SalaComun_N')
    z.d('candelabro_pie', 'Candelabro_Sala_Comun', (-13.0, y, 30.0), 0)
    z.d('cofre', 'Cofre_Sala_Comun', (-23.2, y, 29.9), ry_hacia(1, -0.4))
    z.d('pagina', 'Pagina_3', (-23.2, y + 0.35, 29.9), 0)
    antorchas_muro(z, mu['S'], (u_de('S', x0, x1, z0, z1, -21.5), u_de('S', x0, x1, z0, z1, -14.5)), y, 2.4, 'SalaComun_S')
    z.sondas.append(((-18, y + 2.2, 24.5), (12.5, 5.5, 13.5)))
    # progreso: el elfo encadenado (ElfoEncadenado.cs); cada emblema colocado en el atril rompe una de sus cadenas
    pos, ry = z.en_muro(mu['S'], u_de('S', x0, x1, z0, z1, -23.0), y, sep=0.55); z.d('elfo', 'Elfo_Encadenado', pos, ry, pared=False)
    return z

def criptas():
    """Nivel inferior bajo el claustro: escalera larga, sala de criptas con loculos y un tunel corto sin salida que acaba
    en una camara con un cofre (algo que encontrar)."""
    z = Zona('Criptas'); m = z.m; rng = random.Random('criptas')
    y = -4.2; x0, x1, z0, z1 = 19, 31, 56.5, 68.5
    xs = [19, 23, 27, 31]; zs = [56.5, 60.5, 64.5, 68.5]; ys, alz = 2.1, 2.0
    pasillo(z, 'Criptas', (25.0, 44.1), (25.0, z0 - T), PUERTA_CRIPTA['w'], 0.0, y, 1.0, 1.0 + 24 * 0.4, PUERTA_CRIPTA,
            antorchas=((2.4, 1), (6.4, -1), (10.4, 1)), mat='PiedraOscura')
    suelo_rect(m, x0 - T, x1 + T, z0 - T, z1 + T, y, 'Losa')
    mu = muros_rect(x0, x1, z0, z1, y, y + ys + alz + 0.7)
    mu['S'].hueco(u=u_de('S', x0, x1, z0, z1, 25.0), tipo='paso', **PUERTA_CRIPTA)
    mu['E'].hueco(u=u_de('E', x0, x1, z0, z1, 62.5), tipo='paso', **PUERTA_CRIPTA)      # tunel a la camara
    loculos = []
    for lado, lineas in (('N', xs), ('S', xs), ('O', zs), ('E', zs)):
        w_ = mu[lado]; us = sorted(u_de(lado, x0, x1, z0, z1, v) for v in lineas)
        for k, (ua, ub) in enumerate(zip(us[:-1], us[1:])):
            if k == 1 and lado in 'NSE': continue                                         # puertas y altar
            for yb in (0.25, 1.05):
                w_.hueco(u=(ua + ub) / 2, w=1.35, yb=yb, ys=yb + 0.55, R=None, tipo='nicho', fondo=0.5); loculos.append((lado, (ua + ub) / 2, yb))
    for lado, w_ in mu.items():
        techo = lambda u, w_=w_: altura_boveda(xs, zs, y + ys, alz, *(lambda p: (p[0], p[2]))(w_.p(u, 0, 0)), Rn=1.0)
        for h in w_.huecos: comprobar_hueco(w_, h, techo, f'Criptas {lado}')
        w_.construir(m, 'PiedraOscura')
        w_.moldura(m, y, 0.18, 0.1, 'PiedraOscura'); w_.moldura(m, y + ys - 0.1, 0.16, 0.14, 'PiedraOscura')
    for px in xs[1:-1]:
        for pz in zs[1:-1]: columna_baja(m, px, pz, y, y + ys, r=0.34, mat='PiedraOscura')
    boveda_cruceria(m, xs, zs, y + ys, alz, Rn=1.0, n=8, mat='PiedraOscura', nervio='PiedraOscura', ancho_nervio=0.22, ancho_fajon=0.36)
    for i, (lado, uc, yb) in enumerate(rng.sample(loculos, k=min(7, len(loculos)))):
        pos, ry = z.en_muro(mu[lado], uc, y + yb + 0.03, sep=-0.25); z.d('huesos_a' if i % 2 else 'huesos_b', f'Huesos_Cripta_{i}', pos, ry, esc=0.62)
    z.d('sarcofago', 'Sarcofago_Cripta', (25.0, y, 62.5), 0)
    z.d('urnas', 'Urnas_Cripta_0', (20.1, y, 67.5), 135); z.d('urnas', 'Urnas_Cripta_1', (29.9, y, 57.6), 315)
    pos, ry = z.en_muro(mu['N'], u_de('N', x0, x1, z0, z1, 25.0), y); z.d('altar', 'Altar_Criptas', (pos[0], y, pos[2] - 0.6), ry)
    z.d('velas_a', 'Velas_Altar_Criptas', (pos[0] + 0.9, y, pos[2] - 0.5), 70, esc=0.7)
    z.luz('Luz_Altar_Criptas', (pos[0], y + 1.5, pos[2] - 1.0), VELA, 1.6, 5, sombra=True)
    for lado, u_ in (('O', 2.0), ('N', 10.0)):
        raiz(m, rng, mu[lado], u_, y + ys + 0.5, esc=0.8)
    grieta(mu['O'], m, rng, 9.0, y + 0.4, n=7)
    # tunel corto y camara sin salida
    cx0, cx1, cz0, cz1 = 37.0, 41.0, 60.5, 64.5
    pasillo(z, 'Criptas_Tunel', (x1 + T, 62.5), (cx0 - T, 62.5), PUERTA_CRIPTA['w'], y, y, 2.6, 2.6, PUERTA_CRIPTA, mat='PiedraOscura', reja=(1.2, 'Final'))
    suelo_rect(m, cx0 - T, cx1 + T, cz0 - T, cz1 + T, y, 'Losa')
    mc = muros_rect(cx0, cx1, cz0, cz1, y, y + ys + 1.6)
    mc['O'].hueco(u=u_de('O', cx0, cx1, cz0, cz1, 62.5), tipo='paso', **PUERTA_CRIPTA)
    mc['E'].hueco(u=u_de('E', cx0, cx1, cz0, cz1, 62.5), tipo='paso', **PUERTA_CRIPTA)   # salida de la cripta (final)
    for lado, w_ in mc.items():
        w_.construir(m, 'PiedraOscura'); w_.moldura(m, y, 0.18, 0.1, 'PiedraOscura')
    boveda_cruceria(m, [cx0, cx1], [cz0, cz1], y + ys + 0.5, 1.0, Rn=1.0, n=8, mat='PiedraOscura', nervio='PiedraOscura', ancho_nervio=0.2, ancho_fajon=0.3)
    z.d('cofre', 'Cofre_Anuario', (39.6, y, 62.5), ry_hacia(-1, 0))   # progreso: aqui esta el anuario perdido
    ps_, rs_ = z.en_muro(mc['N'], u_de('N', cx0, cx1, cz0, cz1, 39.0), y + 1.3); z.d('sello_anuario', 'Sello_Anuario', ps_, rs_, pared=False)   # sello de las cuatro casas
    # final: escalera que sube hacia la luz detras de una losa (SalidaCripta.cs: se hunde al coger el anuario con el elfo libre)
    pasillo(z, 'Criptas_Salida', (cx1 + T, 62.5), (cx1 + T + 9.0, 62.5), PUERTA_CRIPTA['w'], y, y + 2.8, 1.2, 8.0, PUERTA_CRIPTA, mat='PiedraOscura')
    m.caja((cx1 + T + 9.0, y + 2.6, 62.5 - 2.0), (cx1 + T + 9.4, y + 6.4, 62.5 + 2.0), 'PiedraOscura')   # tapa el final del tunel
    z.d('salida_cripta', 'Salida_Cripta', (cx1 + T + 0.2, y, 62.5), ry_hacia(-1, 0), pared=False)
    z.d('velas_c', 'Velas_Camara', (40.3, y, 61.3), 20, esc=0.8)
    z.luz('Luz_Velas_Camara', (40.2, y + 0.5, 61.4), VELA, 1.2, 3.5)
    rocas(m, rng, 38.0, 64.0, 0, 0, 0.5, 0.35, 6, (0.2, 0.4), 'PiedraOscura', apoyo=Apoyo(y), sillar=True)
    z.niebla.append(dict(centro=(25, y + 1.5, 62.5), tam=(13, 4, 13), densidad=0.07, color=(0.012, 0.013, 0.012)))
    z.sondas.append(((25, y + 1.5, 62.5), (12.5, 4.5, 12.5)))
    return z

# ---------------------------------------------------------------- escala del mapa
# Las salas se disenan con las medidas de abajo y al final se agranda todo por igual (arquitectura, posiciones,
# luces, niebla, escombros y rejas); los muebles y objetos conservan su tamano real. Ivan lo pidio mas amplio (dic. 2026).
ESCALA = float(os.environ.get('ESCALA_MAPA', '1.0'))   # 1,3 agrandaba las salas, pero Ivan quiere mas zonas, no salas mas grandes

def _uv_proyectada(p, uv):
    """True si la UV del vertice es la proyeccion de geo.uv_proy (proporcional a la posicion): esas se escalan para
    no estirar la textura. Las UV a mano (perfiles, modelos cargados) se dejan igual."""
    P_ = _geo.P; cands = ((p[0] / P_, p[2] / P_), (p[0] / P_, -p[2] / P_), (p[2] / P_, p[1] / P_), (-p[2] / P_, p[1] / P_),
                          (p[0] / P_, p[1] / P_), (-p[0] / P_, p[1] / P_))
    return any(abs(uv[0] - c[0]) < 1e-4 and abs(uv[1] - c[1]) < 1e-4 for c in cands)

def _escalar_malla(m, k):
    vt = []
    for p, uv in zip(m.v, m.vt):
        vt.append((uv[0] * k, uv[1] * k) if _uv_proyectada(p, uv) else uv)
    m.v = [np.asarray(p, float) * k for p in m.v]; m.vt = vt

COLGADOS = {'cadenas': 2.92, 'candelabro': 2.6}   # alto de lo que cuelga del techo (su pivote esta abajo)

def escalar(z, k):
    if abs(k - 1) < 1e-6: return
    for mm in [z.m, z.sucio] + [x[1] for x in z.extra]: _escalar_malla(mm, k)
    def e3(p): return r3(tuple(float(c) * k for c in p))
    for d in z.deco:
        d['pos'] = e3(d['pos'])
        if d['p'] == 'reja': d['s'] = round(d['s'] * k, 4)     # la reja va encajada en su hueco, que crece con la sala
        if d['p'] in COLGADOS:                                     # cuelgan de la boveda: se sube el pie para que la parte de arriba siga tocandola
            x_, y_, z_ = d['pos']; d['pos'] = r3((x_, y_ + COLGADOS[d['p']] * (k - 1), z_))
    for L in z.luces: L['pos'] = e3(L['pos']); L['r'] = round(L['r'] * k, 2)
    for nb in z.niebla: nb['centro'] = e3(nb['centro']); nb['tam'] = e3(nb['tam'])
    z.sondas = [(e3(c), e3(t)) for c, t in z.sondas]
    for hz in z.haces: hz['pos'] = e3(hz['pos']); hz['ancho'] *= k; hz['alto'] *= k
    for e in z.esc: e['pos'] = e3(e['pos']); e['esc'] = round(e['esc'] * k, 4)   # escombros: parte de la ruina, crecen con ella

def construir():
    zonas = {z.nombre: z for z in (vestibulo(), gryffindor(), hufflepuff(), ravenclaw(), slytherin(),
                                   claustro(), galeria(), sala_comun(), criptas())}
    for z in zonas.values(): escalar(z, ESCALA)
    return zonas
