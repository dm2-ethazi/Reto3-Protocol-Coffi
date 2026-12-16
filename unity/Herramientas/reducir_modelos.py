"""Reduce los modelos que mas triangulos suman en la sala (ver Anuario > Informe de poligonos).
Copia cada OBJ original a unity/_modelos_originales/ (no se sube) y lo sobrescribe en su sitio con la version
reducida: mismo nombre, mismo .meta y mismo material, asi que no hay que tocar prefabs ni regenerar la sala.
Repetirlo parte siempre de la copia original, no de la ya reducida.
Uso: python reducir_modelos.py"""
import os, shutil, subprocess, json, glob

AQUI = os.path.dirname(os.path.abspath(__file__))
UNITY = os.path.dirname(AQUI)
MODELOS = os.path.join(UNITY, 'Assets', '_Anuario', 'Modelos')
COPIAS = os.path.join(UNITY, '_modelos_originales')

# modelo (ruta dentro de Modelos) -> triangulos objetivo
OBJETIVOS = {
    'Decoracion/raices_escaneo/raices_escaneo.obj': 7500,
    'Decoracion/cascotes_a/cascotes_a.obj': 3000,
    'Mobiliario/libreria_obra/libreria_obra.obj': 4000,
    'Decoracion/llave_alada/llave_alada.obj': 2000,
    'Iluminacion/antorcha/antorcha.obj': 1500,
    'Decoracion/marco_barroco/marco_barroco.obj': 8000,
    'Decoracion/raices_boveda/raices_boveda.obj': 5000,
    'Decoracion/estatua_caballero/estatua_caballero.obj': 5000,
    'Decoracion/cascotes_b/cascotes_b.obj': 3500,
    'Mobiliario/rastrillo/rastrillo.obj': 3000,
}

def blender():
    for p in sorted(glob.glob(r'C:\Program Files\Blender Foundation\Blender *\blender.exe'), reverse=True):
        return p
    raise SystemExit('No encuentro Blender en Program Files/Blender Foundation')

args = []
for rel, obj in OBJETIVOS.items():
    dst = os.path.join(MODELOS, rel)
    copia = os.path.join(COPIAS, rel)
    if not os.path.exists(copia):
        os.makedirs(os.path.dirname(copia), exist_ok=True)
        shutil.copy2(dst, copia)
    args += [copia, dst, str(obj)]

r = subprocess.run([blender(), '-b', '--factory-startup', '-P', os.path.join(AQUI, 'blender_decimar_obj.py'), '--'] + args,
                   capture_output=True, text=True, encoding='utf-8', errors='replace')
linea = next((l for l in r.stdout.splitlines() if l.startswith('RESULTADO ')), None)
if linea is None:
    print(r.stdout[-3000:]); print(r.stderr[-3000:]); raise SystemExit('Blender no termino bien')
for d in json.loads(linea[len('RESULTADO '):]):
    print(f"{os.path.relpath(d['origen'], COPIAS):60s} {d['antes']:>7} -> {d['despues']:>7}")
