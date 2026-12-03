"""Mete en Assets/_Anuario/Modelos/<Categoria>/<nombre>/ (rutas.py) un modelo descargado de Sketchfab (zip ya descomprimido
en unity/_descargas_sketchfab/<carpeta>/), sin añadir paquetes al proyecto (nada de glTFast):
  - FBX: se copia tal cual y su .meta remapea cada material del FBX a un material URP nuestro.
  - DAE (Collada): se convierte a OBJ, una malla por geometria (p. ej. cuerpo y tapa del cofre).
Texturas: se reducen a 2048 px; el mapa metal/suavidad de URP se hace con metallic (R) y 1 - roughness (A);
las normales DirectX se pasan a OpenGL (verde invertido). Uso desde modular.py: importar.MODELOS y preparar()."""
import os, re, sys, uuid, shutil, glob, math, xml.etree.ElementTree as ET
import numpy as np
from PIL import Image
AQUI = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, AQUI)
import geo
DESC = os.path.normpath(os.path.join(AQUI, '..', '_descargas_sketchfab'))
import rutas   # cada modelo va a Modelos/<Categoria>/<nombre> (rutas.MODELO); los creditos, a Modelos/CREDITOS.txt
DEST = rutas.MODELOS
LIT = '933532a4fcc9baf4fa0491de14d08ed7'

# nombre -> datos de la descarga y creditos (CREDITOS.txt)
MODELOS = {
    'sarcofago': dict(carpeta='sarcofago', modelo='source/hautapaasi_optimoitu.fbx', normal_dx=True,
                      texturas={'01 - Default': 'textures/01_-_Default_', '02 - Default': 'textures/02_-_Default_'},
                      titulo='sarcophagus', autor='persnetto', uid='72e6ec7290f24ceaa034f4bb79a0bf90', licencia='CC-BY 4.0'),
    'atril': dict(carpeta='atril', modelo='source/x/lectern.fbx', normal_dx=False,
                  texturas={'讲经台': 'source/x/lectern_'},
                  titulo='lectern', autor='distant_voices', uid='17562d27f70b4b4a834cd778cd5e6c06', licencia='CC-BY 4.0'),
    'cofre': dict(carpeta='cofre', modelo='source/model/model.dae', normal_dx=False,
                  texturas={'Cofre': 'source/model/textures/DefaultMaterial_'},
                  junta=0.69,   # altura (m, desde la base) de la junta entre cuerpo y tapa: se parte para abrirlo con E
                  titulo='Medieval Chest', autor='aiv', uid='037b03a3e0274279be4b93b7c7cedf01', licencia='CC-BY 4.0'),
}

def guid_de(p):
    return re.search(r'guid: (\w+)', open(p + '.meta', encoding='utf-8').read()).group(1) if os.path.exists(p + '.meta') else uuid.uuid4().hex

def meta_tex(p, normal=False, datos=False):
    g = guid_de(p)
    open(p + '.meta', 'w', newline='\n').write(f"""fileFormatVersion: 2
guid: {g}
TextureImporter:
  internalIDToNameTable: []
  externalObjects: {{}}
  serializedVersion: 13
  mipmaps:
    mipMapMode: 0
    enableMipMap: 1
    sRGBTexture: {0 if (normal or datos) else 1}
  bumpmap:
    convertToNormalMap: 0
  isReadable: 0
  textureFormat: 1
  maxTextureSize: 2048
  textureSettings:
    serializedVersion: 2
    filterMode: 2
    aniso: 8
    mipBias: 0
    wrapU: 0
    wrapV: 0
    wrapW: 0
  textureType: {1 if normal else 0}
  textureShape: 1
  alphaUsage: {1 if datos else 0}
  alphaIsTransparency: 0
  userData:
  assetBundleName:
  assetBundleVariant:
""")
    return g

def buscar(prefijo, claves):
    for c in claves:
        f = [x for x in glob.glob(prefijo + '*') if re.search(c, os.path.basename(x)[len(os.path.basename(prefijo)):], re.I)]
        if f: return f[0]
    return None

def abrir(p, modo, lado=2048):
    im = Image.open(p).convert(modo)
    if max(im.size) > lado: im = im.resize((lado, lado) if im.size[0] == im.size[1] else (lado, int(lado * im.size[1] / im.size[0])), Image.LANCZOS)
    return im

def texturas(prefijo, dst, nombre, normal_dx):
    """Devuelve guids (base, normal, metal/suavidad) de las texturas convertidas a dst/Texturas."""
    os.makedirs(dst, exist_ok=True); g = {}
    b = buscar(prefijo, ['base.?colou?r', 'albedo', 'diffuse'])
    if b: p = f'{dst}/{nombre}_Color.jpg'; abrir(b, 'RGB').save(p, quality=92); g['base'] = meta_tex(p)
    n = buscar(prefijo, ['normal'])
    if n:
        im = np.asarray(abrir(n, 'RGB')).copy()
        if normal_dx: im[..., 1] = 255 - im[..., 1]          # DirectX -> OpenGL (Unity)
        p = f'{dst}/{nombre}_Normal.png'; Image.fromarray(im).save(p); g['normal'] = meta_tex(p, normal=True)
    r = buscar(prefijo, ['rough']); m = buscar(prefijo, ['metal'])
    if r or m:
        ref = abrir(r or m, 'L'); sz = ref.size
        rough = np.asarray(ref, np.float32) / 255 if r else np.full(sz[::-1], 0.6, np.float32)
        metal = np.asarray(abrir(m, 'L').resize(sz), np.float32) / 255 if m else np.zeros(sz[::-1], np.float32)
        img = np.zeros(sz[::-1] + (4,), np.uint8); img[..., 0] = metal * 255; img[..., 3] = (1 - rough) * 255
        p = f'{dst}/{nombre}_MetalSuave.png'; Image.fromarray(img, 'RGBA').save(p); g['ms'] = meta_tex(p, datos=True)
    return g

def material(path, nombre, g, tinte=(1, 1, 1)):
    gm = guid_de(path)
    def te(n, gu): return f"    - {n}:\n        m_Texture: {{fileID: {2800000 if gu else 0}{', guid: ' + gu + ', type: 3' if gu else ''}}}\n        m_Scale: {{x: 1, y: 1}}\n        m_Offset: {{x: 0, y: 0}}\n"
    kws = [k for k, c in (('_NORMALMAP', g.get('normal')), ('_METALLICSPECGLOSSMAP', g.get('ms'))) if c]
    open(path, 'w', newline='\n', encoding='utf-8').write(f"""%YAML 1.1
%TAG !u! tag:unity3d.com,2011:
--- !u!21 &2100000
Material:
  serializedVersion: 8
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_Name: {nombre}
  m_Shader: {{fileID: 4800000, guid: {LIT}, type: 3}}
  m_Parent: {{fileID: 0}}
  m_ModifiedSerializedProperties: 0
  m_ValidKeywords:{''.join(chr(10) + '  - ' + k for k in kws) if kws else ' []'}
  m_InvalidKeywords: []
  m_LightmapFlags: 4
  m_EnableInstancingVariants: 1
  m_DoubleSidedGI: 0
  m_CustomRenderQueue: -1
  stringTagMap:
    RenderType: Opaque
  disabledShaderPasses: []
  m_LockedProperties:
  m_SavedProperties:
    serializedVersion: 3
    m_TexEnvs:
""" + te('_BaseMap', g.get('base')) + te('_MainTex', g.get('base')) + te('_BumpMap', g.get('normal')) + te('_MetallicGlossMap', g.get('ms')) + f"""    m_Ints: []
    m_Floats:
    - _BumpScale: 1
    - _Cull: 2
    - _Metallic: {1 if g.get('ms') else 0}
    - _Smoothness: {1 if g.get('ms') else 0.3}
    - _SmoothnessTextureChannel: 0
    - _WorkflowMode: 1
    - _Surface: 0
    - _ReceiveShadows: 1
    - _EnvironmentReflections: 1
    - _SpecularHighlights: 1
    m_Colors:
    - _BaseColor: {{r: {tinte[0]}, g: {tinte[1]}, b: {tinte[2]}, a: 1}}
    - _Color: {{r: {tinte[0]}, g: {tinte[1]}, b: {tinte[2]}, a: 1}}
    - _EmissionColor: {{r: 0, g: 0, b: 0, a: 1}}
  m_BuildTextureStacks: []
  m_AllowLocking: 1
""")
    open(path + '.meta', 'w', newline='\n').write(f"fileFormatVersion: 2\nguid: {gm}\nNativeFormatImporter:\n  externalObjects: {{}}\n  mainObjectFileID: 2100000\n  userData:\n  assetBundleName:\n  assetBundleVariant:\n")
    return gm

def meta_modelo(path, mats, colisiones=False):
    """mats: nombre del material dentro del modelo -> guid del material URP."""
    g = guid_de(path)
    ext = ''.join(f"""  - first:
      type: UnityEngine:Material
      assembly: UnityEngine.CoreModule
      name: {n}
    second: {{fileID: 2100000, guid: {mg}, type: 2}}
""" for n, mg in mats.items())
    open(path + '.meta', 'w', newline='\n', encoding='utf-8').write(f"""fileFormatVersion: 2
guid: {g}
ModelImporter:
  serializedVersion: 22200
  internalIDToNameTable: []
  externalObjects:
{ext}  materials:
    materialImportMode: 1
    materialName: 1
    materialSearch: 1
    materialLocation: 1
  animations:
    importAnimation: 0
    isReadable: 0
  meshes:
    lODScreenPercentages: []
    globalScale: 1
    meshCompression: 0
    addColliders: {1 if colisiones else 0}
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
    return g

# ---------------------------------------------------------------- Collada -> OBJ
def dae_mallas(path):
    """Lee las geometrias de un .dae (triangulos) con las transformaciones de sus nodos. Devuelve
    {id_geometria: (V, N, T, caras)} en metros y en el marco del archivo (Y arriba)."""
    ns = {'c': 'http://www.collada.org/2005/11/COLLADASchema'}
    raiz = ET.parse(path).getroot()
    unidad = float((raiz.find('.//c:asset/c:unit', ns).get('meter')) or 1)
    fuentes = {}
    for s in raiz.iter('{%s}source' % ns['c']):
        fa = s.find('c:float_array', ns); acc = s.find('.//c:accessor', ns)
        if fa is not None and acc is not None:
            fuentes[s.get('id')] = np.array(fa.text.split(), float).reshape(-1, int(acc.get('stride')))
    # matrices de los nodos que instancian cada geometria
    mats = {}
    def rec(nodo, M):
        m = nodo.find('c:matrix', ns)
        if m is not None: M = M @ np.array(m.text.split(), float).reshape(4, 4)
        for ig in nodo.findall('c:instance_geometry', ns): mats[ig.get('url')[1:]] = M
        for h in nodo.findall('c:node', ns): rec(h, M)
    for vs in raiz.iter('{%s}visual_scene' % ns['c']):
        for n in vs.findall('c:node', ns): rec(n, np.eye(4))
    res = {}
    for geom in raiz.iter('{%s}geometry' % ns['c']):
        mesh = geom.find('c:mesh', ns); gid = geom.get('id')
        # <vertices> puede traer, ademas de POSITION, NORMAL y TEXCOORD indexados por el indice de VERTEX
        vid = {}; extra = {}
        for v in mesh.findall('c:vertices', ns):
            for i in v.findall('c:input', ns):
                if i.get('semantic') == 'POSITION': vid[v.get('id')] = i.get('source')[1:]
                else: extra[i.get('semantic')] = i.get('source')[1:]
        V, N, T, caras = [], [], [], []
        for tri in mesh.findall('c:triangles', ns) + mesh.findall('c:polylist', ns):
            ins = tri.findall('c:input', ns); paso = max(int(i.get('offset')) for i in ins) + 1
            p = np.array(tri.find('c:p', ns).text.split(), int).reshape(-1, paso)
            cuentas = [3] * (len(p) // 3) if tri.tag.endswith('triangles') else [int(x) for x in tri.find('c:vcount', ns).text.split()]
            fuente = {}
            off_v = next(int(i.get('offset')) for i in ins if i.get('semantic') == 'VERTEX')
            for sem, src in extra.items(): fuente[sem] = (fuentes[src], off_v)
            for i in ins:
                src = i.get('source')[1:]; src = vid.get(src, src)
                fuente[i.get('semantic')] = (fuentes[src], int(i.get('offset')))
            k = 0
            for c in cuentas:
                idx = []
                for j in range(c):
                    fila = p[k + j]
                    V.append(fuente['VERTEX'][0][fila[fuente['VERTEX'][1]]][:3])
                    N.append(fuente['NORMAL'][0][fila[fuente['NORMAL'][1]]][:3] if 'NORMAL' in fuente else (0, 1, 0))
                    T.append(fuente['TEXCOORD'][0][fila[fuente['TEXCOORD'][1]]][:2] if 'TEXCOORD' in fuente else (0, 0))
                    idx.append(len(V))
                caras.append(idx); k += c
        M = mats.get(gid, np.eye(4))
        V = (np.c_[np.array(V), np.ones(len(V))] @ M.T)[:, :3] * unidad
        N = np.array(N) @ np.linalg.inv(M[:3, :3])
        N /= np.maximum(np.linalg.norm(N, axis=1, keepdims=True), 1e-9)
        res[gid] = (V, N, np.array(T), caras)
    return res

def guardar_obj(path, V, N, T, caras, mat):
    with open(path, 'w', newline='\n') as o:
        o.write(f'# {os.path.basename(path)} - convertido de Sketchfab por importar_sketchfab.py\n')
        for v in V: o.write(f'v {v[0]:.5f} {v[1]:.5f} {v[2]:.5f}\n')
        for t in T: o.write(f'vt {t[0]:.5f} {t[1]:.5f}\n')
        for n in N: o.write(f'vn {n[0]:.5f} {n[1]:.5f} {n[2]:.5f}\n')
        o.write(f'g {os.path.basename(path)[:-4]}\nusemtl {mat}\n')
        for f in caras:
            for i in range(1, len(f) - 1):
                o.write('f ' + ' '.join(f'{k}/{k}/{k}' for k in (f[0], f[i], f[i + 1])) + '\n')

# ---------------------------------------------------------------- entrada
def preparar(nombre):
    """Copia/convierte el modelo y sus texturas y escribe materiales y .meta. Devuelve la lista de archivos de modelo."""
    d = MODELOS[nombre]; src = os.path.join(DESC, d['carpeta']); dst = os.path.join(DEST, rutas.MODELO[nombre][0], nombre)
    os.makedirs(dst + '/Materials', exist_ok=True)
    mats = {}
    for mat, pref in d['texturas'].items():
        g = texturas(os.path.join(src, pref), dst + '/Texturas', f'T_{nombre}_{len(mats)}', d['normal_dx'])
        mats[mat] = material(f'{dst}/Materials/M_{nombre.title()}_{len(mats)}.mat', f'M_{nombre.title()}_{len(mats)}', g)
    modelo = os.path.join(src, d['modelo'])
    if modelo.endswith('.fbx'):
        p = f'{dst}/{nombre}.fbx'; shutil.copyfile(modelo, p); meta_modelo(p, mats); return [p]
    # dae: todas las geometrias juntas con el pivote en el centro de la base; con junta, se parte en cuerpo y tapa
    mallas = list(dae_mallas(modelo).values())
    V = np.vstack([m[0] for m in mallas]); N = np.vstack([m[1] for m in mallas]); T = np.vstack([m[2] for m in mallas])
    caras = []; base = 0
    for m in mallas: caras += [[i + base for i in f] for f in m[3]]; base += len(m[0])
    mn, mx = V.min(0), V.max(0); V = V - np.array([(mn[0] + mx[0]) / 2, mn[1], (mn[2] + mx[2]) / 2])
    mat = list(mats)[0]; salidas = []
    open(f'{dst}/{nombre}.mtl', 'w', newline='\n').write(f'newmtl {mat}\nKd 0.5 0.4 0.3\n')
    partes = {nombre: caras}
    if d.get('junta'):
        arriba = [f for f in caras if np.mean([V[i - 1][1] for i in f]) > d['junta']]
        abajo = [f for f in caras if np.mean([V[i - 1][1] for i in f]) <= d['junta']]
        # tapas del corte: un plano oscuro (interior en sombra) a la altura de la junta, en cada pieza
        tex = Image.open(glob.glob(os.path.join(src, d['texturas'][mat]) + '*albedo*')[0]).convert('L').resize((64, 64))
        a_ = np.asarray(tex, float); iy, ix = np.unravel_index(np.argmin(a_), a_.shape); uv = ((ix + 0.5) / 64, 1 - (iy + 0.5) / 64)
        cerca = V[np.abs(V[:, 1] - d['junta']) < 0.03]
        x0, z0 = cerca[:, [0, 2]].min(0) + 0.03; x1, z1 = cerca[:, [0, 2]].max(0) - 0.03
        V = list(V); N = list(N); T = list(T)
        for lista, y_, ny in ((abajo, d['junta'] - 0.02, 1), (arriba, d['junta'] + 0.02, -1)):
            k0 = len(V) + 1
            for x_, z_ in ((x0, z0), (x1, z0), (x1, z1), (x0, z1)): V.append((x_, y_, z_)); N.append((0, ny, 0)); T.append(uv)
            lista.append([k0, k0 + 1, k0 + 2, k0 + 3] if ny < 0 else [k0, k0 + 3, k0 + 2, k0 + 1])
        V = np.array(V); N = np.array(N); T = np.array(T)
        partes = {f'{nombre}_cuerpo': abajo, f'{nombre}_tapa': arriba}
    for parte, cs in partes.items():
        usados = sorted({i for f in cs for i in f}); nuevo = {i: k + 1 for k, i in enumerate(usados)}
        sel = [i - 1 for i in usados]; p = f'{dst}/{parte}.obj'
        guardar_obj(p, V[sel], N[sel], T[sel], [[nuevo[i] for i in f] for f in cs], mat)
        with open(p, encoding='utf-8') as f: txt = f.read()
        open(p, 'w', newline='\n').write(f'mtllib {nombre}.mtl\n' + txt)
        meta_modelo(p, {mat: mats[mat]}); salidas.append(p)
    return salidas

# modelos de Sketchfab que no pasan por preparar() (escaneos convertidos con Blender y blender_trellis.py)
CREDITOS_EXTRA = {
    'raices_escaneo': dict(titulo='Tree Roots', autor='Andre.Zakhya', uid='cb3a7847f11444679196ca156972bb0b', licencia='CC-BY 4.0',
                           nota='escaneo de raices de secuoya; malla a 30.000 caras y textura a 2048 px'),
    'marco_barroco': dict(titulo='Fancy Picture Frame 02 4k', autor='mohamedhussien', uid='da2233e783d747ae8a87d52358e46465', licencia='CC-BY 4.0',
                          nota='marco de los retratos; sin el lienzo, malla a 24.000 caras y texturas a 2048 px'),
}

def creditos():
    p = os.path.join(DEST, 'CREDITOS.txt')
    txt = ['Modelos descargados de Sketchfab (https://sketchfab.com). Licencias Creative Commons:',
           'CC-BY obliga a citar al autor; CC-BY-NC ademas prohibe el uso comercial.', '']
    for n, d in MODELOS.items():
        txt.append(f"{n}: \"{d['titulo']}\" de {d['autor']} - https://sketchfab.com/3d-models/{d['uid']} - {d['licencia']}"
                   + (' (NO COMERCIAL)' if 'NC' in d['licencia'] else '') + ' - texturas reducidas a 2048 px' + ('; partido en cuerpo y tapa para abrirlo' if d.get('junta') else '') + '.')
    for n, d in CREDITOS_EXTRA.items():
        txt.append(f"{n}: \"{d['titulo']}\" de {d['autor']} - https://sketchfab.com/3d-models/{d['uid']} - {d['licencia']} - {d['nota']}.")
    os.makedirs(DEST, exist_ok=True); open(p, 'w', newline='\n', encoding='utf-8').write('\n'.join(txt) + '\n')

if __name__ == '__main__':
    for n in (sys.argv[1:] or MODELOS):
        print(n, preparar(n))
    creditos()
