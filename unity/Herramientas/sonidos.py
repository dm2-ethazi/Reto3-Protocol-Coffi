"""Sonidos de la Sala sintetizados aqui mismo (sin grabaciones de terceros: no hay licencias que vigilar).
Uso:  python sonidos.py   -> Assets/_Anuario/Audio/*.wav (+ .meta y LEEME.txt)
Pasos (piedra, madera, charco), reja (subir y golpe), fuego, goteo y viento/eco de fondo.
Los bucles terminan donde empiezan (fundido cruzado) para que no se oiga el corte."""
import os, wave, numpy as np
import geo

AQUI = os.path.dirname(os.path.abspath(__file__))
SAL = os.path.normpath(os.path.join(AQUI, '..', 'Assets', '_Anuario', 'Audio'))
SR = 44100
rng = np.random.default_rng(7)

def t_(seg): return np.arange(int(seg * SR)) / SR

def filtro(x, lo=None, hi=None):
    """Paso banda por FFT (sin scipy)."""
    X = np.fft.rfft(x); f = np.fft.rfftfreq(len(x), 1 / SR); g = np.ones_like(f)
    if lo: g *= 1 / (1 + (lo / np.maximum(f, 1)) ** 4)
    if hi: g *= 1 / (1 + (f / hi) ** 4)
    return np.fft.irfft(X * g, len(x))

def ruido(seg, lo=None, hi=None): return filtro(rng.normal(size=int(seg * SR)), lo, hi)

def modos(seg, parciales):
    """Suma de modos resonantes (frecuencia, amplitud, caida en s): metal, madera, gotas."""
    t = t_(seg); return sum(a * np.sin(2 * np.pi * f * t + rng.uniform(0, 6)) * np.exp(-t / d) for f, a, d in parciales)

def eco(x, retardo=0.07, fb=0.35, n=5):
    """Eco corto de piedra (la reverb de verdad la ponen las AudioReverbZone de cada sala)."""
    y = x.copy(); d = int(retardo * SR)
    for k in range(1, n + 1):
        if d * k < len(x): y[d * k:] += x[:-d * k] * fb ** k
    return y

def norm(x, pico=0.9):
    m = np.max(np.abs(x)); return x * (pico / m) if m > 0 else x

def bucle(x, fundido=1.5):
    """Hace el bucle continuo: el final se funde con el principio."""
    n = int(fundido * SR); a = np.linspace(0, 1, n)
    y = x[:-n].copy(); y[:n] = y[:n] * a + x[-n:] * (1 - a); return y

def guardar(nombre, x, pico=0.9):
    os.makedirs(SAL, exist_ok=True); p = os.path.join(SAL, nombre + '.wav')
    d = (np.clip(norm(x, pico), -1, 1) * 32767).astype('<i2')
    with wave.open(p, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(d.tobytes())
    g = geo.guid_de(p)
    open(p + '.meta', 'w', newline='\n').write(f"""fileFormatVersion: 2
guid: {g}
AudioImporter:
  externalObjects: {{}}
  serializedVersion: 8
  defaultSettings:
    serializedVersion: 2
    loadType: {2 if nombre.startswith('Musica') else 0}
    sampleRateSetting: 0
    sampleRateOverride: 44100
    compressionFormat: 1
    quality: 0.6
    conversionMode: 0
    preloadAudioData: 1
  platformSettingOverrides: {{}}
  forceToMono: 1
  normalize: 0
  loadInBackground: 0
  ambisonic: 0
  3D: 1
  userData:
  assetBundleName:
  assetBundleVariant:
""")
    return g

def env(seg, ataque, caida):
    t = t_(seg); return np.minimum(t / ataque, 1) * np.exp(-t / caida)

def golpe_pie(seg, cuerpo_f, cuerpo_d, brillo, grano):
    """Tacon + punta: golpe grave (cuerpo), chasquido (ruido filtrado) y arenilla."""
    x = np.zeros(int(seg * SR))
    for k, (ret, amp) in enumerate(((0.0, 1.0), (rng.uniform(0.05, 0.08), 0.45))):     # tacon y punta
        i = int(ret * SR); n = len(x) - i
        c = np.sin(2 * np.pi * cuerpo_f * rng.uniform(0.9, 1.1) * t_(n / SR)) * np.exp(-t_(n / SR) / cuerpo_d)
        r = filtro(rng.normal(size=n), brillo[0], brillo[1]) * env(n / SR, 0.001, 0.018)
        x[i:] += amp * (0.8 * c + 0.5 * r)
    if grano:
        for _ in range(rng.integers(4, 10)):                                             # arenilla bajo la suela
            i = rng.integers(0, int(0.12 * SR)); n = int(0.006 * SR)
            x[i:i + n] += grano * filtro(rng.normal(size=n), 2500, 9000) * np.exp(-np.arange(n) / (n / 4))
    return x

def charco():
    seg = 0.4; x = ruido(seg, 400, 5000) * env(seg, 0.004, 0.07) * 0.8
    x += golpe_pie(seg, 85, 0.03, (300, 2000), 0) * 0.5
    for _ in range(rng.integers(4, 8)):                                                  # burbujas y salpicadura
        i = rng.integers(int(0.01 * SR), int(0.2 * SR)); n = int(rng.uniform(0.02, 0.05) * SR); tt = np.arange(n) / SR
        f0 = rng.uniform(700, 1600); x[i:i + n] += 0.35 * np.sin(2 * np.pi * (f0 * tt + f0 * 6 * tt ** 2)) * np.exp(-tt / 0.012)
    return x

def chapoteo():
    """Al meterse en el agua del estanque: golpe sordo, salpicadura y gotas que vuelven a caer."""
    seg = 1.1; x = ruido(seg, 200, 6000) * env(seg, 0.006, 0.12)
    x += golpe_pie(seg, 60, 0.06, (200, 1500), 0) * 0.8
    for _ in range(rng.integers(10, 18)):
        i = rng.integers(int(0.05 * SR), int(0.8 * SR)); n = int(rng.uniform(0.02, 0.06) * SR); tt = np.arange(n) / SR
        f0 = rng.uniform(600, 1900); x[i:i + n] += 0.3 * np.sin(2 * np.pi * (f0 * tt + f0 * 5 * tt ** 2)) * np.exp(-tt / 0.015)
    return x

def clic_cadena():
    return modos(0.25, [(rng.uniform(1100, 1400), 0.6, 0.05), (rng.uniform(2700, 3100), 0.4, 0.035),
                        (rng.uniform(4500, 5000), 0.3, 0.02), (rng.uniform(6800, 7600), 0.2, 0.012)]) \
        + filtro(rng.normal(size=int(0.25 * SR)), 2000, 10000) * env(0.25, 0.0005, 0.006) * 0.8

def reja_subir(seg=2.2):
    x = ruido(seg, 60, 320) * 0.5 * (0.6 + 0.4 * np.sin(2 * np.pi * 3.1 * t_(seg)) ** 2)    # roce y traqueteo del torno
    x *= np.minimum(t_(seg) / 0.15, 1) * np.minimum((seg - t_(seg)) / 0.25, 1)
    t = 0.05
    while t < seg - 0.3:                                                                  # trinquete: clics de cadena
        c = clic_cadena(); i = int(t * SR); n = min(len(c), len(x) - i); x[i:i + n] += 0.55 * c[:n]
        t += rng.uniform(0.065, 0.085)
    c = modos(0.6, [(180, 0.7, 0.2), (430, 0.5, 0.15), (1150, 0.3, 0.08)]); i = int((seg - 0.6) * SR)
    x[i:] += 0.6 * c[:len(x) - i]                                                         # tope al llegar arriba
    return eco(x, 0.09, 0.3)

def reja_golpe():
    seg = 2.2
    x = modos(seg, [(96, 0.8, 0.5), (223, 0.9, 0.7), (523, 0.6, 0.6), (1170, 0.45, 0.4), (2310, 0.3, 0.25), (3850, 0.2, 0.12)])
    x += ruido(seg, 80, 6000) * env(seg, 0.0008, 0.03) * 1.5
    x += np.sin(2 * np.pi * 55 * t_(seg)) * np.exp(-t_(seg) / 0.12) * 1.2                 # golpe contra la piedra
    return eco(x, 0.11, 0.35, 6)

def fuego(seg=12.0):
    t = t_(seg + 1.5)
    lento = filtro(rng.normal(size=len(t)), None, 1.5); lento /= np.std(lento)
    rugido = ruido(seg + 1.5, 80, 900) * np.clip(0.6 + 0.3 * lento, 0.15, 1.2)          # el fuego respira
    x = norm(rugido, 0.25)
    for _ in range(int(9 * seg)):                                                          # chasquidos de la madera
        i = rng.integers(0, len(x) - 3000); n = rng.integers(200, 900); a = rng.uniform(0.08, 0.5) ** 1.5
        x[i:i + n] += a * filtro(rng.normal(size=n), 1500, 9000) * np.exp(-np.arange(n) / (n / 5))
    for _ in range(int(0.6 * seg)):                                                        # algun estallido mas fuerte
        i = rng.integers(0, len(x) - 6000); n = 4000
        x[i:i + n] += 0.7 * filtro(rng.normal(size=n), 400, 7000) * np.exp(-np.arange(n) / 500)
    return bucle(x)

def gota():
    seg = 0.6; tt = t_(seg); f0 = rng.uniform(900, 1800)
    x = np.sin(2 * np.pi * (f0 * tt + f0 * 2.5 * tt ** 2 / 0.04)) * np.exp(-tt / 0.03) * (tt < 0.08)
    x += 0.3 * modos(seg, [(f0 * 1.9, 0.5, 0.05)])
    return x

def goteo(seg=24.0):
    x = np.zeros(int((seg + 1.5) * SR)); t = 0.3
    while t < seg:
        g = gota() * rng.uniform(0.2, 1.0); i = int(t * SR); n = min(len(g), len(x) - i); x[i:i + n] += g[:n]
        t += rng.choice([rng.uniform(0.4, 0.9), rng.uniform(1.5, 4.0)])                   # rachas de gotas y pausas
    x = eco(x, 0.13, 0.45, 8) + 0.02 * ruido(len(x) / SR, 100, 800)
    return bucle(x)

def viento(seg=30.0, lo=70, hi=520, mod=0.07):
    """Corriente de aire por galerias: ruido grave con un silbido que sube y baja muy despacio."""
    n = int((seg + 2) * SR); t = np.arange(n) / SR
    base = filtro(rng.normal(size=n), lo, hi)
    silbido = np.zeros(n)
    for f, a in ((180, 1.0), (260, 0.6), (390, 0.35)):
        banda = filtro(rng.normal(size=n), f * 0.92, f * 1.08)
        silbido += a * banda * (0.5 + 0.5 * np.sin(2 * np.pi * mod * t * rng.uniform(0.7, 1.3) + rng.uniform(0, 6)))
    x = norm(base, 1) + 0.6 * norm(silbido, 1)
    x *= 0.7 + 0.3 * np.sin(2 * np.pi * mod * 0.6 * t)
    return bucle(x, 2.0)

def crujido(seg):
    """Bisagra de madera: roce a saltos (stick-slip) que excita dos resonancias de la tabla."""
    n = int(seg * SR); x = np.zeros(n); t = 0.0
    while t < seg - 0.02:
        i = int(t * SR); m = int(0.004 * SR)
        x[i:i + m] += rng.uniform(0.4, 1.0) * np.exp(-np.arange(m) / (m / 3))
        t += 1 / rng.uniform(55, 95) * (1 + 0.5 * np.sin(t * 9))                   # tirones irregulares
    tabla = filtro(x, 250, 1400) + 0.5 * filtro(x, 1800, 3200)
    return tabla * np.minimum(t_(seg) / 0.05, 1) * np.minimum((seg - t_(seg)) / 0.1, 1)

def cofre_abrir():
    seg = 1.1; x = np.zeros(int(seg * SR))
    c = clic_cadena() * 0.6; x[:len(c)] += c                                          # cerrojo
    cr = crujido(0.8); i = int(0.12 * SR); x[i:i + len(cr)] += 1.2 * cr
    return eco(x, 0.07, 0.3)

def cofre_cerrar():
    seg = 1.0; x = crujido(0.35) * 0.8; x = np.concatenate([x, np.zeros(int(seg * SR) - len(x))])
    g = golpe_pie(0.5, 110, 0.08, (200, 3000), 0) * 1.4 + 0.4 * modos(0.5, [(330, 0.5, 0.08), (690, 0.3, 0.05)])
    i = int(0.32 * SR); x[i:i + len(g)] += g[:len(x) - i]
    c = clic_cadena() * 0.4; j = int(0.38 * SR); x[j:j + len(c)] += c[:len(x) - j]
    return eco(x, 0.07, 0.3)

# ---------- hechizos de la varita (Scripts/Magia/Hechizos.cs)
def barrido(seg, f0, f1, amp=1.0):
    """Tono que sube o baja de f0 a f1 (en escala logaritmica) con su envolvente."""
    t = t_(seg); f = f0 * (f1 / f0) ** (t / seg); fase = 2 * np.pi * np.cumsum(f) / SR
    return amp * np.sin(fase) * env(seg, 0.01, seg * 0.45)

def brillo(seg, n=14, lo=1800, hi=5200):
    """Campanillas sueltas al azar: el destello magico."""
    x = np.zeros(int(seg * SR))
    for _ in range(n):
        f = rng.uniform(lo, hi); d = modos(0.35, [(f, 1, 0.08), (f * 2.01, 0.3, 0.05)])
        i = int(rng.uniform(0, seg - 0.35) * SR); x[i:i + len(d)] += d * rng.uniform(0.3, 1)
    return x

def hechizo_rayo():
    seg = 0.7; x = ruido(seg, 600, 5000) * env(seg, 0.02, 0.18) * 0.8                  # soplido del lanzamiento
    x += barrido(seg, 900, 260, 0.6) + 0.35 * brillo(seg, 8)
    return eco(x, 0.06, 0.25)

def hechizo_impacto():
    seg = 0.8; x = ruido(seg, 150, 3500) * env(seg, 0.003, 0.09) * 1.2                 # chasquido contra la piedra
    x += 0.5 * modos(seg, [(180, 0.8, 0.12), (420, 0.4, 0.07)]) + 0.3 * brillo(seg, 10, 2500, 6500)
    return eco(x, 0.08, 0.35)

def hechizo_lumos():
    seg = 1.2; x = barrido(seg, 520, 1560, 0.5) + 0.6 * brillo(seg, 16, 1500, 4500)
    x += 0.3 * modos(seg, [(1046, 0.6, 0.5), (1568, 0.4, 0.4)])
    return eco(x, 0.07, 0.3)

def hechizo_apagar():
    seg = 0.6; return eco(barrido(seg, 1200, 400, 0.5) + 0.2 * brillo(seg, 5, 1200, 3000), 0.07, 0.25)

def hechizo_abrir():
    seg = 1.0; x = 0.5 * brillo(seg, 20, 1200, 3800) + barrido(seg, 300, 700, 0.35)
    return eco(x, 0.07, 0.3)

def hechizo_cambio():
    seg = 0.25; return modos(seg, [(1320, 0.6, 0.05), (2640, 0.25, 0.03)]) + ruido(seg, 2000, 8000) * env(seg, 0.002, 0.02) * 0.2

def hechizos(G):
    for n, f in (('Hechizo_Rayo', hechizo_rayo), ('Hechizo_Impacto', hechizo_impacto), ('Hechizo_Lumos', hechizo_lumos),
                 ('Hechizo_Apagar', hechizo_apagar), ('Hechizo_Abrir', hechizo_abrir), ('Hechizo_Cambio', hechizo_cambio)):
        G[n] = guardar(n, f(), 0.75)

# ---------------------------------------------------------------- musica de fondo (MusicaTension.cs mezcla las tres)
def nota(n): return 440.0 * 2 ** ((n - 69) / 12)   # n = numero MIDI

def pad(seg, notas, brillo=900, deriva=0.003, lfo=0.05):
    """Colchon de sierras desafinadas, filtrado y respirando despacio."""
    t = t_(seg); x = np.zeros_like(t)
    for n in notas:
        for d in (-1, 0, 1):
            f = nota(n) * (1 + d * deriva); fase = rng.uniform(0, 1)
            x += 2 * (((f * t + fase) % 1) - 0.5) / len(notas)
    x = filtro(x, 40, brillo)
    return x * (0.75 + 0.25 * np.sin(2 * np.pi * lfo * t + rng.uniform(0, 6)))

def campana(f, seg=6.0):
    return modos(seg, [(f, 1.0, 2.2), (f * 2.76, 0.4, 1.1), (f * 5.4, 0.2, 0.5), (f * 8.93, 0.08, 0.3)])

def musica_calma(seg=40.0):
    """Re menor oscuro: colchon grave que cambia de acorde cada 10 s y campanas lejanas."""
    x = np.zeros(int(seg * SR)); trozo = int(10 * SR)
    for k, ac in enumerate([(38, 45, 53), (38, 46, 53), (36, 43, 51), (38, 45, 50)]):
        p = pad(10.0 + 3.0, ac, brillo=700)
        a, b = k * trozo, min(len(x), k * trozo + len(p))
        x[a:b] += (p * np.minimum(1, np.minimum(np.arange(len(p)) / (2 * SR), (len(p) - np.arange(len(p))) / (3 * SR))))[:b - a]
    for s in np.arange(3.0, seg - 6, 7.5):
        i = int(s * SR); c = campana(nota(int(rng.choice([62, 65, 69, 74]))), 6.0) * 0.18
        x[i:i + len(c)] += c[:len(x) - i]
    return bucle(eco(x, 0.21, 0.4, 6), 3.0)

def musica_tension(seg=40.0, bpm=96):
    """Pulso grave de cuerdas a corcheas, latido y un trémolo agudo que inquieta."""
    t = t_(seg); x = 0.6 * pad(seg, (38, 41, 44), brillo=500, lfo=0.11)
    corchea = 60.0 / bpm / 2
    for k in range(int(seg / corchea)):
        i = int(k * corchea * SR); n = 26 if (k // 8) % 2 == 0 else 27
        g = modos(corchea * 1.2, [(nota(n), 0.9, 0.09), (nota(n) * 2, 0.35, 0.06), (nota(n) * 3, 0.15, 0.04)])
        x[i:i + len(g)] += g[:len(x) - i] * (0.55 if k % 2 == 0 else 0.35)
    for k in range(int(seg / (corchea * 4))):                       # latido: dos golpes sordos
        for dd, a in ((0.0, 1.0), (0.18, 0.7)):
            i = int((k * corchea * 4 + dd) * SR); g = modos(0.25, [(55, a, 0.08), (85, a * 0.5, 0.05)])
            x[i:i + len(g)] += g[:len(x) - i] * 0.8
    trem = filtro(rng.normal(size=len(t)), 2500, 6000) * (0.5 + 0.5 * np.sin(2 * np.pi * 9 * t)) * 0.12
    return bucle(x + trem, 2.0)

def musica_final(seg=40.0):
    """Re mayor que sube: el elfo es libre y la salida esta abierta."""
    x = np.zeros(int(seg * SR)); trozo = int(10 * SR)
    for k, ac in enumerate([(50, 54, 57, 62), (47, 50, 54, 59), (43, 50, 55, 59), (45, 49, 52, 57)]):
        p = pad(13.0, ac, brillo=1800, deriva=0.004)
        a, b = k * trozo, min(len(x), k * trozo + len(p))
        x[a:b] += (p * np.minimum(1, np.minimum(np.arange(len(p)) / (1.5 * SR), (len(p) - np.arange(len(p))) / (3 * SR))))[:b - a]
    for s in np.arange(1.0, seg - 4, 2.5):
        i = int(s * SR); c = campana(nota(int(rng.choice([74, 78, 81, 86]))), 4.0) * 0.12
        x[i:i + len(c)] += c[:len(x) - i]
    return bucle(eco(x, 0.18, 0.35, 5), 3.0)
if __name__ == '__main__':
    G = {}
    for k in range(5):
        G[f'Paso_Piedra_{k}'] = guardar(f'Paso_Piedra_{k}', golpe_pie(0.3, 70, 0.025, (900, 6000), 0.25), 0.8)
        G[f'Paso_Madera_{k}'] = guardar(f'Paso_Madera_{k}', golpe_pie(0.35, 160, 0.06, (300, 2500), 0.05)
                                         + 0.4 * modos(0.35, [(rng.uniform(380, 460), 0.5, 0.07), (rng.uniform(740, 820), 0.3, 0.04)]), 0.8)
        G[f'Paso_Agua_{k}'] = guardar(f'Paso_Agua_{k}', charco(), 0.8)
    G['Chapoteo'] = guardar('Chapoteo', chapoteo(), 0.85)
    G['Reja_Subir'] = guardar('Reja_Subir', reja_subir())
    G['Reja_Golpe'] = guardar('Reja_Golpe', reja_golpe())
    G['Cofre_Abrir'] = guardar('Cofre_Abrir', cofre_abrir(), 0.8)
    G['Cofre_Cerrar'] = guardar('Cofre_Cerrar', cofre_cerrar(), 0.8)
    G['Fuego_Bucle'] = guardar('Fuego_Bucle', fuego(), 0.7)
    G['Goteo_Bucle'] = guardar('Goteo_Bucle', goteo(), 0.7)
    G['Viento_Galeria'] = guardar('Viento_Galeria', viento(), 0.6)
    G['Viento_Cripta'] = guardar('Viento_Cripta', viento(30, 40, 260, 0.04), 0.6)    # mas grave y lento bajo tierra
    hechizos(G)
    G['Musica_Calma'] = guardar('Musica_Calma', musica_calma(), 0.6)
    G['Musica_Tension'] = guardar('Musica_Tension', musica_tension(), 0.6)
    G['Musica_Final'] = guardar('Musica_Final', musica_final(), 0.6)
    open(os.path.join(SAL, 'LEEME.txt'), 'w', encoding='utf-8').write(
        "Sonidos de la Sala: todos sintetizados con Herramientas/sonidos.py (numpy), sin grabaciones de terceros.\n"
        "Se pueden regenerar o cambiar ahi. Pasos: piedra, madera y charco (5 variantes de cada).\n"
        "Reja_Subir / Reja_Golpe: reja levadiza. Cofre_Abrir / Cofre_Cerrar: cofres. Fuego_Bucle: antorchas, braseros y chimenea.\n"
        "Goteo_Bucle: cripta y bodega. Viento_Galeria / Viento_Cripta: fondo de cada sala.\n"
        "Si se quieren grabaciones reales (p. ej. packs CC0 de Kenney), basta con cambiar los .wav manteniendo el nombre y el .meta.\n")
    print(G)
