"""Mas definicion para los modelos de TRELLIS (Ivan, dic. 2026: "se siguen viendo poco definidos").
1. Realce de nitidez (mascara de enfoque) en las texturas de color de TRELLIS. Se apunta en nitidez_hecha.json para
   no enfocar dos veces la misma textura (si se reexporta un modelo, su textura nueva se enfoca la proxima vez).
2. Normal maps de detalle repetibles (madera, piedra y metal): Unity los pone como Detail Normal Map en los materiales
   de TRELLIS para que de cerca no se vea la textura emborronada (lo hace Anuario > Detalle de modelos, ver detalle.json).
Uso: python detalle.py"""
import os, json, hashlib, numpy as np
from PIL import Image, ImageFilter
import rutas, modelos_trellis

AQUI = os.path.dirname(os.path.abspath(__file__))
TEX = os.path.normpath(os.path.join(AQUI, '..', 'Assets', '_Anuario', 'Texturas'))
HECHA = os.path.join(AQUI, 'nitidez_hecha.json')

# material de detalle de cada modelo de TRELLIS (por carpeta)
CATEGORIA = {
    'madera': ['alacena_despensa', 'armero', 'barriles', 'cajas', 'estante_venenos', 'libreria_obra', 'mesa_estudio', 'mesa_frascos_a',
               'mesa_frascos_b', 'mesa_larga', 'mesa_pergaminos', 'telescopio', 'utensilios', 'sillon', 'troncos', 'rastrillo', 'tapiz', 'mesita', 'raices_colgantes'],
    'piedra': ['altar', 'estatua_caballero', 'sarcofago_abierto', 'serpiente', 'chimenea', 'cristales_a', 'cristales_b', 'trono',
               'hongos_a', 'hongos_b', 'huesos_a', 'huesos_b', 'columna_caida', 'cascotes_a', 'cascotes_b',
               'losa_partida', 'banco_piedra', 'pozo', 'urnas', 'marco_gotico'],
    'metal': ['armadura', 'antorcha', 'esfera_armilar', 'emblema_casa', 'bola_cristal', 'velas_a', 'velas_b', 'velas_c', 'emblema', 'marco_tallado', 'sello_anuario'],
}

def carpetas_trellis():
    out = {}
    for sm, (cat, *_r) in modelos_trellis.MODELOS.items():
        out[sm[3:].lower()] = f'{rutas.MODELOS}/{cat}/{sm[3:].lower()}'
    out['marco_tallado'] = f'{rutas.MODELOS}/Decoracion/marco_tallado'
    hecha_reset = None
    for n, (cat, origen) in rutas.MODELO.items():
        if origen == rutas.TRELLIS or origen.startswith(rutas.TRELLIS): out[n] = f'{rutas.MODELOS}/{cat}/{n}'
    return {k: v for k, v in out.items() if os.path.isdir(v)}

def enfocar():
    hecha = json.load(open(HECHA)) if os.path.exists(HECHA) else {}
    n = 0
    for nombre, d in sorted(carpetas_trellis().items()):
        p = f'{d}/{nombre}_color.jpg'
        if not os.path.exists(p): continue
        h = hashlib.md5(open(p, 'rb').read()).hexdigest()
        if hecha.get(nombre) == h: continue                       # ya enfocada (y no ha cambiado)
        im = Image.open(p).convert('RGB')
        r = 1.6 if im.width >= 4096 else 1.2
        im = im.filter(ImageFilter.UnsharpMask(radius=r, percent=70, threshold=2))
        im.save(p, quality=93)
        hecha[nombre] = hashlib.md5(open(p, 'rb').read()).hexdigest(); n += 1
    json.dump(hecha, open(HECHA, 'w'), indent=1, sort_keys=True)
    print('texturas enfocadas:', n)

def ruido(n, beta, seed, ax=None):
    r = np.random.default_rng(seed); f = np.fft.fftfreq(n)
    fx, fy = f[None, :], f[:, None]
    if ax == 'vetas': k = np.sqrt((fx * 0.12) ** 2 + fy ** 2)   # estirado en x: vetas de madera
    else: k = np.sqrt(fx ** 2 + fy ** 2)
    k[0, 0] = 1
    spec = (r.normal(size=(n, n)) + 1j * r.normal(size=(n, n))) / k ** beta; spec[0, 0] = 0
    x = np.real(np.fft.ifft2(spec)); return (x - x.mean()) / x.std()

def normal(h, fuerza, nombre):
    dx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * fuerza; dy = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * fuerza
    v = np.dstack([-dx, dy, np.ones_like(h)]); v /= np.linalg.norm(v, axis=2, keepdims=True)
    p = f'{TEX}/T_Detalle_{nombre}_Normal.png'
    Image.fromarray(((v * 0.5 + 0.5) * 255).astype(np.uint8)).save(p); return p

def detalles():
    n = 512
    madera = ruido(n, 1.1, 21, 'vetas') * 0.8 + ruido(n, 0.6, 22) * 0.2
    piedra = ruido(n, 0.9, 23) * 0.6 + ruido(n, 0.4, 24) * 0.4
    rayas = np.zeros((n, n))
    rng = np.random.default_rng(25)
    for _ in range(140):                                          # aranazos finos del metal
        y0, x0, L, a = rng.integers(0, n), rng.integers(0, n), rng.integers(20, 120), rng.uniform(0, np.pi)
        t = np.arange(L); xs = (x0 + t * np.cos(a)).astype(int) % n; ys = (y0 + t * np.sin(a)).astype(int) % n
        rayas[ys, xs] -= rng.uniform(0.5, 1.0)
    metal = ruido(n, 0.5, 26) * 0.25 + rayas
    for h, f, nom in ((madera, 1.2, 'Madera'), (piedra, 1.6, 'Piedra'), (metal, 0.9, 'Metal')): print(normal(h, f, nom))
    cat = {nombre: c for c, lista in CATEGORIA.items() for nombre in lista}
    json.dump({k: cat.get(k, 'piedra') for k in carpetas_trellis()}, open(os.path.join(AQUI, 'detalle.json'), 'w'), indent=1, sort_keys=True)

if __name__ == '__main__':
    enfocar(); detalles()
