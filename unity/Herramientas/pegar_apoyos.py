"""Pega al muro, suelo o techo los objetos del decorado que flotan o se meten en la superficie.

1. En Unity, con Sala abierta: Anuario > Comprobar apoyos (raycasts desde los vertices de cada objeto contra
   las colisiones reales; escribe Herramientas/apoyos_medidos.json con el hueco de cada uno).
2. python pegar_apoyos.py   -> suma esos huecos a ajustes_apoyo.json (desplazamiento acumulado por objeto).
3. python modular.py        -> regenera con los objetos movidos; Assets > Refresh y vuelve a comprobar.
Hueco positivo: separado de la superficie; negativo: metido dentro. Se deja en 0 (tolerancia final 1-2 cm)."""
import json, os
AQUI = os.path.dirname(os.path.abspath(__file__))
MEDIDOS, AJUSTES = os.path.join(AQUI, 'apoyos_medidos.json'), os.path.join(AQUI, 'ajustes_apoyo.json')

medidos = json.load(open(MEDIDOS, encoding='utf-8'))
aj = json.load(open(AJUSTES, encoding='utf-8')) if os.path.exists(AJUSTES) else {}
sin_apoyo, movidos = [], []
BROTAN = ('Cristales', 'Hongos')   # salen del suelo a proposito: se dejan hundidos
for clave, m in medidos.items():
    h = m['hueco']
    if clave.split('/')[1].startswith(BROTAN): continue
    if h is None: sin_apoyo.append(clave); continue
    if abs(h) < 0.004: continue
    if abs(h) > 0.6: print('AVISO hueco grande, revisalo a mano:', clave, round(h, 3)); continue
    base = clave.rsplit('#', 1)[0]
    if clave.endswith('#suelo') and h < -0.05 and aj.get(base + '#pared', 0) > 0:
        # mueble de pie que al pegarlo al muro se ha subido al zocalo: se queda contra el zocalo (es lo real)
        print('contra el zocalo:', base); aj.pop(base + '#pared'); continue
    aj[clave] = round(aj.get(clave, 0.0) + h, 4); movidos.append((clave, h))
json.dump(dict(sorted(aj.items())), open(AJUSTES, 'w', encoding='utf-8', newline='\n'), indent=1)
for c, h in sorted(movidos, key=lambda t: -abs(t[1])): print(f'{c}: {h * 100:+.1f} cm')
print(f'{len(movidos)} objetos ajustados; sin superficie a menos de 0,6 m: {sin_apoyo}')
