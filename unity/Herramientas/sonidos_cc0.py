"""
Cambia los sonidos sintetizados de la Sala por grabaciones CC0 (Kenney y OpenGameArt).

Uso (desde unity/Herramientas):  python sonidos_cc0.py
Necesita: pip install soundfile numpy, y los paquetes descargados en unity/_descargas_sonidos
(no se suben; la lista de origen de cada sonido está en Assets/_Anuario/Audio/CREDITOS.txt).

- Los efectos cortos se guardan como .wav mono con el mismo nombre de antes (el .meta no cambia).
- Las músicas y los bucles largos se guardan como .ogg (pesan diez veces menos); el .meta del .wav se
  renombra a .ogg para que Unity conserve el GUID y la escena siga apuntando al mismo clip.
- Cada sonido se iguala en volumen (RMS) al que sustituye, para no descuadrar la mezcla.
- Los bucles se cierran con un fundido cruzado para que no se note el corte al repetirse.
"""
import os
import numpy as np
import soundfile as sf

AQUI = os.path.dirname(os.path.abspath(__file__))
DESC = os.path.normpath(os.path.join(AQUI, "..", "_descargas_sonidos"))
AUDIO = os.path.normpath(os.path.join(AQUI, "..", "Assets", "_Anuario", "Audio"))
SR = 44100


def leer(rel, mono=True):
    x, sr = sf.read(os.path.join(DESC, rel), always_2d=True, dtype="float32")
    if sr != SR:  # remuestreo lineal sencillo (solo para los de 48 kHz)
        n = int(len(x) * SR / sr)
        t = np.linspace(0, len(x) - 1, n)
        x = np.stack([np.interp(t, np.arange(len(x)), x[:, c]) for c in range(x.shape[1])], axis=1).astype("float32")
    if mono:
        x = x.mean(axis=1, keepdims=True)
    return x


def recortar_silencio(x, umbral=0.01):
    a = np.abs(x).max(axis=1)
    idx = np.where(a > umbral)[0]
    return x if len(idx) == 0 else x[max(0, idx[0] - 200): idx[-1] + 2000]


def tramo(x, ini, fin):
    return x[int(ini * SR): int(fin * SR)]


def fundidos(x, ent=0.005, sal=0.05):
    x = x.copy()
    e, s = max(1, int(ent * SR)), max(1, int(sal * SR))
    x[:e] *= np.linspace(0, 1, e)[:, None]
    x[-s:] *= np.linspace(1, 0, s)[:, None]
    return x


def bucle(x, cruce=1.5):
    """Cierra el bucle: el final se funde con el principio y se quita esa cola."""
    f = int(cruce * SR)
    y = x[:-f].copy()
    w = np.linspace(0, 1, f)[:, None]
    y[:f] = x[:f] * np.sqrt(w) + x[-f:] * np.sqrt(1 - w)
    return y


def mezclar(*partes):
    """partes = (señal, segundo de inicio, ganancia)."""
    canales = max(p[0].shape[1] for p in partes)
    n = max(int(t * SR) + len(s) for s, t, g in partes)
    y = np.zeros((n, canales), "float32")
    for s, t, g in partes:
        i = int(t * SR)
        y[i:i + len(s)] += s * g
    return y


def tono(x, factor):
    """Cambia la altura (y la duración) remuestreando: factor > 1 más agudo."""
    n = int(len(x) / factor)
    t = np.linspace(0, len(x) - 1, n)
    return np.stack([np.interp(t, np.arange(len(x)), x[:, c]) for c in range(x.shape[1])], axis=1).astype("float32")


def rms(x):
    return float(np.sqrt(np.mean(x.astype("float64") ** 2)) + 1e-9)


def guardar(nombre, x, ogg=False):
    """Guarda Audio/<nombre>.(wav|ogg) con el volumen del sonido anterior."""
    viejo = os.path.join(AUDIO, nombre + ".wav")
    previo = viejo if os.path.exists(viejo) else os.path.join(AUDIO, nombre + ".ogg")
    ref = sf.read(previo, always_2d=True, dtype="float32")[0]
    x = x * (rms(ref) / rms(x))
    pico = np.abs(x).max()
    if pico > 0.98:
        x = x * (0.98 / pico)
    if ogg:
        destino = os.path.join(AUDIO, nombre + ".ogg")
        # por bloques: libsndfile revienta la pila si se le pasa un ogg largo de una vez
        with sf.SoundFile(destino, "w", SR, x.shape[1], format="OGG", subtype="VORBIS") as f:
            for i in range(0, len(x), 8192):
                f.write(np.ascontiguousarray(x[i:i + 8192]))
        if os.path.exists(viejo):
            os.remove(viejo)
            if os.path.exists(viejo + ".meta"):
                os.replace(viejo + ".meta", destino + ".meta")   # mismo GUID: la escena no se entera
    else:
        sf.write(viejo, x, SR, subtype="PCM_16")
    print(f"{nombre:18s} {len(x) / SR:6.2f} s  {'ogg' if ogg else 'wav'}")


K = "rpg-audio/Audio/"
I = "impact-sounds/Audio/"
U = "interface-sounds/Audio/"
O = "ogaf/"


def main():
    # --- cofres (Kenney RPG Audio): pestillo y bisagra al abrir; golpe de madera y clic al cerrar
    guardar("Cofre_Abrir", fundidos(mezclar((recortar_silencio(leer(K + "metalLatch.ogg")), 0, 0.8),
                                            (recortar_silencio(leer(K + "creak1.ogg")), 0.12, 1.0))))
    guardar("Cofre_Cerrar", fundidos(mezclar((recortar_silencio(leer(K + "creak3.ogg")), 0, 0.5),
                                             (recortar_silencio(leer(I + "impactWood_heavy_001.ogg")), 0.25, 1.0),
                                             (recortar_silencio(leer(K + "metalClick.ogg")), 0.38, 0.6))))
    # --- reja levadiza (Kenney Impact): trinquete de golpes metálicos al subir; golpe pesado al caer
    clics = [recortar_silencio(leer(I + f"impactMetal_light_00{i % 5}.ogg")) for i in range(16)]
    partes = [(tono(c, 0.8 + 0.08 * (i % 3)), i * 0.13, 0.5) for i, c in enumerate(clics)]
    partes.append((tono(recortar_silencio(leer(K + "creak2.ogg")), 0.6), 0, 0.7))
    guardar("Reja_Subir", fundidos(mezclar(*partes), sal=0.3))
    guardar("Reja_Golpe", fundidos(mezclar((recortar_silencio(leer(I + "impactMetal_heavy_002.ogg")), 0, 1.0),
                                           (tono(recortar_silencio(leer(I + "impactMining_001.ogg")), 0.7), 0.02, 0.8),
                                           (recortar_silencio(leer(I + "impactMetal_medium_003.ogg")), 0.35, 0.35)), sal=0.4))
    # --- agua (OpenGameArt, "40 CC0 water / splash / slime SFX" de rubberduck)
    guardar("Chapoteo", fundidos(recortar_silencio(leer(O + AGUA_CHAPOTEO)), sal=0.15))
    # --- hechizos (OpenGameArt, "Magic Spell SFX" de JaggedStone, CC0; el cambio, Kenney Interface)
    guardar("Hechizo_Rayo", fundidos(recortar_silencio(leer(O + "magical_1_0.ogg")), sal=0.15))
    guardar("Hechizo_Impacto", fundidos(mezclar((recortar_silencio(leer(O + "magical_5.ogg")), 0, 0.9),
                                                (recortar_silencio(leer(I + "impactGlass_light_002.ogg")), 0, 0.4)), sal=0.2))
    guardar("Hechizo_Lumos", fundidos(recortar_silencio(leer(O + "magical_4.ogg")), sal=0.3))
    guardar("Hechizo_Apagar", fundidos(tono(recortar_silencio(leer(O + "magical_6_0.ogg")), 0.75), sal=0.2))
    guardar("Hechizo_Abrir", fundidos(mezclar((recortar_silencio(leer(O + "magical_7_0.ogg")), 0, 0.9),
                                              (recortar_silencio(leer(K + "metalLatch.ogg")), 0.25, 0.6)), sal=0.2))
    guardar("Hechizo_Cambio", fundidos(recortar_silencio(leer(U + "glass_002.ogg")), sal=0.05))
    # --- bucles de ambiente (OpenGameArt, CC0)
    guardar("Fuego_Bucle", bucle(leer(O + "fire.wav")), ogg=True)                              # "Fireplace sound loop"
    guardar("Goteo_Bucle", bucle(goteo(), 1.0), ogg=True)
    guardar("Viento_Cripta", bucle(leer(O + "dungeon_ambient_1_0.ogg")), ogg=True)             # "Loopable dungeon ambience"
    guardar("Viento_Galeria", bucle(leer(O + "dark_cavern_ambient_002.ogg")), ogg=True)        # "Dark Cavern Ambient"
    # --- campanilla del retrato al mirarlo (Kenney Interface); va en Resources porque la carga Retrato.cs
    os.makedirs(os.path.join(AUDIO, "..", "Resources", "Sonidos"), exist_ok=True)
    x = fundidos(recortar_silencio(leer(U + "glass_001.ogg")), sal=0.1)
    sf.write(os.path.join(AUDIO, "..", "Resources", "Sonidos", "Retrato_Campanilla.wav"), x * (0.5 / np.abs(x).max()), SR, subtype="PCM_16")
    print("Retrato_Campanilla (Resources/Sonidos)")
    # --- música (OpenGameArt, CC0), en estéreo
    guardar("Musica_Calma", bucle(leer(O + "mystery.ogg", mono=False), 3.0), ogg=True)         # "Mysterious Orchestral Theme"
    guardar("Musica_Tension", bucle(leer(O + "Mysterious.wav", mono=False), 3.0), ogg=True)    # "Mysterious" (nene)
    guardar("Musica_Final", bucle(leer(O + "FantasyOrchestralTheme_1.mp3", mono=False), 3.0), ogg=True)  # "Fantasy Orchestral Theme"
    murmullos()


def murmullos(n=12):
    """Voces de los retratos: frases sueltas de "Voices of Madness" (eugeneloza, CC0: lee Lorem Ipsum en voz baja),
    con un poco de eco de sala y sin graves, como si hablase el cuadro. Van a Resources/Sonidos/Murmullos
    (Retrato.cs elige una al azar, más larga cuanto más largo es lo que dice)."""
    destino = os.path.join(AUDIO, "..", "Resources", "Sonidos", "Murmullos")
    os.makedirs(destino, exist_ok=True)
    frases = []
    for nombre in ("a2-scared", "a3-menacing", "a4-scared", "a5-menacing", "b1-menacing", "b4-scared"):
        x = leer("voces/locura/" + nombre + ".ogg")
        v = int(0.05 * SR)                                                 # envolvente en ventanas de 50 ms
        env = np.sqrt(np.mean(x[: len(x) // v * v, 0].reshape(-1, v) ** 2, axis=1))
        voz = env > max(0.01, np.percentile(env, 60) * 0.6)
        i = 0
        while i < len(voz):                                                # tramos con voz, uniendo pausas de menos de 0,35 s
            if not voz[i]: i += 1; continue
            j = i
            while j < len(voz) and (voz[j] or voz[j:j + 7].any()): j += 1
            dur = (j - i) * 0.05
            if 1.2 <= dur <= 4.5: frases.append((dur, x[max(0, i * v - 800): j * v + 2000]))
            i = j + 1
    frases.sort(key=lambda f: f[0])
    elegidas = [frases[int(k * (len(frases) - 1) / (n - 1))] for k in range(n)] if len(frases) >= n else frases
    for k, (dur, f) in enumerate(elegidas):
        y = f - np.mean(f)
        y = np.concatenate([y[:1], y[1:] - 0.9 * y[:-1]])                   # quita graves (filtro de primer orden)
        eco = y.copy()
        for retardo, g in ((0.045, 0.3), (0.11, 0.18), (0.19, 0.08)):
            d = int(retardo * SR); eco[d:] += y[:-d] * g
        eco = fundidos(eco, 0.02, 0.25)
        sf.write(os.path.join(destino, f"Murmullo_{k:02d}.wav"), eco * (0.6 / np.abs(eco).max()), SR, subtype="PCM_16")
    print(f"Murmullos: {len(elegidas)} de {len(frases)} frases ({elegidas[0][0]:.1f} a {elegidas[-1][0]:.1f} s)")


AGUA_CHAPOTEO = "water-splash-slime-sfx/splash_05.ogg"


def goteo(segundos=24.0):
    """Gotas sueltas: salpicaduras pequeñas del pack de agua, más agudas, a ratos y con un eco corto de cueva."""
    rng = np.random.default_rng(3)
    gotas = [recortar_silencio(leer(O + f"water-splash-slime-sfx/splash_{n:02d}.ogg")) for n in (6, 9, 10, 15)]
    partes, t = [], 0.3
    while t < segundos - 1.0:
        g = tono(gotas[rng.integers(len(gotas))], rng.uniform(1.4, 2.0))
        partes.append((fundidos(g, sal=0.03), t, rng.uniform(0.35, 1.0)))
        t += rng.uniform(0.7, 2.6)
    seco = mezclar(*partes)
    seco = np.vstack([seco, np.zeros((int(segundos * SR) - len(seco) + SR, 1), "float32")])
    eco = seco.copy()
    for retardo, g in ((0.09, 0.35), (0.21, 0.22), (0.37, 0.12)):
        d = int(retardo * SR)
        eco[d:] += seco[:-d] * g
    return eco[: int(segundos * SR) + SR]

if __name__ == "__main__":
    import sys
    murmullos() if "--murmullos" in sys.argv else main()
