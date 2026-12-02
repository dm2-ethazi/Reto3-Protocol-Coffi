"""Atlas de grietas para los decals de los muros (sustituye a las grietas hechas con mallas en salas.py).

python grietas.py -> Assets/_Anuario/Texturas/Decals/T_Grieta_Albedo.png (RGBA) y T_Grieta_Normal.png
Cuatro grietas distintas en tiras verticales de 512 x 2048 px; cada tira mide 0,55 x 2,2 m en el muro (unos 930 px/m).
Cada grieta: un tronco que sube quebrado y se estrecha en los extremos, dos o tres ramales y alguna fisura fina;
alrededor, el borde desconchado y sucio. El alfa recorta el decal; el relieve hunde el tronco en el normal."""
import os
import numpy as np
from PIL import Image

AQUI = os.path.dirname(os.path.abspath(__file__))
DEST = os.path.normpath(os.path.join(AQUI, '..', 'Assets', '_Anuario', 'Texturas', 'Decals'))
W, H, TIRAS = 512, 2048, 4


def ruido(n, m, beta, semilla):
    """Ruido fractal (1/f^beta) de n x m, normalizado a media 0 y desviacion 1."""
    r = np.random.default_rng(semilla); fy = np.fft.fftfreq(n)[:, None]; fx = np.fft.fftfreq(m)[None, :]
    k = np.sqrt(fx ** 2 + fy ** 2); k[0, 0] = 1
    spec = (r.normal(size=(n, m)) + 1j * r.normal(size=(n, m))) / k ** beta; spec[0, 0] = 0
    x = np.real(np.fft.ifft2(spec)); return (x - x.mean()) / x.std()


def quebrar(a, b, rng, rugosidad, niveles):
    """Camino de a a b por desplazamiento del punto medio: cada nivel parte los tramos y mueve el centro de lado."""
    pts = [np.array(a, float), np.array(b, float)]
    for nivel in range(niveles):
        nuevos = [pts[0]]
        for p, q in zip(pts[:-1], pts[1:]):
            d = q - p; largo = np.hypot(*d); perp = np.array([-d[1], d[0]]) / max(largo, 1e-6)
            nuevos += [(p + q) / 2 + perp * rng.normal(0, rugosidad * largo), q]
        pts = nuevos
    return np.array(pts)


def trazar(sd, pts, anchos):
    """Mete en sd (distancia con signo: negativa dentro de la grieta) la polilinea pts con medio ancho variable."""
    for (p, q), (wa, wb) in zip(zip(pts[:-1], pts[1:]), zip(anchos[:-1], anchos[1:])):
        m = max(wa, wb) + 130   # la mugre llega a ~100 px: con menos margen se ven cajas
        x0, x1 = int(max(0, min(p[0], q[0]) - m)), int(min(sd.shape[1], max(p[0], q[0]) + m + 1))
        y0, y1 = int(max(0, min(p[1], q[1]) - m)), int(min(sd.shape[0], max(p[1], q[1]) + m + 1))
        if x0 >= x1 or y0 >= y1: continue
        yy, xx = np.mgrid[y0:y1, x0:x1].astype(float)
        d = q - p; l2 = max(d @ d, 1e-6)
        t = np.clip(((xx - p[0]) * d[0] + (yy - p[1]) * d[1]) / l2, 0, 1)
        dist = np.hypot(xx - (p[0] + t * d[0]), yy - (p[1] + t * d[1])) - (wa + (wb - wa) * t)
        sd[y0:y1, x0:x1] = np.minimum(sd[y0:y1, x0:x1], dist)


def encajar(pts, origen, margen=36):
    """Encoge en horizontal el camino respecto a origen para que no se salga de la tira (recortarlo dejaria tramos rectos)."""
    dx = pts[:, 0] - origen; fuera = np.where(dx > 0, (W - margen - origen) / np.maximum(dx, 1e-6), (origen - margen) / np.maximum(-dx, 1e-6))
    pts = pts.copy(); pts[:, 0] = origen + dx * min(1.0, fuera.min()); return pts


def perfil(n, ancho, rng, punta=0.6):
    """Medio ancho a lo largo de un trazo: se cierra en las dos puntas y respira con un poco de ruido."""
    s = np.linspace(0, 1, n)
    w = ancho * np.sin(np.pi * np.clip(s, 0.02, 0.98)) ** punta * (0.75 + 0.25 * np.cos(s * rng.uniform(8, 16) + rng.uniform(0, 6)))
    return np.maximum(w, 0.45)


def grieta(semilla):
    """Una tira: devuelve la distancia con signo al tronco y ramales, y la de las fisuras finas por separado."""
    rng = np.random.default_rng(semilla)
    sd = np.full((H, W), 1e4); fino = np.full((H, W), 1e4)
    a = (rng.uniform(0.35, 0.65) * W, H * 0.985); b = (rng.uniform(0.3, 0.7) * W, H * 0.015)
    tronco = encajar(quebrar(a, b, rng, 0.14, 8), W / 2)
    anchos = perfil(len(tronco), rng.uniform(14, 18), rng, 0.5)   # 2-3 cm de grieta abierta
    trazar(sd, tronco, anchos)
    for _ in range(rng.integers(2, 4)):                       # ramales que salen del tronco hacia arriba y a un lado
        k = rng.integers(len(tronco) // 5, 4 * len(tronco) // 5); p = tronco[k]
        ang = np.radians(rng.uniform(25, 60)) * rng.choice((-1, 1)); largo = rng.uniform(0.12, 0.3) * H
        q = p + largo * np.array([np.sin(ang), -np.cos(ang)])
        ramal = encajar(quebrar(p, q, rng, 0.18, 6), p[0])
        w = perfil(len(ramal), anchos[k] * rng.uniform(0.4, 0.6), rng, 0.8)
        w[: len(w) // 2] = np.maximum(w[: len(w) // 2], np.linspace(anchos[k] * 0.5, 0.45, len(w) // 2))   # nace ancho del tronco
        trazar(sd, ramal, w)
    for _ in range(rng.integers(3, 6)):                       # fisuras capilares sueltas cerca del tronco
        k = rng.integers(0, len(tronco)); p = tronco[k]
        ang = rng.uniform(0, 2 * np.pi); largo = rng.uniform(0.04, 0.12) * H
        q = p + largo * np.array([np.cos(ang), np.sin(ang)])
        trazar(fino, encajar(quebrar(p, q, rng, 0.2, 4), p[0]), np.full(17, 0.7))
    return sd, fino


def suave(x, a, b):
    t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)


def main():
    os.makedirs(DEST, exist_ok=True)
    rgba = np.zeros((H, W * TIRAS, 4)); alto = np.zeros((H, W * TIRAS))
    for i in range(TIRAS):
        sd, fino = grieta(31 + i * 17)
        n1 = ruido(H, W, 1.4, 100 + i); n2 = ruido(H, W, 0.8, 200 + i)
        sd = sd + 1.6 * ruido(H, W, 0.9, 300 + i)                  # borde mordido, no un trazo limpio
        nucleo = 1 - suave(sd, -0.8, 1.2)                       # el hueco de la grieta, con 1-2 px de borde suave
        capilar = (1 - suave(fino, -0.5, 1.0)) * 0.8
        # desconchado: la piedra saltada a los lados del tronco, a trozos (no en toda la grieta)
        mancha = suave(n1 * 0.7 + n2 * 0.3, -0.2, 0.6)
        borde = np.exp(-np.maximum(sd, 0) / 14.0) * (sd > -0.5) * mancha * 0.55
        sucio = np.exp(-np.maximum(sd, 0) / 28.0) * 0.22 * (0.6 + 0.4 * suave(n2, -1, 1))   # mugre que se mete alrededor
        a = np.clip(np.maximum.reduce([nucleo, capilar, borde, sucio]), 0, 1)
        # color: el fondo casi negro, el desconchado gris algo calido y la mugre parda
        fondo = np.array([0.025, 0.022, 0.02]); desc = np.array([0.30, 0.28, 0.25]); mugre = np.array([0.10, 0.085, 0.07])
        peso_n = np.maximum(nucleo, capilar)[..., None]; peso_b = (borde / np.maximum(a, 1e-4))[..., None] * (1 - peso_n)
        col = fondo * peso_n + desc * peso_b + mugre * np.clip(1 - peso_n - peso_b, 0, 1)
        col = col * (0.9 + 0.1 * n2[..., None])
        h = -np.clip(-sd / 6.0, 0, 1) - 0.4 * capilar - 0.25 * borde * (0.5 + 0.5 * n1)   # el tronco se hunde
        rgba[:, i * W:(i + 1) * W, :3] = col; rgba[:, i * W:(i + 1) * W, 3] = a; alto[:, i * W:(i + 1) * W] = h
    # tiras separadas: nada toca el borde de su tira (el decal recorta con UV y no debe sangrar a la vecina)
    for i in range(1, TIRAS): rgba[:, i * W - 2:i * W + 2, 3] = 0
    Image.fromarray((np.clip(rgba, 0, 1) * 255).astype(np.uint8), 'RGBA').save(os.path.join(DEST, 'T_Grieta_Albedo.png'))
    dx = (np.roll(alto, -1, 1) - np.roll(alto, 1, 1)) * 3.0; dy = (np.roll(alto, -1, 0) - np.roll(alto, 1, 0)) * 3.0
    n = np.dstack([-dx, dy, np.ones_like(alto)]); n /= np.linalg.norm(n, axis=2, keepdims=True)
    Image.fromarray(((n * 0.5 + 0.5) * 255).astype(np.uint8)).save(os.path.join(DEST, 'T_Grieta_Normal.png'))
    print('grietas ->', DEST)


if __name__ == '__main__':
    main()
