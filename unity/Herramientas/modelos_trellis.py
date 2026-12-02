"""Modelos generados con TRELLIS en la IA local que sustituyen a las piezas hechas a mano (piezas.py, piezas_casas.py).
Cada entrada: nombre de la pieza (SM_*) -> (categoria de Modelos/, texto para generar_3d, caras, ajuste).
  ajuste: como se escala el modelo para ocupar el sitio de la pieza vieja ('alto', 'ancho', 'max' o 'planta' de su caja),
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
 'SM_Alacena_Despensa': ('Mobiliario', 'a tall rustic larder shelf rack made of thick wooden boards and posts, holding sacks of flour, clay pots, cheese wheels and hanging garlic, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 16000, 'max'),
 'SM_Estante_Venenos':  ('Mobiliario', 'a dark wooden apothecary cabinet with shelves of small dusty glass bottles and vials with dark green and murky purple liquids, cork stoppers, paper labels, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 16000, 'max'),
 'SM_Armero':           ('Mobiliario', 'medieval wooden weapon rack holding swords, spears and a round shield, iron fittings, front view, game asset, isolated on plain grey background, PBR', 16000, 'max'),
 'SM_Trono':            ('Mobiliario', 'gothic stone throne with tall carved backrest, armrests with lion heads and a red velvet cushion, castle hall, front view, game asset, isolated on plain grey background, PBR', 20000, 'alto'),
 'SM_Altar':            ('Mobiliario', 'ancient carved stone altar table with relief serpents, old candles and a ritual bowl on top, dungeon crypt, game asset, isolated on plain grey background, PBR', 16000, 'alto'),
 'SM_Sarcofago_Abierto':('Mobiliario', 'ancient stone sarcophagus with the heavy lid pushed aside and partly open, dark empty inside, weathered granite, crypt, game asset, isolated on plain grey background, PBR', 18000, 1.25),
 'SM_Libreria_Obra':    ('Mobiliario', 'a tall dark oak bookcase completely packed with books: every shelf full from side to side, hundreds of old leather books of varied heights and colors (brown, dark red, dark green, black), no empty space, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 16000, 'alto'),
 'SM_Chimenea':         ('Mobiliario', 'a medieval indoor fireplace (hearth) only: wide arched opening with soot-blackened back, flat stone mantel shelf on two carved stone pillars, sloped stone smoke hood above going up to the ceiling, grey stone blocks, front view, single object, game asset, isolated on plain grey background, PBR', 14000, 3.0),
 'SM_Sillon':           ('Mobiliario', 'a cozy old wingback armchair upholstered in worn dark red leather with brass studs, wooden feet, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 12000, 1.15),
 'SM_Cascotes_A':       ('Decoracion', 'a low pile of broken stone rubble from a collapsed vault: chunks of grey limestone blocks, gravel, dust and a few cracked bricks, flat bottom, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 12000, 'ancho'),
 'SM_Cascotes_B':       ('Decoracion', 'a large heap of collapsed masonry: big broken ashlar blocks, a fragment of a ribbed arch and smaller stones, flat bottom, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 14000, 'ancho'),
 'SM_Losa_Partida':     ('Decoracion', 'a cracked floor flagstone slab broken into three pieces, slightly raised, grey stone, flat, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 6000, 'ancho'),
 'SM_Raices_Colgantes': ('Decoracion', 'a curtain of thin dangling tree roots coming through a gap, long and tangled, dark brown, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 10000, 1.8),
 'SM_Emblema':          ('Decoracion', 'a small heraldic shield-shaped badge of enamel and gold with a gem in the center, magical school insignia, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 6000, 0.3),
 # raices de la boveda (Ivan, dic. 2026: las colgantes del palo no pegaban) y un emblema por casa con su animal
 'SM_Raices_Boveda':    ('Decoracion', 'heavy thick twisted tree roots hanging down from a broken stone ceiling crack, roots only, gnarled and knotted, dark wet bark, front view, realistic medieval fantasy style, aged and weathered, muted natural colors, single object, game asset, isolated on plain grey background, PBR', 20000, 1.8),
 'SM_Emblema_Gryffindor': ('Decoracion', 'a small heraldic shield-shaped badge with a roaring lion in raised relief, deep red enamel and gold metal rim, front view, realistic medieval fantasy style, aged and weathered, muted natural colors, single object, game asset, isolated on plain grey background, PBR', 16000, 0.3),
 'SM_Emblema_Ravenclaw':  ('Decoracion', 'a small heraldic shield-shaped badge with a spread-winged eagle in raised relief, blue enamel and bronze metal rim, front view, realistic medieval fantasy style, aged and weathered, muted natural colors, single object, game asset, isolated on plain grey background, PBR', 16000, 0.3),
 'SM_Emblema_Slytherin':  ('Decoracion', 'a small heraldic shield-shaped badge with a coiled serpent in raised relief, green enamel and silver metal rim, front view, realistic medieval fantasy style, aged and weathered, muted natural colors, single object, game asset, isolated on plain grey background, PBR', 16000, 0.3),
 'SM_Raices_Muro':      ('Decoracion', 'thick gnarled tree roots emerging from a vertical crack in a stone wall and creeping down across the wall surface, flat back, roots only with a little stone, dark brown bark, front view, realistic medieval fantasy style, aged and weathered, muted natural colors, single object, game asset, isolated on plain grey background, PBR', 20000, 1.8),
 'SM_Emblema_Hufflepuff': ('Decoracion', 'a small heraldic shield badge, yellow and black enamel divided field with a stylized walking badger in raised bronze relief, black iron rim, front view, realistic medieval fantasy style, aged and weathered, muted natural colors, single object, game asset, isolated on plain grey background, PBR', 16000, 0.3),
 'SM_Banco_Piedra':     ('Mobiliario', 'a long weathered stone bench carved from one block, simple legs, moss at the base, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 8000, 'ancho'),
 'SM_Pozo':             ('Decoracion', 'an old round stone well with a low wall of grey blocks, a broken wooden roof frame and a rusty iron bucket, dry, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 14000, 'ancho'),
 'SM_Urnas':            ('Decoracion', 'a group of three ancient clay funerary urns of different sizes with lids, cracked and dusty, crypt, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 8000, 'ancho'),
 'SM_Mesita':           ('Mobiliario', 'a small round dark oak side table with a carved pedestal leg, a candle and an old book on top, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 8000, 'alto'),
 'SM_Marco_Gotico':     ('Decoracion', 'a gothic carved stone picture frame with a pointed top and small pinnacles, portrait format, the center is an empty hole (see-through), front view, flat, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 10000, 2.6),
 'SM_Sello_Anuario':    ('Decoracion', 'a small round gold medallion with an engraved lion, badger, eagle and snake around a central gem, magical school crest, front view, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 6000, 0.5),
 # ---- decoracion
 'SM_Tapiz':            ('Decoracion', 'medieval wall tapestry hanging from a wooden rod, embroidered heraldic pattern in red and gold, fringe at the bottom, front view, flat, game asset, isolated on plain grey background, PBR', 8000, 'alto'),
 'SM_Serpiente':        ('Decoracion', 'coiled stone serpent statue on a round pedestal, snake head raised, carved green stone, game asset, isolated on plain grey background, PBR', 16000, 'alto'),
 'SM_Armadura':         ('Decoracion', 'full medieval plate armor suit standing on a wooden stand, polished steel, holding a halberd, front view, game asset, isolated on plain grey background, PBR', 20000, 'alto'),
 'SM_Telescopio':       ('Decoracion', 'antique brass telescope on a wooden tripod stand, astronomy tower, game asset, isolated on plain grey background, PBR', 14000, 'alto'),
 'SM_Esfera_Armilar':   ('Decoracion', 'antique brass armillary sphere on a carved wooden stand, astronomy instrument, game asset, isolated on plain grey background, PBR', 16000, 'alto'),
 'SM_Bola_Cristal':     ('Decoracion', 'a fortune teller crystal ball of clear glass with a faint blue mist inside, held by three bronze dragon claws on a short round dark wooden pedestal, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 12000, 0.75),
 'SM_Maceta_A':         ('Decoracion', 'old terracotta pot with a leafy magical plant with broad green leaves, game asset, isolated on plain grey background, PBR', 10000, 'alto'),
 'SM_Maceta_B':         ('Decoracion', 'tall clay planter with a spiky dark green magical plant with purple flowers, game asset, isolated on plain grey background, PBR', 10000, 'alto'),
 'SM_Tarros_Miel':      ('Decoracion', 'group of old clay and glass honey jars with cloth lids tied with string, honey dipper, game asset, isolated on plain grey background, PBR', 10000, 'max'),
 'SM_Utensilios':       ('Decoracion', 'a medieval castle kitchen wall rack: a dark wooden beam with iron hooks holding copper pots, ladles, a cleaver and bundles of dried herbs, wall mounted, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 10000, 0.65),
 'SM_Huesos_A':         ('Decoracion', 'pile of old human bones and a skull on the floor, dungeon, game asset, isolated on plain grey background, PBR', 10000, 'planta'),
 'SM_Huesos_B':         ('Decoracion', 'a skull resting on a few scattered old human bones and a ribcage fragment, small low pile, dusty, dungeon crypt, game asset, isolated on plain grey background, PBR', 8000, 'planta'),
 'SM_Hongos_A':         ('Decoracion', 'small clump of thin tall pale mushrooms with faint teal glowing caps on a mossy rock, realistic, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 8000, 'ancho'),
 'SM_Hongos_B':         ('Decoracion', 'small clump of thin tall pale mushrooms with faint teal glowing caps on a mossy rock, realistic, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 8000, 'ancho'),
 'SM_Cristales_A':      ('Decoracion', 'a group of dull blue-grey crystal shards emerging from a cracked cave rock, realistic geology, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 10000, 'max'),
 'SM_Cristales_B':      ('Decoracion', 'a group of dull blue-grey crystal shards emerging from a cracked cave rock, realistic geology, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 10000, 'max'),
 'SM_Columna_Caida':    ('Decoracion', 'fallen broken gothic stone column lying on the floor, cracked into three drum segments, weathered grey limestone, chipped edges, game asset, isolated on plain grey background, PBR', 8000, 'max'),
 # ---- iluminacion
 'SM_Troncos':          ('Iluminacion', 'a black wrought iron andiron fire grate holding a neat stack of split oak firewood logs with charred ends and glowing ember spots, unlit flames removed, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR', 8000, 0.55),
 'SM_Velas_A':          ('Iluminacion', 'group of seven melted white wax candles of different heights on a small iron tray, dripping wax, unlit, game asset, isolated on plain grey background, PBR', 10000, 'max'),
 'SM_Velas_B':          ('Iluminacion', 'large cluster of many melted old wax candles on a stone ledge, dripping wax pools, unlit, game asset, isolated on plain grey background, PBR', 12000, 'max'),
 'SM_Velas_C':          ('Iluminacion', 'three small melted wax candles on a brass dish, unlit, game asset, isolated on plain grey background, PBR', 8000, 'max'),
}


# trono (props.py): 'a carved grey stone throne with two lion heads on the armrests, tall back with a gothic rose relief, a deep red velvet cushion on the seat' + estilo comun
# marco de los retratos (modular.py, KIT_Marco_Retrato): 'an ornate carved dark walnut picture frame with carved acanthus leaves and a small crest on top, portrait format, the center is an empty hole (see-through), front view, flat' + estilo comun
# otros generados con TRELLIS que no sustituyen a una pieza (BrazoVarita, la antorcha y el rastrillo de las rejas de modular.py)
MANO = 'first person view of a right hand in a black leather glove firmly holding a slender wand, the hand seen from the back, forearm in a black wool robe sleeve, clean simple shapes, game asset, isolated on plain grey background, PBR'
RASTRILLO = 'a single flat portcullis panel made of dark aged oak beams in a tight grid with wide black iron straps and rivets, straight flat bottom edge, thin like a door, no frame, no posts, no feet, realistic medieval style, aged and weathered, muted natural colors, front view, single object, game asset, isolated on plain grey background, PBR'
ANTORCHA = 'medieval wall torch: wrought iron wall bracket plate with a ring holder and a slanted wooden torch handle wrapped in tarred cloth at the top, unlit, side view, game asset, isolated on plain grey background, PBR'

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
    elif ajuste == 'planta': s = min(pw / tw, pd / td)                  # que quepa en la planta de la vieja (huesos en los nichos)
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
