"""Mete en Modelos/<Categoria>/<nombre>/ (categoria en rutas.py) un modelo exportado de Tripo Studio como .zip (FBX + textura),
con la misma estructura que deja el DCC Bridge: <nombre>.fbx, <nombre>.fbm/<nombre>_basecolor.jpg y
Materials/<nombre>.mat. Escribe los .meta (FBX con el material remapeado) y luego hay que pasar urpmats.py.
Uso:  python importar_tripo.py <zip> <nombre> [<zip> <nombre> ...]"""
import os, re, sys, uuid, zipfile
AQUI = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, AQUI)
import materiales
import rutas   # el modelo va a Modelos/<Categoria>/<nombre>: añade antes su entrada en rutas.MODELO

def meta_fbx(path, mat_nombre, mat_guid):
    g = uuid.uuid4().hex
    open(path + '.meta', 'w', newline='\n').write(f"""fileFormatVersion: 2
guid: {g}
ModelImporter:
  serializedVersion: 22200
  internalIDToNameTable: []
  externalObjects:
  - first:
      type: UnityEngine:Material
      assembly: UnityEngine.CoreModule
      name: {mat_nombre}
    second: {{fileID: 2100000, guid: {mat_guid}, type: 2}}
  materials:
    materialImportMode: 1
    materialName: 0
    materialSearch: 1
    materialLocation: 1
  animations:
    importAnimation: 0
  meshes:
    lODScreenPercentages: []
    globalScale: 1
    meshCompression: 0
    addColliders: 0
    useSRGBMaterialColor: 1
    importVisibility: 0
    importBlendShapes: 0
    importCameras: 0
    importLights: 0
    swapUVChannels: 0
    generateSecondaryUV: 0
    useFileUnits: 1
    keepQuads: 0
    weldVertices: 1
    bakeAxisConversion: 0
    useFileScale: 1
  tangentSpace:
    normalSmoothAngle: 60
    normalImportMode: 0
    tangentImportMode: 3
    normalCalculationMode: 4
  importAnimation: 0
  animationType: 0
  userData:
  assetBundleName:
  assetBundleVariant:
""")

def carpeta_meta(path):
    open(path + '.meta', 'w', newline='\n').write(f"fileFormatVersion: 2\nguid: {uuid.uuid4().hex}\nfolderAsset: yes\nDefaultImporter:\n  externalObjects: {{}}\n  userData: \n  assetBundleName: \n  assetBundleVariant: \n")

def importar(zip_path, nombre):
    assert nombre in rutas.MODELO, f'añade {nombre} a rutas.MODELO (categoria y origen) antes de importarlo'
    dst = os.path.join(rutas.MODELOS, rutas.MODELO[nombre][0], nombre); assert not os.path.exists(dst), f'ya existe {dst}'
    os.makedirs(os.path.join(dst, nombre + '.fbm')); os.makedirs(os.path.join(dst, 'Materials'))
    carpeta_meta(dst); carpeta_meta(os.path.join(dst, nombre + '.fbm')); carpeta_meta(os.path.join(dst, 'Materials'))
    z = zipfile.ZipFile(zip_path)
    for n in z.namelist():
        if n.endswith('.fbx'):
            datos = z.read(n); open(os.path.join(dst, nombre + '.fbx'), 'wb').write(datos)
            m = re.search(rb'tripo_mat_[0-9a-fA-F]+', datos); mat = m.group(0).decode() if m else nombre
        elif n.lower().endswith(('.jpg', '.png')):
            suf = n.rsplit('_', 1)[-1]                      # basecolor.jpg, normal.jpg...
            p = os.path.join(dst, nombre + '.fbm', f'{nombre}_{suf}'); open(p, 'wb').write(z.read(n))
            materiales.meta_tex(p, normal='normal' in suf)
    mat_path = os.path.join(dst, 'Materials', nombre + '.mat'); open(mat_path, 'w').write('')   # urpmats.py lo rellena
    mg = uuid.uuid4().hex
    open(mat_path + '.meta', 'w', newline='\n').write(f"fileFormatVersion: 2\nguid: {mg}\nNativeFormatImporter:\n  externalObjects: {{}}\n  mainObjectFileID: 2100000\n  userData: \n  assetBundleName: \n  assetBundleVariant: \n")
    meta_fbx(os.path.join(dst, nombre + '.fbx'), mat, mg)
    print(nombre, '<-', os.path.basename(zip_path), 'material', mat)

if __name__ == '__main__':
    a = sys.argv[1:]
    for i in range(0, len(a), 2): importar(a[i], a[i + 1])
