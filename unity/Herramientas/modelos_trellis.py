"""Modelos generados con TRELLIS en la IA local que sustituyen a las piezas hechas a mano (piezas.py, piezas_casas.py).
Cada entrada: nombre de la pieza (SM_*) -> (categoria de Modelos/, texto para generar_3d, caras, ajuste).
  ajuste: como se escala el modelo para ocupar el sitio de la pieza vieja ('alto', 'ancho' o 'max' de su caja),
          o un numero: la altura final en metros (cuando las proporciones no se parecen a las de la pieza vieja).
El .glb sale en Documentos/3d; blender_trellis.py lo deja en Modelos/<categoria>/<nombre>/<nombre>.obj con sus texturas.
modular.py usa el de TRELLIS si existe y si no, la pieza a mano."""

MODELOS = {
 # ---- mobiliario
 'SM_Mesa_Estudio':     ('Mobiliario', 'old wooden study desk with drawers, open ancient book, quill and inkwell, rolled parchments and a small brass candlestick on top, medieval wizard school, game asset, isolated on plain grey background, PBR', 20000, 'ancho'),
 'SM_Mesa_Larga':       ('Mobiliario', 'long rustic medieval refectory table made of thick dark oak planks with turned legs and a stretcher, game asset, isolated on plain grey background, PBR', 12000, 'max'),
 'SM_Mesa_Pergaminos':  ('Mobiliario', 'small medieval writing table covered with scrolls, rolled parchments, sealing wax and an open map, wooden, game asset, isolated on plain grey background, PBR', 16000, 'max'),
 'SM_Mesa_Frascos_A':   ('Mobiliario', 'alchemist wooden worktable with glass potion flasks, bottles, a mortar and pestle and small vials with green liquid, game asset, isolated on plain grey background, PBR', 18000, 'max'),
 'SM_Mesa_Frascos_B':   ('Mobiliario', 'old potion brewing table with retorts, round glass flasks with purple and green liquids, herbs and a small cauldron, wooden, game asset, isolated on plain grey background, PBR', 18000, 'ancho'),
 'SM_Alacena_Despensa': ('Mobiliario', 'rustic wooden pantry cupboard with open shelves full of clay jars, sacks, cheese wheels and bottles, medieval kitchen, front view, game asset, isolated on plain grey background, PBR', 18000, 'max'),
 'SM_Estante_Venenos':  ('Mobiliario', 'dark wooden apothecary shelf with many small glass poison bottles, skull labels, green and purple liquids, medieval, front view, game asset, isolated on plain grey background, PBR', 18000, 'max'),
 'SM_Armero':           ('Mobiliario', 'medieval wooden weapon rack holding swords, spears and a round shield, iron fittings, front view, game asset, isolated on plain grey background, PBR', 16000, 'max'),
 'SM_Trono':            ('Mobiliario', 'gothic stone throne with tall carved backrest, armrests with lion heads and a red velvet cushion, castle hall, front view, game asset, isolated on plain grey background, PBR', 20000, 'alto'),
 'SM_Altar':            ('Mobiliario', 'ancient carved stone altar table with relief serpents, old candles and a ritual bowl on top, dungeon crypt, game asset, isolated on plain grey background, PBR', 16000, 'alto'),
 'SM_Sarcofago_Abierto':('Mobiliario', 'ancient stone sarcophagus with the heavy lid pushed aside and partly open, dark empty inside, weathered granite, crypt, game asset, isolated on plain grey background, PBR', 18000, 1.25),
 # ---- decoracion
 'SM_Tapiz':            ('Decoracion', 'medieval wall tapestry hanging from a wooden rod, embroidered heraldic pattern in red and gold, fringe at the bottom, front view, flat, game asset, isolated on plain grey background, PBR', 8000, 'alto'),
 'SM_Serpiente':        ('Decoracion', 'coiled stone serpent statue on a round pedestal, snake head raised, carved green stone, game asset, isolated on plain grey background, PBR', 16000, 'alto'),
 'SM_Armadura':         ('Decoracion', 'full medieval plate armor suit standing on a wooden stand, polished steel, holding a halberd, front view, game asset, isolated on plain grey background, PBR', 20000, 'alto'),
 'SM_Telescopio':       ('Decoracion', 'antique brass telescope on a wooden tripod stand, astronomy tower, game asset, isolated on plain grey background, PBR', 14000, 'alto'),
 'SM_Esfera_Armilar':   ('Decoracion', 'antique brass armillary sphere on a carved wooden stand, astronomy instrument, game asset, isolated on plain grey background, PBR', 16000, 'alto'),
 'SM_Bola_Cristal':     ('Decoracion', 'crystal ball on an ornate brass claw stand on top of a small round wooden pedestal table, fortune telling, game asset, isolated on plain grey background, PBR', 14000, 'alto'),
 'SM_Maceta_A':         ('Decoracion', 'old terracotta pot with a leafy magical plant with broad green leaves, game asset, isolated on plain grey background, PBR', 10000, 'alto'),
 'SM_Maceta_B':         ('Decoracion', 'tall clay planter with a spiky dark green magical plant with purple flowers, game asset, isolated on plain grey background, PBR', 10000, 'alto'),
 'SM_Tarros_Miel':      ('Decoracion', 'group of old clay and glass honey jars with cloth lids tied with string, honey dipper, game asset, isolated on plain grey background, PBR', 10000, 'max'),
 'SM_Utensilios':       ('Decoracion', 'freestanding wooden kitchen rack with copper frying pans, ladles, skimmers and small pots hanging from hooks on a top bar, medieval castle kitchen, front view, game asset, isolated on plain grey background, PBR', 12000, 'alto'),
 'SM_Huesos_A':         ('Decoracion', 'pile of old human bones and a skull on the floor, dungeon, game asset, isolated on plain grey background, PBR', 10000, 'max'),
 'SM_Huesos_B':         ('Decoracion', 'a skull resting on a few scattered old human bones and a ribcage fragment, small low pile, dusty, dungeon crypt, game asset, isolated on plain grey background, PBR', 8000, 'max'),
 'SM_Hongos_A':         ('Decoracion', 'cluster of glowing bioluminescent cave mushrooms of different sizes growing from mossy ground, teal glow, game asset, isolated on plain grey background, PBR', 10000, 'ancho'),
 'SM_Hongos_B':         ('Decoracion', 'small cluster of tall thin glowing cave mushrooms, cyan caps, mossy base, game asset, isolated on plain grey background, PBR', 10000, 'ancho'),
 'SM_Cristales_A':      ('Decoracion', 'cluster of large glowing blue magic crystals growing from a rock, game asset, isolated on plain grey background, PBR', 10000, 'max'),
 'SM_Cristales_B':      ('Decoracion', 'small cluster of pointed glowing pale blue crystals on a rock base, game asset, isolated on plain grey background, PBR', 10000, 'max'),
 # ---- iluminacion
 'SM_Velas_A':          ('Iluminacion', 'group of seven melted white wax candles of different heights on a small iron tray, dripping wax, unlit, game asset, isolated on plain grey background, PBR', 10000, 'max'),
 'SM_Velas_B':          ('Iluminacion', 'large cluster of many melted old wax candles on a stone ledge, dripping wax pools, unlit, game asset, isolated on plain grey background, PBR', 12000, 'max'),
 'SM_Velas_C':          ('Iluminacion', 'three small melted wax candles on a brass dish, unlit, game asset, isolated on plain grey background, PBR', 8000, 'max'),
}


# ---------------------------------------------------------------- uso desde modular.py
# radio de cada vela en unidades del modelo de TRELLIS, para encontrar las mechas
RADIO_VELA = {'SM_Velas_A': 0.09, 'SM_Velas_B': 0.07, 'SM_Velas_C': 0.1}
import os, numpy as np

def carpeta(nombre):
    """'SM_Mesa_Estudio' -> ('Modelos/Mobiliario/mesa_estudio', 'mesa_estudio') o None si no esta generado."""
    if nombre not in MODELOS: return None
    n = nombre[3:].lower(); return (f'Modelos/{MODELOS[nombre][0]}/{n}', n)

def vertices(path):
    """Vertices del OBJ en coordenadas de Unity (el importador de Unity invierte la X del archivo)."""
    V = np.array([list(map(float, l.split()[1:4])) for l in open(path) if l.startswith('v ')])
    V[:, 0] *= -1; return V

def mechas(V, radio):
    """Puntas de las velas (radio: radio tipico de una vela en unidades del modelo). Un vertice es candidato si es de
    lo mas alto en 0,6*radio a su alrededor y sobresale > 18 % de la altura sobre lo mas bajo en 2*radio (charcos y
    bandeja no cuentan). Los candidatos cercanos se agrupan (una vela) y la llama va en el mas alto (la mecha)."""
    alto = V[:, 1].max(); A = V[V[:, 1] > 0.15 * alto]; XZ = A[:, [0, 2]]
    cand = []
    for k in range(0, len(A), 512):                      # distancias por bloques: sin scipy y sin agotar memoria
        d = np.linalg.norm(XZ[k:k + 512, None, :] - XZ[None, :, :], axis=2)
        y = A[k:k + 512, 1]
        alto_cerca = np.where(d < 0.6 * radio, A[None, :, 1], -1).max(1)
        bajo_lejos = np.where(d < 2 * radio, A[None, :, 1], np.inf).min(1)
        ok = (y >= alto_cerca - 0.01 * alto) & (y - bajo_lejos > 0.18 * alto) & (y > 0.25 * alto)
        cand += list(A[k:k + 512][ok])
    if not cand: return []
    C = np.array(cand); padre = list(range(len(C)))
    def raiz(i):
        while padre[i] != i: padre[i] = padre[padre[i]]; i = padre[i]
        return i
    d = np.linalg.norm(C[:, None, [0, 2]] - C[None, :, [0, 2]], axis=2)
    for i, j in zip(*np.where((d < 0.5 * radio) & (np.abs(C[:, None, 1] - C[None, :, 1]) < 0.06 * alto))):
        padre[raiz(i)] = raiz(j)                          # enlace simple: el borde de una vela queda en un grupo
    grupos = {}
    for i in range(len(C)): grupos.setdefault(raiz(i), []).append(C[i])
    puntas = []
    for g in grupos.values():                            # llama en el centro del grupo, a la altura del punto mas alto
        g = np.array(g); puntas.append(np.array([g[:, 0].mean(), g[:, 1].max(), g[:, 2].mean()]))
    juntas = []
    for p in sorted(puntas, key=lambda p: -p[1]):
        if all(np.hypot(p[0] - q[0], p[2] - q[2]) > radio for q in juntas): juntas.append(p)
    return juntas

def pieza(c, nombre, malla_vieja, pf, colision=True):
    """Pone en el prefab pf el modelo de TRELLIS de 'nombre' ocupando el sitio de la pieza hecha a mano (malla_vieja,
    en coordenadas de Unity: frente hacia -Z). Devuelve (ancho, alto, fondo) finales o None si no hay modelo."""
    cf = carpeta(nombre)
    if cf is None or not os.path.exists(f'{c.BASE}/{cf[0]}/{cf[1]}.obj.meta'): return None
    ajuste = MODELOS[nombre][3]
    P = np.array(malla_vieja.v); pmn, pmx = P.min(0), P.max(0); pw, ph, pd = pmx - pmn
    V = vertices(f'{c.BASE}/{cf[0]}/{cf[1]}.obj'); tmn, tmx = V.min(0), V.max(0); tw, th, td = tmx - tmn
    giro = 180                                                          # TRELLIS mira a +Z: se gira para que mire a -Z
    if (pw - pd) * (tw - td) < 0 and abs(pw - pd) > 0.2 * max(pw, pd) and abs(tw - td) > 0.2 * max(tw, td):
        giro = 270; tw, td = td, tw                                     # su lado largo va en el otro eje: un cuarto de vuelta
    if isinstance(ajuste, (int, float)): s = ajuste / th
    else: s = ph / th if ajuste == 'alto' else (pw / tw if ajuste == 'ancho' else max(pw, ph, pd) / max(tw, th, td))
    s = round(float(s), 4)
    cx = float(pmn[0] + pmx[0]) / 2
    # pegado al muro (la pieza vieja acaba en z = 0): se alinea la trasera; si no, el centro
    cz = float(pmx[2]) - td * s / 2 if abs(pmx[2]) < 0.03 else float(pmn[2] + pmx[2]) / 2
    pos = (round(cx, 4), round(float(pmn[1]), 4), round(cz, 4))
    o = c.OBJ(cf[1], cf[0]); c.PI(o, 'Malla', pf.root, pos, giro, s)
    if nombre.startswith('SM_Velas'):
        import piezas, geo
        m = geo.M(); R = geo.rot(0, giro, 0)                             # las llamas en el mismo giro y escala que el modelo
        for p in mechas(V, RADIO_VELA.get(nombre, 0.05)):
            q = R @ (p * s) + np.array(pos); piezas.llama_vela(m, q[0], q[1] + 0.004, q[2])
        geo.guardar_obj(m, f'{c.BASE}/{cf[0]}/{cf[1]}_llamas.obj', colisiones=False)
        c.PI(c.OBJ(cf[1] + '_llamas', cf[0]), 'Llamas', pf.root)
    if colision:
        c.cube(pf.root, 'Colision', (cx, float(pmn[1]) + th * s / 2, cz), (tw * s * 0.85, th * s, td * s * 0.85), 'Madera')
    return (tw * s, th * s, td * s)
