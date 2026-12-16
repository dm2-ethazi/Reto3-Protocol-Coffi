"""
Texturas de la interfaz (IMGUI) del Anuario: marco de panel, botones, separador y círculo alquímico.

Uso (desde unity/Herramientas):  python ui_texturas.py
Necesita: pip install pillow numpy. Escribe los PNG en Assets/_Anuario/Resources/UI (los carga EstiloUI.cs).

Estilo propio, inspirado en interfaces de fantasía oscura: líneas finas de oro viejo sobre la noche del contrato
(#1B2340), esquinas achaflanadas con abanico de arcos y rombo, botones con las puntas en flecha y un separador con
un ojo en el centro. Se dibuja a 4x y se reduce para que las líneas salgan suaves.
- UI_Panel.png (512x512): marco en 9 trozos; EstiloUI usa 160 px de borde.
- UI_Boton*.png (512x128): botón en 3 trozos (64 px a cada lado). Normal, foco y pulsado.
- UI_Separador.png (1024x64) y UI_Circulo.png (1024x1024, blanco: el color lo pone EstiloUI).

Tres estilos (EstiloUI.Estilo), elegidos mirando juegos de fantasía oscura (Souls, Darkest Dungeon, Blasphemous) para
que pegue con la cripta, que es negra y cálida:
- Brasa (pausa, ajustes, HUD y avisos): UI_Brasa_Panel (512, borde 160), negro cálido opaco con filetes color hueso
  que se apagan en las puntas, y UI_Brasa_Foco (512x64), la opción elegida brillando como una brasa.
- Pergamino (anuario, nota y fichas): UI_Pergamino (1024, borde 300), pergamino con los bordes quemados.
- Piedra (menú principal y confirmaciones): UI_Piedra_Panel (1024, borde 200), losa con marco de hierro y remaches,
  y UI_Piedra_Boton*.png (512x128, 3 trozos de 64 px).
- UI_Separador_Blanco.png: el separador del ojo en blanco, para teñirlo con el color de cada estilo.
- UI_Sello.png (256): sello de lacre gris para teñirlo con el color de la casa (ficha de los retratos).
- UI_Hoja_Ficha.png (880x1080, el papel con 44 px de margen para la sombra): hoja suelta de papel viejo de la ficha,
  entera (sin 9 trozos), con bordes deshilachados, esquina doblada, pliegues y manchas.
"""
import math
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

AQUI = os.path.dirname(os.path.abspath(__file__))
SALIDA = os.path.normpath(os.path.join(AQUI, "..", "Assets", "_Anuario", "Resources", "UI"))
K = 4                                     # supermuestreo

NOCHE = (27, 35, 64)                      # #1B2340 (paleta del contrato)
NOCHE_OSCURA = (15, 19, 38)
ORO = (217, 176, 97)                      # oro viejo
ORO_CLARO = (255, 181, 97)                # antorcha #FFB561
ORO_SOMBRA = (120, 90, 45)


def lienzo(w, h):
    return Image.new("RGBA", (w * K, h * K), (0, 0, 0, 0))


def reducir(img):
    return img.resize((img.width // K, img.height // K), Image.LANCZOS)


def con_alfa(c, a):
    return (c[0], c[1], c[2], int(255 * a))


def linea(d, pts, c, ancho):
    d.line([(x * K, y * K) for x, y in pts], fill=c, width=max(1, int(ancho * K)), joint="curve")


def arco(d, cx, cy, r, a0, a1, c, ancho):
    d.arc([(cx - r) * K, (cy - r) * K, (cx + r) * K, (cy + r) * K], a0, a1, fill=c, width=max(1, int(ancho * K)))


def circulo(d, cx, cy, r, relleno=None, borde=None, ancho=1.0):
    d.ellipse([(cx - r) * K, (cy - r) * K, (cx + r) * K, (cy + r) * K], fill=relleno, outline=borde,
              width=max(1, int(ancho * K)) if borde else 0)


def rombo(d, cx, cy, r, relleno=None, borde=None, ancho=1.0):
    p = [(cx * K, (cy - r) * K), ((cx + r) * K, cy * K), (cx * K, (cy + r) * K), ((cx - r) * K, cy * K)]
    d.polygon(p, fill=relleno, outline=borde, width=max(1, int(ancho * K)) if borde else 0)


def chaflan(x0, y0, x1, y1, c):
    """Rectángulo con las cuatro esquinas cortadas a 45 grados (c = largo del corte)."""
    return [(x0 + c, y0), (x1 - c, y0), (x1, y0 + c), (x1, y1 - c), (x1 - c, y1), (x0 + c, y1), (x0, y1 - c), (x0, y0 + c)]


def poligono(d, pts, relleno=None, borde=None, ancho=1.0):
    q = [(x * K, y * K) for x, y in pts]
    if relleno:
        d.polygon(q, fill=relleno)
    if borde:
        d.line(q + [q[0]], fill=borde, width=max(1, int(ancho * K)), joint="curve")


def sombra(img, radio=10, alfa=0.6):
    """Sombra negra difusa bajo lo dibujado (separa el panel de la escena)."""
    a = img.split()[3].filter(ImageFilter.GaussianBlur(radio * K))
    s = Image.new("RGBA", img.size, (0, 0, 0, 0))
    s.putalpha(a.point(lambda v: int(v * alfa)))
    s.alpha_composite(img)
    return s


def brillo(img, color, radio, fuerza):
    """Halo del color dado alrededor de las líneas (para el foco de los botones)."""
    a = img.split()[3].filter(ImageFilter.GaussianBlur(radio * K)).point(lambda v: int(min(255, v * fuerza)))
    h = Image.new("RGBA", img.size, color + (0,))
    h.putalpha(a)
    h.alpha_composite(img)
    return h


# ------------------------------------------------------------------ panel
def panel():
    S = 512
    img = lienzo(S, S)
    d = ImageDraw.Draw(img)
    o, ch = 22, 34                                     # margen exterior (para la sombra) y corte de las esquinas
    exterior = chaflan(o, o, S - o, S - o, ch)
    poligono(d, exterior, relleno=NOCHE + (255,))
    # degradado hacia dentro en el borde (solo perpendicular al borde, para que el 9-slice no lo deforme)
    for i in range(26):
        a = int(70 * (1 - i / 26) ** 2)
        poligono(d, chaflan(o + 3 + i, o + 3 + i, S - o - 3 - i, S - o - 3 - i, max(4, ch - i * 0.4)), borde=NOCHE_OSCURA + (a,), ancho=1.1)
    poligono(d, exterior, borde=ORO + (255,), ancho=4.5)
    # filete interior: se corta en las esquinas, donde va el adorno
    m, fin = 44, 128
    oro_t = con_alfa(ORO, 0.55)
    for a, b in (((fin, m), (S - fin, m)), ((fin, S - m), (S - fin, S - m)), ((m, fin), (m, S - fin)), ((S - m, fin), (S - m, S - fin))):
        linea(d, [a, b], oro_t, 2.2)
    for sx, sy in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        cx = o if sx > 0 else S - o
        cy = o if sy > 0 else S - o
        X = lambda v: cx + sx * (v - o)
        Y = lambda v: cy + sy * (v - o)
        # abanico de arcos desde la esquina
        a0 = {(1, 1): 0, (-1, 1): 90, (-1, -1): 180, (1, -1): 270}[(sx, sy)]
        for r, al in ((92, 0.85), (104, 0.4)):
            arco(d, cx, cy, r, a0, a0 + 90, con_alfa(ORO, al), 2.4)
        # escalón art déco: el filete interior gira hacia el chaflán antes de llegar al rincón
        linea(d, [(X(fin), Y(m)), (X(m + 22), Y(m)), (X(m), Y(m + 22)), (X(m), Y(fin))], oro_t, 2.2)
        # rombo con gema de antorcha en el chaflán
        rx, ry = X(o + ch * 0.5 + 12), Y(o + ch * 0.5 + 12)
        rombo(d, rx, ry, 17, relleno=NOCHE_OSCURA + (255,), borde=ORO + (255,), ancho=3)
        rombo(d, rx, ry, 7, relleno=ORO_CLARO + (255,))
        # remate de cada brazo del filete: punto y espiral corta
        for ex, ey, ang in ((X(fin), Y(m), 0 if sx > 0 else 180), (X(m), Y(fin), 90 if sy > 0 else 270)):
            circulo(d, ex, ey, 4.5, relleno=ORO + (255,))
        # rayos cortos entre los dos arcos (como un sol a medias)
        for i in range(1, 6):
            t = math.radians(a0 + i * 15)
            linea(d, [(cx + math.cos(t) * 96, cy + math.sin(t) * 96), (cx + math.cos(t) * 101, cy + math.sin(t) * 101)], con_alfa(ORO, 0.7), 2)
    return reducir(sombra(img, 7, 0.75))


# ------------------------------------------------------------------ botones
def boton(estado):
    W, H = 512, 128
    img = lienzo(W, H)
    d = ImageDraw.Draw(img)
    p, y0, y1 = 10, 18, 110                                      # punta, borde de arriba y de abajo
    mid = (y0 + y1) / 2
    forma = [(p, mid), (p + 44, y0), (W - p - 44, y0), (W - p, mid), (W - p - 44, y1), (p + 44, y1)]
    arriba, abajo = {"normal": ((34, 42, 74), (16, 20, 40)), "foco": ((58, 62, 96), (30, 32, 58)),
                     "pulsado": ((12, 15, 30), (24, 29, 52))}[estado]
    # relleno con degradado vertical (el estirado en 3 trozos es horizontal, así que no lo deforma)
    mascara = Image.new("L", img.size, 0)
    ImageDraw.Draw(mascara).polygon([(x * K, y * K) for x, y in forma], fill=255)
    grad = np.zeros((H * K, W * K, 4), np.uint8)
    t = np.clip((np.arange(H * K) / K - y0) / (y1 - y0), 0, 1)[:, None]
    for i in range(3):
        grad[..., i] = (arriba[i] * (1 - t) + abajo[i] * t).astype(np.uint8)
    grad[..., 3] = np.array(mascara)
    img = Image.alpha_composite(img, Image.fromarray(grad, "RGBA"))
    d = ImageDraw.Draw(img)
    filete = {"normal": con_alfa(ORO, 0.8), "foco": ORO_CLARO + (255,), "pulsado": ORO + (255,)}[estado]
    poligono(d, forma, borde=filete, ancho=3.5)
    interior = [(p + 14, mid), (p + 50, y0 + 8), (W - p - 50, y0 + 8), (W - p - 14, mid), (W - p - 50, y1 - 8), (p + 50, y1 - 8)]
    poligono(d, interior, borde=con_alfa(ORO, 0.3 if estado != "foco" else 0.55), ancho=1.6)
    # gemas en las puntas
    gema = ORO_CLARO if estado == "foco" else ORO
    for x in (p + 30, W - p - 30):
        rombo(d, x, mid, 9, relleno=gema + (255,))
    if estado == "foco":
        img = brillo(img, ORO_CLARO, 5, 0.9)
    return reducir(img)


# ------------------------------------------------------------------ separador
def separador():
    W, H = 1024, 64
    img = lienzo(W, H)
    d = ImageDraw.Draw(img)
    c, cy = W / 2, H / 2
    # dos líneas que se apagan hacia fuera
    for lado in (-1, 1):
        n = 60
        for i in range(n):
            x0 = c + lado * (70 + i * 6.8)
            x1 = c + lado * (70 + (i + 1) * 6.8)
            a = (1 - i / n) ** 1.3
            linea(d, [(x0, cy), (x1, cy)], con_alfa(ORO, a), 2.2)
        for dx, r in ((120, 6), (175, 4)):
            rombo(d, c + lado * dx, cy, r, relleno=con_alfa(ORO, 0.9))
        linea(d, [(c + lado * 70, cy - 9), (c + lado * 100, cy)], con_alfa(ORO, 0.7), 1.8)
        linea(d, [(c + lado * 70, cy + 9), (c + lado * 100, cy)], con_alfa(ORO, 0.7), 1.8)
    # ojo en el centro: dos arcos y la pupila de antorcha
    r = 60
    arco(d, c, cy + 44, r, 228, 312, ORO + (255,), 2.6)
    arco(d, c, cy - 44, r, 48, 132, ORO + (255,), 2.6)
    circulo(d, c, cy, 9.5, relleno=NOCHE_OSCURA + (255,), borde=ORO + (255,), ancho=2)
    circulo(d, c, cy, 4.5, relleno=ORO_CLARO + (255,))
    return reducir(img)


# ------------------------------------------------------------------ círculo alquímico (blanco; se tiñe en Unity)
def circulo_alquimico():
    S = 1024
    img = lienzo(S, S)
    d = ImageDraw.Draw(img)
    c = S / 2
    B = (255, 255, 255)
    circulo(d, c, c, 490, borde=B + (230,), ancho=3)
    circulo(d, c, c, 474, borde=B + (140,), ancho=1.5)
    for i in range(120):
        t = math.radians(i * 3)
        largo = 22 if i % 10 == 0 else 9
        linea(d, [(c + math.cos(t) * 474, c + math.sin(t) * 474), (c + math.cos(t) * (474 - largo), c + math.sin(t) * (474 - largo))],
              B + (200 if i % 10 == 0 else 110,), 2 if i % 10 == 0 else 1.3)
    circulo(d, c, c, 430, borde=B + (170,), ancho=2)
    # dos cuadrados cruzados (estrella de ocho puntas) y sus vértices marcados
    for giro in (0, 45):
        pts = [(c + math.cos(math.radians(giro + 45 + 90 * k)) * 430, c + math.sin(math.radians(giro + 45 + 90 * k)) * 430) for k in range(4)]
        poligono(d, pts, borde=B + (150,), ancho=1.8)
        for x, y in pts:
            circulo(d, x, y, 13, relleno=(0, 0, 0, 0), borde=B + (220,), ancho=2)
    circulo(d, c, c, 304, borde=B + (200,), ancho=2.4)
    # dos triángulos (arriba y abajo) dentro del círculo medio
    for giro in (-90, 90):
        pts = [(c + math.cos(math.radians(giro + 120 * k)) * 304, c + math.sin(math.radians(giro + 120 * k)) * 304) for k in range(3)]
        poligono(d, pts, borde=B + (130,), ancho=1.6)
    circulo(d, c, c, 150, borde=B + (180,), ancho=2)
    circulo(d, c, c, 138, borde=B + (90,), ancho=1.2)
    # cuatro lunas en los puntos cardinales del anillo de fuera (una por casa)
    for k in range(4):
        t = math.radians(90 * k)
        x, y = c + math.cos(t) * 367, c + math.sin(t) * 367
        circulo(d, x, y, 26, borde=B + (210,), ancho=2)
        circulo(d, x + math.cos(t) * 9, y + math.sin(t) * 9, 21, relleno=B + (60,))
    return reducir(img)


# ------------------------------------------------------------------ ruido (numpy)
def ruido(w, h, escala, semilla, octavas=4):
    """Ruido de valor suave (0..1) sumando octavas de ruido aleatorio ampliado."""
    rng = np.random.default_rng(semilla)
    total = np.zeros((h, w), np.float32)
    peso, suma = 1.0, 0.0
    for o in range(octavas):
        n = max(2, int(escala * 2 ** o))
        base = rng.random((n, n)).astype(np.float32)
        im = Image.fromarray((base * 255).astype(np.uint8)).resize((w, h), Image.BICUBIC)
        total += np.asarray(im, np.float32) / 255 * peso
        suma += peso
        peso *= 0.5
    return total / suma


def a_imagen(rgb, alfa):
    out = np.dstack([np.clip(rgb, 0, 255), np.clip(alfa, 0, 255)]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def distancia_borde(w, h, o):
    """Distancia (px) de cada píxel al borde del rectángulo con margen o (negativa fuera)."""
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    return np.minimum(np.minimum(x - o, w - 1 - o - x), np.minimum(y - o, h - 1 - o - y))


# ------------------------------------------------------------------ estilo Brasa
HUESO = (222, 208, 184)
NEGRO_CALIDO = (16, 12, 10)


def brasa_panel():
    S, o = 512, 22
    d = distancia_borde(S, S, o)
    # fondo opaco (el contrato pide texto sobre panel opaco) algo más oscuro hacia el borde, y sombra suave por fuera
    k = np.clip(d / 60, 0, 1)[..., None]
    rgb = np.array(NEGRO_CALIDO, np.float32) * (0.75 + 0.25 * k)
    alfa = np.where(d >= 0, 255, 200 * np.exp(-((-d) / 9) ** 2))
    img = a_imagen(rgb, alfa)
    # filetes color hueso arriba y abajo que se apagan en las esquinas (las esquinas son el trozo que no se estira)
    capa = lienzo(S, S)
    dd = ImageDraw.Draw(capa)
    for y, a in ((o + 1, 0.55), (o + 7, 0.18), (S - o - 2, 0.55), (S - o - 8, 0.18)):
        for i in range(0, S - 2 * o, 2):
            x = o + i
            f = min(1, min(x - o, S - o - x) / 150)
            linea(dd, [(x, y), (x + 2, y)], con_alfa(HUESO, a * f), 1.2)
    img.alpha_composite(reducir(capa))
    return img


def brasa_foco():
    W, H = 512, 64
    x = np.linspace(0, 1, W)[None, :]
    y = np.linspace(-1, 1, H)[:, None]
    a = (1 - x) ** 1.6 * (1 - y ** 6) * 120
    rgb = np.zeros((H, W, 3), np.float32) + np.array((232, 140, 60), np.float32)
    a[:, :6] = 255                                        # barra de brasa a la izquierda
    rgb[:, :6] = (255, 181, 97)
    return a_imagen(rgb, a)


# ------------------------------------------------------------------ estilo Pergamino
def pergamino():
    S, o = 1024, 30
    d = distancia_borde(S, S, o)
    n1, n2, fibra = ruido(S, S, 6, 11), ruido(S, S, 3, 12, 3), ruido(S, S, 40, 13, 2)
    # borde quemado: el corte va por donde la distancia al borde supera un umbral con ruido
    corte = d - (n2 - 0.5) * 70 - (n1 - 0.5) * 30
    base = np.array((200, 172, 126), np.float32) * (0.86 + 0.2 * n1[..., None]) * (0.96 + 0.06 * fibra[..., None])
    manchas = np.clip((ruido(S, S, 4, 14) - 0.62) * 3, 0, 1)[..., None]
    base = base * (1 - 0.25 * manchas)
    # oscurecido hacia el borde (chamuscado) y casi negro justo en el corte
    q = np.clip(corte / 70, 0, 1)[..., None]
    chamusco = np.array((70, 38, 16), np.float32)
    rgb = chamusco + (base - chamusco) * np.sqrt(q)
    rgb = np.where((corte < 6)[..., None], np.array((26, 14, 8), np.float32), rgb)
    alfa = np.clip((corte + 2) * 120, 0, 255)
    img = a_imagen(rgb, alfa)
    return sombra_np(img, 10, 0.8)


def sombra_np(img, radio, alfa):
    a = img.split()[3].filter(ImageFilter.GaussianBlur(radio))
    s = Image.new("RGBA", img.size, (0, 0, 0, 0))
    s.putalpha(a.point(lambda v: int(v * alfa)))
    s.alpha_composite(img)
    return s


# ------------------------------------------------------------------ estilo Piedra
HIERRO = (96, 88, 80)
HIERRO_CLARO = (150, 138, 120)
HIERRO_OSCURO = (22, 20, 18)


def piedra_textura(w, h, semilla, oscuro=1.0):
    n = ruido(w, h, 8, semilla, 5)
    g = ruido(w, h, 60, semilla + 1, 2)
    v = (32 + 22 * n + 8 * g) * oscuro
    # vetas finas
    veta = np.clip(1 - np.abs(ruido(w, h, 12, semilla + 2, 3) - 0.5) / 0.004, 0, 1)
    v = v * (1 - 0.25 * veta)
    return np.dstack([v * 1.05, v * 0.97, v * 0.9])


def remache(d, x, y, r):
    circulo(d, x, y, r + 2, relleno=HIERRO_OSCURO + (255,))
    circulo(d, x, y, r, relleno=HIERRO + (255,))
    circulo(d, x - r * 0.3, y - r * 0.35, r * 0.4, relleno=HIERRO_CLARO + (255,))


def piedra_panel():
    S, o = 1024, 26
    d = distancia_borde(S, S, o)
    rgb = piedra_textura(S, S, 21)
    k = np.clip(d / 140, 0, 1)[..., None]
    rgb = rgb * (0.55 + 0.45 * k)                         # más oscura hacia el marco
    img = a_imagen(rgb, np.where(d >= 0, 255, 0))
    capa = lienzo(S, S)
    dd = ImageDraw.Draw(capa)
    # marco de hierro: banda gruesa con bisel (claro arriba-izquierda, oscuro abajo-derecha) y filete interior
    for i, c in ((0, HIERRO_OSCURO), (3, HIERRO_CLARO), (6, HIERRO), (14, HIERRO_OSCURO), (24, HIERRO), (27, HIERRO_OSCURO)):
        poligono(dd, [(o + i, o + i), (S - o - i, o + i), (S - o - i, S - o - i), (o + i, S - o - i)], borde=c + (255,), ancho=3 if i < 20 else 2)
    for i in range(7, 14):
        poligono(dd, [(o + i, o + i), (S - o - i, o + i), (S - o - i, S - o - i), (o + i, S - o - i)], borde=HIERRO + (255,), ancho=1.5)
    # cantoneras en las esquinas con remaches
    for sx, sy in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        cx, cy = (o if sx > 0 else S - o), (o if sy > 0 else S - o)
        X = lambda v: cx + sx * v
        Y = lambda v: cy + sy * v
        poligono(dd, [(X(0), Y(0)), (X(120), Y(0)), (X(120), Y(18)), (X(40), Y(40)), (X(18), Y(120)), (X(0), Y(120))], relleno=HIERRO + (255,), borde=HIERRO_OSCURO + (255,), ancho=2.5)
        linea(dd, [(X(6), Y(112)), (X(6), Y(6)), (X(112), Y(6))], HIERRO_CLARO + (200,), 2)
        remache(dd, X(22), Y(22), 9)
        remache(dd, X(92), Y(10), 5)
        remache(dd, X(10), Y(92), 5)
    img.alpha_composite(reducir(capa))
    return sombra_np(img, 12, 0.85)


def piedra_boton(estado):
    W, H = 512, 128
    y0, y1, x0, x1 = 14, 114, 8, W - 8
    rgb = piedra_textura(W, H, 31, {"normal": 1.0, "foco": 1.15, "pulsado": 0.8}[estado])
    y = np.arange(H)[:, None, None]
    rgb = rgb * (1.1 - 0.3 * (y - y0) / (y1 - y0))      # luz de arriba
    if estado == "foco":                                  # resplandor carmesí desde dentro
        xx = np.linspace(-1, 1, W)[None, :, None]
        yy = np.linspace(-1, 1, H)[:, None, None]
        g = np.clip(1 - (xx ** 2 * 0.6 + yy ** 2), 0, 1)
        rgb = rgb * (1 - 0.3 * g) + g * np.array((75, 10, 8), np.float32)
    mascara = np.zeros((H, W)); mascara[y0:y1, x0:x1] = 255
    img = a_imagen(rgb, mascara)
    capa = lienzo(W, H)
    dd = ImageDraw.Draw(capa)
    claro = (205, 165, 100) if estado == "foco" else HIERRO_CLARO
    poligono(dd, [(x0, y0), (x1, y0), (x1, y1), (x0, y1)], borde=HIERRO_OSCURO + (255,), ancho=4)
    linea(dd, [(x0 + 3, y1 - 3), (x0 + 3, y0 + 3), (x1 - 3, y0 + 3)], claro + (255,), 2.5)
    linea(dd, [(x1 - 3, y0 + 3), (x1 - 3, y1 - 3), (x0 + 3, y1 - 3)], HIERRO_OSCURO + (255,), 2.5)
    poligono(dd, [(x0 + 9, y0 + 9), (x1 - 9, y0 + 9), (x1 - 9, y1 - 9), (x0 + 9, y1 - 9)], borde=claro + (90,), ancho=1.5)
    for x in (x0 + 26, x1 - 26):
        remache(dd, x, (y0 + y1) / 2, 6)
    img.alpha_composite(reducir(capa))
    return sombra_np(img, 4, 0.7)


def sello():
    """Sello de lacre en gris claro (EstiloUI lo tiñe con el color de la casa): borde irregular, relieve y anillo."""
    S = 256
    y, x = np.mgrid[0:S, 0:S].astype(np.float32)
    c = S / 2
    ang = np.arctan2(y - c, x - c)
    r = np.hypot(x - c, y - c)
    rng = np.random.default_rng(5)
    borde = 108 + sum(rng.uniform(2, 6) * np.sin(k * ang + rng.uniform(0, 6.28)) for k in (3, 5, 7, 11))
    dentro = np.clip(borde - r, 0, 1.5) / 1.5
    # relieve: luz de arriba a la izquierda sobre una cúpula baja, más un anillo hundido
    h = np.array(Image.fromarray((np.clip(1 - (r / borde) ** 2, 0, 1) ** 0.35 * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(4)), np.float32) / 255
    gy, gx = np.gradient(h)
    luz = np.clip(0.78 + (gx + gy) * 14, 0.4, 1.0)
    anillo = np.exp(-((r - 74) / 3.5) ** 2) * 0.35
    v = (luz - anillo) * 235
    rgb = np.dstack([v, v, v])
    img = a_imagen(rgb, dentro * 255)
    return sombra_np(img, 3, 0.6)


def separador_blanco():
    img = separador()
    a = img.split()[3]
    blanco = Image.new("RGBA", img.size, (255, 255, 255, 0))
    blanco.putalpha(a)
    return blanco


# ------------------------------------------------------------------ hoja de la ficha (entera, sin 9 trozos)
HOJA_TAM, HOJA_MARGEN = (880, 1080), 44        # textura y margen para la sombra; el papel ocupa el resto


def hoja_ficha():
    """
    Hoja suelta de papel viejo para la ficha de los retratos, dibujada entera (no se estira por trozos):
    borde deshilachado e irregular, algo torcida, una esquina doblada, dos pliegues de carta, manchas de humedad,
    un cerco de taza, bordes tostados por la edad y una sombra blanda que la despega del fondo.
    """
    W, H = HOJA_TAM
    m = HOJA_MARGEN
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    # la hoja algo torcida (0,7 grados): ningún borde va del todo recto
    a = math.radians(0.7)
    cx, cy = W / 2, H / 2
    xr = (xx - cx) * math.cos(a) + (yy - cy) * math.sin(a) + cx
    yr = -(xx - cx) * math.sin(a) + (yy - cy) * math.cos(a) + cy
    d = np.minimum(np.minimum(xr - m, W - 1 - m - xr), np.minimum(yr - m, H - 1 - m - yr))
    # borde: ondulación suave + deshilachado fino de las fibras
    n_lento, n_fino, n_fibra = ruido(W, H, 5, 41, 3), ruido(W, H, 70, 42, 2), ruido(W, H, 180, 43, 1)
    corte = d - (n_lento - 0.5) * 18 - (n_fino - 0.5) * 7 - (n_fibra - 0.5) * 4
    # un desgarro pequeño en el borde izquierdo
    desgarro = np.clip(1 - np.hypot((xr - m) / 16, (yr - H * 0.62) / 34), 0, 1) * 22
    corte = corte - desgarro * (0.6 + 0.8 * n_fino)

    # papel: color base, grano, fibras alargadas en horizontal y luz desigual (más claro arriba a la izquierda)
    grano = ruido(W, H, 220, 44, 1)
    fibras = np.asarray(Image.fromarray((ruido(W, H, 90, 45, 2) * 255).astype(np.uint8)).resize((W // 6, H)).resize((W, H), Image.BICUBIC), np.float32) / 255
    nubes = ruido(W, H, 4, 46, 4)
    base = np.array((214, 192, 150), np.float32)
    luz = 1.02 - 0.1 * ((xx / W) * 0.5 + (yy / H) * 0.5)
    rgb = base * (luz * (0.9 + 0.13 * nubes) * (0.97 + 0.05 * grano) * (0.98 + 0.04 * fibras))[..., None]
    # manchas de humedad (bordes más oscuros que el centro, como el agua al secarse)
    hum = ruido(W, H, 3, 47, 4)
    mancha = np.clip((hum - 0.6) * 6, 0, 1)
    orilla = np.clip(1 - np.abs(hum - 0.63) / 0.012, 0, 1)
    orilla = np.asarray(Image.fromarray((orilla * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2.5)), np.float32) / 255
    rgb = rgb * (1 - (0.06 * mancha + 0.07 * orilla)[..., None] * np.array((0.8, 1.0, 1.35), np.float32))
    # cerco de taza abajo a la izquierda
    r = np.hypot(xx - W * 0.27, yy - H * 0.8) + (ruido(W, H, 30, 48, 2) - 0.5) * 6
    tramo = np.clip(np.sin(np.arctan2(yy - H * 0.8, xx - W * 0.27) * 1.0 + 0.8) + 0.3, 0, 1)   # el cerco no se ve entero
    cerco = np.exp(-((r - 82) / 4) ** 2) * 0.12 * tramo + np.clip(1 - r / 82, 0, 1) * 0.03
    rgb = rgb * (1 - cerco[..., None] * np.array((0.6, 0.9, 1.3), np.float32))
    # moteado de óxido (foxing): puntitos marrones sueltos
    motas = np.clip((ruido(W, H, 120, 49, 1) - 0.9) * 9, 0, 1) * np.clip((nubes - 0.5) * 4, 0, 1)
    motas = np.asarray(Image.fromarray((motas * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(1.2)), np.float32) / 255
    rgb = rgb * (1 - 0.35 * motas[..., None] * np.array((0.7, 1.0, 1.4), np.float32))
    # bordes tostados por la edad (no quemados: marrón, no negro)
    q = np.clip(corte / 55, 0, 1)
    tostado = np.array((128, 86, 46), np.float32)
    rgb = tostado + (rgb - tostado) * (q ** 0.55)[..., None]

    # pliegues de carta: dos horizontales (doblada en tres) y uno vertical más flojo; cada pliegue es un lomo
    # con un lado iluminado y el otro en sombra, y una raya algo más oscura y gastada en el centro
    def pliegue(t, ancho, fuerza):
        return (-t / ancho) * np.exp(-(t / ancho) ** 2) * 2.3 * fuerza, np.exp(-(t / (ancho * 0.25)) ** 2) * fuerza
    sombreo = np.zeros((H, W), np.float32)
    gasto = np.zeros((H, W), np.float32)
    for t, an, f in ((yr - (m + (H - 2 * m) / 3) + (n_lento - 0.5) * 6, 9, 0.11),
                     (yr - (m + 2 * (H - 2 * m) / 3) + (n_lento - 0.5) * 6, 9, -0.1),
                     (xr - W / 2 + (n_lento - 0.5) * 5, 7, 0.06)):
        s, g = pliegue(t, an, f)
        sombreo += s
        gasto += np.abs(g)
    oscuro = np.clip(-sombreo, 0, None) + 0.9 * gasto      # la sombra del pliegue tira a marrón, no a gris
    rgb = rgb * (1 + np.clip(sombreo, 0, None))[..., None] * (1 - oscuro[..., None] * np.array((0.8, 1.0, 1.3), np.float32))
    # viñeta suave: el centro de la hoja recibe más luz que los bordes
    rgb = rgb * (1 - 0.12 * np.clip(1 - d / 260, 0, 1) ** 2)[..., None]

    # esquina de arriba a la derecha doblada hacia delante: el triángulo de la esquina desaparece y su reflejo
    # se ve encima como el revés del papel, algo más oscuro, con sombra sobre la hoja
    F = 62
    u, v = (W - 1 - m) - xr, yr - m                       # distancia al borde derecho y al de arriba
    fuera = u + v < F
    solapa = (u + v >= F) & (u <= F) & (v <= F) & (u + v < 2 * F)
    # sombra de la solapa sobre la hoja (hacia abajo a la izquierda de su pliegue)
    ds = np.clip(1 - (u + v - F) / (F * 1.25), 0, 1) * (u + v >= F) * np.clip(1 - np.maximum(u, v) / (F * 1.35), 0, 1)
    rgb = rgb * (1 - 0.5 * ds ** 1.3)[..., None]
    reves = np.array((188, 160, 116), np.float32) * (0.92 + 0.08 * nubes[..., None]) * (0.85 + 0.15 * np.clip((u + v - F) / F, 0, 1))[..., None]
    rgb = np.where(solapa[..., None], reves, rgb)
    lomo = np.exp(-((u + v - F) / 1.6) ** 2) * (u <= F) * (v <= F)
    rgb = rgb * (1 - 0.25 * lomo)[..., None]
    corte = np.where(fuera, -10, corte)
    corte = np.where(solapa, np.maximum(corte, 3), corte)

    alfa = np.clip((corte + 1.5) * 110, 0, 255)
    img = a_imagen(rgb, alfa)
    # sombra blanda, un poco hacia abajo y a la derecha (luz de las velas de arriba a la izquierda)
    a_sombra = img.split()[3].filter(ImageFilter.GaussianBlur(14))
    s = Image.new("RGBA", img.size, (8, 5, 3, 0))
    s.putalpha(a_sombra.point(lambda val: int(val * 0.75)))
    lienzo_s = Image.new("RGBA", img.size, (0, 0, 0, 0))
    lienzo_s.paste(s, (7, 11))
    lienzo_s.alpha_composite(img)
    return lienzo_s


def main():
    os.makedirs(SALIDA, exist_ok=True)
    piezas = {"UI_Panel": panel(), "UI_Boton": boton("normal"), "UI_Boton_Foco": boton("foco"),
              "UI_Boton_Pulsado": boton("pulsado"), "UI_Separador": separador(), "UI_Circulo": circulo_alquimico(),
              "UI_Brasa_Panel": brasa_panel(), "UI_Brasa_Foco": brasa_foco(), "UI_Pergamino": pergamino(),
              "UI_Piedra_Panel": piedra_panel(), "UI_Piedra_Boton": piedra_boton("normal"),
              "UI_Piedra_Boton_Foco": piedra_boton("foco"), "UI_Piedra_Boton_Pulsado": piedra_boton("pulsado"),
              "UI_Separador_Blanco": separador_blanco(), "UI_Sello": sello(),
              "UI_Hoja_Ficha": hoja_ficha()}
    for n, im in piezas.items():
        im.save(os.path.join(SALIDA, n + ".png"))
        print(n, im.size)


if __name__ == "__main__":
    main()
