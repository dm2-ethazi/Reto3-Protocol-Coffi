"""Texturas y materiales nuevos del rediseno (ladrillo, agua, fuego, cera, hierro, vidrio, haz de luz).
Se ejecuta antes que modular.py:  python materiales.py  (necesita numpy y Pillow).
Deja en geo.MATERIALES_KIT el nombre del .mtl -> guid del material, que usan los .meta de los OBJ."""
import os, re, uuid, numpy as np
from PIL import Image
import geo
AQUI = os.path.dirname(os.path.abspath(__file__))
BASE = os.path.normpath(os.path.join(AQUI, '..', 'Assets', '_Anuario'))
TEX = BASE + '/Texturas'; MAT = BASE + '/Materiales/Kit'
LIT = '933532a4fcc9baf4fa0491de14d08ed7'            # Universal Render Pipeline/Lit
PART_UNLIT = '0406db5a14f94604a8c57ccfbc9f3b46'     # Universal Render Pipeline/Particles/Unlit

def meta_tex(path, normal=False, clamp=False, alpha=False):
    g = geo.guid_de(path)
    open(path + '.meta', 'w', newline='\n').write(f"""fileFormatVersion: 2
guid: {g}
TextureImporter:
  internalIDToNameTable: []
  externalObjects: {{}}
  serializedVersion: 13
  mipmaps:
    mipMapMode: 0
    enableMipMap: 1
    sRGBTexture: {0 if normal else 1}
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
    wrapU: {1 if clamp else 0}
    wrapV: {1 if clamp else 0}
    wrapW: {1 if clamp else 0}
  textureType: {1 if normal else 0}
  textureShape: 1
  alphaUsage: {1 if alpha else 0}
  alphaIsTransparency: {1 if alpha else 0}
  userData:
  assetBundleName:
  assetBundleVariant:
""")
    return g

def guid_mat(nombre):
    return geo.guid_de(f'{MAT}/{nombre}.mat')

# ---------------- texturas
N = 1024
def fnoise(n, beta, seed):
    r = np.random.default_rng(seed); f = np.fft.fftfreq(n)
    k = np.sqrt(f[:, None] ** 2 + f[None, :] ** 2); k[0, 0] = 1
    spec = (r.normal(size=(n, n)) + 1j * r.normal(size=(n, n))) / k ** beta; spec[0, 0] = 0
    x = np.real(np.fft.ifft2(spec)); return (x - x.mean()) / x.std()

def normal_from_h(h, k):
    dx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * k; dy = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * k
    n = np.dstack([-dx, dy, np.ones_like(h)]); n /= np.linalg.norm(n, axis=2, keepdims=True)
    return Image.fromarray(((n * 0.5 + 0.5) * 255).astype(np.uint8))

def ladrillo():
    """Ladrillo viejo de bodega: periodo 2 m, ladrillos de 0.25 x 0.065 m (aprox) con llaga gruesa."""
    rows, cols = 24, 8
    yy, xx = np.mgrid[0:N, 0:N].astype(float); rh = N / rows; cw = N / cols
    row = (yy // rh).astype(int); ly = yy - row * rh
    xs = (xx + (row % 2) * cw / 2) % N; col = (xs // cw).astype(int); lx = xs - col * cw
    d = np.minimum(np.minimum(lx, cw - lx), np.minimum(ly, rh - ly))
    bid = row * cols + col; r = np.random.default_rng(31); bv = r.random(rows * cols)[bid]; bw = r.random(rows * cols)[bid]
    n1 = fnoise(N, 1.5, 32); n2 = fnoise(N, 0.8, 33)
    llaga = d < 5
    edge = np.clip(d / 7.0, 0, 1) ** 0.7
    h = edge * (0.75 + 0.25 * bw) + 0.06 * n1 + 0.03 * n2; h[llaga] = 0.05 * n2[llaga]
    base = np.array([0.36, 0.17, 0.11]) * (0.75 + 0.45 * bv[..., None])
    hollin = np.clip(0.5 + 0.35 * fnoise(N, 2.2, 34), 0, 1)[..., None]   # manchas de humo
    alb = base * (0.85 + 0.1 * n1[..., None]) * (0.65 + 0.35 * edge[..., None]) * (0.6 + 0.4 * hollin)
    alb[llaga] = np.array([0.22, 0.2, 0.18]) * (0.9 + 0.1 * n2[llaga, None])
    Image.fromarray(np.clip(alb * 255, 0, 255).astype(np.uint8)).save(TEX + '/T_Ladrillo_Albedo.png')
    normal_from_h(h, 5.0).save(TEX + '/T_Ladrillo_Normal.png')
    return meta_tex(TEX + '/T_Ladrillo_Albedo.png'), meta_tex(TEX + '/T_Ladrillo_Normal.png', normal=True)

def rayo():
    """Haz de luz: blanco con alfa suave en los bordes (u) y que se apaga a lo largo (v)."""
    n = 256; u = (np.arange(n) + 0.5) / n
    lado = np.sin(np.pi * u) ** 2.2
    v = (np.arange(n) + 0.5) / n
    largo = np.clip(v / 0.12, 0, 1) * (1 - v) ** 1.6       # v=0 en la ventana
    a = largo[:, None] * lado[None, :]
    rr = np.random.default_rng(5); vetas = 0.75 + 0.25 * np.repeat(np.convolve(rr.random(n), np.ones(9) / 9, 'same')[None, :], n, 0)
    a = a * vetas
    img = np.zeros((n, n, 4), np.uint8); img[..., :3] = 255; img[..., 3] = np.clip(a * 255, 0, 255).astype(np.uint8)
    Image.fromarray(img[::-1], 'RGBA').save(TEX + '/T_Rayo.png')
    return meta_tex(TEX + '/T_Rayo.png', clamp=True, alpha=True)

# ---------------- materiales
def tex_env(nombre, g):
    return (f"    - {nombre}:\n        m_Texture: {{fileID: {2800000 if g else 0}{', guid: ' + g + ', type: 3' if g else ''}}}\n"
            f"        m_Scale: {{x: 1, y: 1}}\n        m_Offset: {{x: 0, y: 0}}\n")

def mat_lit(nombre, color, alb=None, nor=None, metal=0.0, liso=0.2, emision=None, doble=False, reflejos=True, transparente=False):
    path = f'{MAT}/{nombre}.mat'; g = guid_mat(nombre)
    kws = (['_NORMALMAP'] if nor else []) + (['_EMISSION'] if emision else []) + (['_SURFACE_TYPE_TRANSPARENT'] if transparente else [])
    e = emision or (0, 0, 0)
    open(path, 'w', newline='\n').write(f"""%YAML 1.1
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
  m_LightmapFlags: {2 if emision else 4}
  m_EnableInstancingVariants: 1
  m_DoubleSidedGI: {1 if doble else 0}
  m_CustomRenderQueue: {3000 if transparente else -1}
  stringTagMap:
    RenderType: {'Transparent' if transparente else 'Opaque'}
  disabledShaderPasses:
  - MOTIONVECTORS
{'  - DepthOnly' + chr(10) + '  - SHADOWCASTER' + chr(10) if transparente else ''}  m_LockedProperties:
  m_SavedProperties:
    serializedVersion: 3
    m_TexEnvs:
""" + tex_env('_BaseMap', alb) + tex_env('_MainTex', alb) + tex_env('_BumpMap', nor) + tex_env('_EmissionMap', None) + tex_env('_MetallicGlossMap', None) + f"""    m_Ints: []
    m_Floats:
    - _BumpScale: 1
    - _Cull: {0 if doble else 2}
    - _Metallic: {metal}
    - _Smoothness: {liso}
    - _SmoothnessTextureChannel: 0
    - _WorkflowMode: 1
    - _Surface: {1 if transparente else 0}
    - _Blend: 0
    - _SrcBlend: {5 if transparente else 1}
    - _DstBlend: {10 if transparente else 0}
    - _SrcBlendAlpha: 1
    - _DstBlendAlpha: {10 if transparente else 0}
    - _ZWrite: {0 if transparente else 1}
    - _ReceiveShadows: 1
    - _EnvironmentReflections: {1 if reflejos else 0}
    - _SpecularHighlights: 1
    m_Colors:
    - _BaseColor: {{r: {color[0]}, g: {color[1]}, b: {color[2]}, a: 1}}
    - _Color: {{r: {color[0]}, g: {color[1]}, b: {color[2]}, a: 1}}
    - _EmissionColor: {{r: {e[0]}, g: {e[1]}, b: {e[2]}, a: 1}}
  m_BuildTextureStacks: []
  m_AllowLocking: 1
""")
    open(path + '.meta', 'w', newline='\n').write(f"fileFormatVersion: 2\nguid: {g}\nNativeFormatImporter:\n  externalObjects: {{}}\n  mainObjectFileID: 2100000\n  userData: \n  assetBundleName: \n  assetBundleVariant: \n")
    return g

def mat_aditivo(nombre, tex, color):
    path = f'{MAT}/{nombre}.mat'; g = guid_mat(nombre)
    open(path, 'w', newline='\n').write(f"""%YAML 1.1
%TAG !u! tag:unity3d.com,2011:
--- !u!21 &2100000
Material:
  serializedVersion: 8
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_Name: {nombre}
  m_Shader: {{fileID: 4800000, guid: {PART_UNLIT}, type: 3}}
  m_Parent: {{fileID: 0}}
  m_ModifiedSerializedProperties: 0
  m_ValidKeywords:
  - _SURFACE_TYPE_TRANSPARENT
  m_InvalidKeywords: []
  m_LightmapFlags: 4
  m_EnableInstancingVariants: 0
  m_DoubleSidedGI: 0
  m_CustomRenderQueue: 3000
  stringTagMap:
    RenderType: Transparent
  disabledShaderPasses:
  - DepthOnly
  - SHADOWCASTER
  m_LockedProperties:
  m_SavedProperties:
    serializedVersion: 3
    m_TexEnvs:
""" + tex_env('_BaseMap', tex) + tex_env('_MainTex', tex) + f"""    m_Ints: []
    m_Floats:
    - _Blend: 2
    - _BlendOp: 0
    - _Cull: 0
    - _DstBlend: 1
    - _DstBlendAlpha: 1
    - _SrcBlend: 5
    - _SrcBlendAlpha: 1
    - _Surface: 1
    - _ZWrite: 0
    - _ColorMode: 0
    - _SoftParticlesEnabled: 0
    m_Colors:
    - _BaseColor: {{r: {color[0]}, g: {color[1]}, b: {color[2]}, a: {color[3]}}}
    - _Color: {{r: {color[0]}, g: {color[1]}, b: {color[2]}, a: {color[3]}}}
  m_BuildTextureStacks: []
  m_AllowLocking: 1
""")
    open(path + '.meta', 'w', newline='\n').write(f"fileFormatVersion: 2\nguid: {g}\nNativeFormatImporter:\n  externalObjects: {{}}\n  mainObjectFileID: 2100000\n  userData: \n  assetBundleName: \n  assetBundleVariant: \n")
    return g


# ---------------- texturas PBR CC0 de Poly Haven (origen y licencia en unity/_texturas_origen/LEEME.txt)
ORIGEN_CC0 = os.path.normpath(os.path.join(AQUI, '..', '_texturas_origen'))
TEX_CC0 = TEX + '/CC0'

def preparar_cc0(id_):
    """Copia los mapas a Assets y crea el mapa metal/suavidad de URP (alfa = 1 - rugosidad). Devuelve los guid."""
    import shutil
    os.makedirs(TEX_CC0, exist_ok=True); src = os.path.join(ORIGEN_CC0, id_); g = {}
    for k, suf, normal in (('Diffuse', 'Color', False), ('nor_gl', 'Normal', True), ('AO', 'AO', False), ('Displacement', 'Altura', False)):
        dst = f'{TEX_CC0}/T_{id_}_{suf}.jpg'
        if not os.path.exists(dst): shutil.copyfile(os.path.join(src, k + '.jpg'), dst)
        g[suf] = meta_tex(dst, normal=normal)
    ms = f'{TEX_CC0}/T_{id_}_MetalSuave.png'
    if not os.path.exists(ms):
        r = np.asarray(Image.open(os.path.join(src, 'Rough.jpg')).convert('L'), dtype=np.float32) / 255.0
        img = np.zeros(r.shape + (4,), np.uint8); img[..., 3] = np.clip((1.0 - r) * 255, 0, 255).astype(np.uint8)
        Image.fromarray(img, 'RGBA').save(ms)
    g['MetalSuave'] = meta_tex(ms, alpha=False)
    # AO, altura y metal/suavidad son datos, no color
    for suf in ('AO', 'Altura', 'MetalSuave'):
        f = f'{TEX_CC0}/T_{id_}_{suf}.' + ('png' if suf == 'MetalSuave' else 'jpg')
        txt = open(f + '.meta').read().replace('sRGBTexture: 1', 'sRGBTexture: 0'); open(f + '.meta', 'w', newline='\n').write(txt)
    return g

def mat_pbr(nombre, id_, metros, tinte=(1, 1, 1), suavidad=0.55, relieve=0.005):
    """Material URP Lit con color, normal, metal/suavidad, oclusion y altura (parallax).
    metros = tamano real de la textura; la UV de las mallas va en periodos de 2 m."""
    g = preparar_cc0(id_); path = f'{MAT}/{nombre}.mat'; gm = guid_mat(nombre); esc = round(2.0 / metros, 4)
    def env(n, gu): return (f"    - {n}:\n        m_Texture: {{fileID: {2800000 if gu else 0}{', guid: ' + gu + ', type: 3' if gu else ''}}}\n"
                            f"        m_Scale: {{x: {esc}, y: {esc}}}\n        m_Offset: {{x: 0, y: 0}}\n")
    open(path, 'w', newline='\n').write(f"""%YAML 1.1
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
  m_ValidKeywords:
  - _METALLICSPECGLOSSMAP
  - _NORMALMAP
  - _OCCLUSIONMAP
  - _PARALLAXMAP
  m_InvalidKeywords: []
  m_LightmapFlags: 4
  m_EnableInstancingVariants: 1
  m_DoubleSidedGI: 0
  m_CustomRenderQueue: -1
  stringTagMap:
    RenderType: Opaque
  disabledShaderPasses:
  - MOTIONVECTORS
  m_LockedProperties:
  m_SavedProperties:
    serializedVersion: 3
    m_TexEnvs:
""" + env('_BaseMap', g['Color']) + env('_MainTex', g['Color']) + env('_BumpMap', g['Normal']) + env('_MetallicGlossMap', g['MetalSuave'])
        + env('_OcclusionMap', g['AO']) + env('_ParallaxMap', g['Altura']) + env('_EmissionMap', None) + f"""    m_Ints: []
    m_Floats:
    - _BumpScale: 1.35
    - _Cull: 2
    - _Metallic: 0
    - _Smoothness: {suavidad}
    - _GlossMapScale: {suavidad}
    - _SmoothnessTextureChannel: 0
    - _OcclusionStrength: 1
    - _Parallax: {relieve}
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
    open(path + '.meta', 'w', newline='\n').write(f"fileFormatVersion: 2\nguid: {gm}\nNativeFormatImporter:\n  externalObjects: {{}}\n  mainObjectFileID: 2100000\n  userData: \n  assetBundleName: \n  assetBundleVariant: \n")
    return gm

def mat_llama_vela(nombre='M_LlamaVela'):
    """Material del shader Anuario/LlamaVela (llama animada en el vertex shader)."""
    sg = geo.guid_de(os.path.join(BASE, 'Shaders', 'LlamaVela.shader')); path = f'{MAT}/{nombre}.mat'; gm = guid_mat(nombre)
    open(path, 'w', newline='\n').write(f"""%YAML 1.1
%TAG !u! tag:unity3d.com,2011:
--- !u!21 &2100000
Material:
  serializedVersion: 8
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_Name: {nombre}
  m_Shader: {{fileID: 4800000, guid: {sg}, type: 3}}
  m_Parent: {{fileID: 0}}
  m_ModifiedSerializedProperties: 0
  m_ValidKeywords: []
  m_InvalidKeywords: []
  m_LightmapFlags: 4
  m_EnableInstancingVariants: 0
  m_DoubleSidedGI: 0
  m_CustomRenderQueue: -1
  stringTagMap: {{}}
  disabledShaderPasses: []
  m_LockedProperties:
  m_SavedProperties:
    serializedVersion: 3
    m_TexEnvs: []
    m_Ints: []
    m_Floats:
    - _Tamano: 0.045
    - _Intensidad: 3
    m_Colors:
    - _Color: {{r: 1, g: 0.55, b: 0.15, a: 1}}
  m_BuildTextureStacks: []
  m_AllowLocking: 1
""")
    open(path + '.meta', 'w', newline='\n').write(f"fileFormatVersion: 2\nguid: {gm}\nNativeFormatImporter:\n  externalObjects: {{}}\n  mainObjectFileID: 2100000\n  userData: \n  assetBundleName: \n  assetBundleVariant: \n")
    return gm

KD = {'Piedra': '0.6 0.6 0.6', 'Losa': '0.5 0.5 0.5', 'Madera': '0.4 0.3 0.2', 'Terciopelo': '0.4 0.05 0.05',
      'Ladrillo': '0.5 0.25 0.15', 'Agua': '0.05 0.08 0.07', 'Llama': '1 0.6 0.2', 'Brasa': '0.6 0.15 0.05',
      'Cera': '0.85 0.8 0.65', 'Hierro': '0.15 0.15 0.15', 'LlamaFria': '0.4 0.7 1', 'Grieta': '0.02 0.02 0.02',
      'GrietaLuz': '0.3 0.5 0.9', 'Cristal': '0.4 0.7 0.9', 'Hongo': '0.3 0.8 0.6',
      'PiedraOscura': '0.3 0.3 0.3', 'Hueso': '0.8 0.75 0.6', 'Boveda': '0.5 0.45 0.4', 'Roca': '0.3 0.3 0.3', 'Sillar': '0.55 0.55 0.52', 'LlamaVela': '1 0.6 0.2', 'Raiz': '0.3 0.22 0.15', 'Lienzo': '0.1 0.08 0.06', 'AguaCharco': '0.06 0.06 0.06', 'Suciedad': '0.1 0.09 0.07', 'Hollin': '0.02 0.02 0.02', 'Pocion': '0.1 0.5 0.15', 'Terracota': '0.42 0.2 0.11', 'Tierra': '0.09 0.07 0.05', 'TierraPatio': '0.3 0.25 0.2', 'Hoja': '0.1 0.24 0.07', 'Miel': '0.5 0.26 0.03', 'Tela': '0.55 0.5 0.4', 'Laton': '0.55 0.41 0.17', 'Pergamino': '0.72 0.64 0.46', 'Tapiz': '0.42 0.05 0.04', 'Lomos': '0.2 0.1 0.08', 'Paginas': '0.3 0.26 0.19', 'PocionTenue': '0.03 0.12 0.05', 'VidrioBola': '0.08 0.14 0.22'}

def lomos_libros():
    """Lomos de libros viejos en fila (1 m de estante a lo ancho, 1 fila de alto): colores apagados, nervios y
    rotulos dorados gastados, sombra entre libros. La usan las librerias de la torre de Ravenclaw. Devuelve el guid."""
    rng = np.random.default_rng(5); W, H = 1024, 256
    img = np.zeros((H, W, 3), np.float32); x = 0
    paleta = [(0.28, 0.06, 0.05), (0.07, 0.16, 0.09), (0.06, 0.09, 0.2), (0.24, 0.15, 0.08), (0.05, 0.045, 0.04),
              (0.36, 0.28, 0.17), (0.17, 0.05, 0.1), (0.12, 0.12, 0.1)]
    ruido = fnoise(W, 1.2, 81)[:H] * 0.5 + fnoise(W, 0.6, 82)[:H] * 0.3
    while x < W:
        w = int(rng.integers(14, 44)); c = np.array(paleta[rng.integers(len(paleta))]) * rng.uniform(0.7, 1.25)
        alto = int(H * rng.uniform(0.72, 1.0)); y0 = H - alto
        u = np.linspace(-1, 1, max(w, 2))
        som = (0.55 + 0.45 * np.sqrt(np.clip(1 - u ** 2, 0, 1)))[None, :, None]          # lomo redondeado
        bloque = np.ones((alto, w, 3)) * c * som
        for yb in rng.choice([0.08, 0.14, 0.82, 0.9], size=2, replace=False):            # nervios dorados
            yy = int(alto * yb); bloque[yy:yy + 3] = np.array([0.55, 0.42, 0.18]) * som[0] * rng.uniform(0.5, 1)
        if rng.random() < 0.6:                                                            # tejuelo (rotulo)
            ya = int(alto * rng.uniform(0.25, 0.4)); bloque[ya:ya + int(alto * 0.12), 2:-2] = c * 0.5 + np.array([0.12, 0.1, 0.06])
        x1 = min(W, x + w); img[y0:, x:x1] = bloque[:, :x1 - x]
        img[:, x:x + 1] *= 0.25; x = x1 + int(rng.integers(0, 3))                          # sombra entre libros
    img *= (1 + 0.25 * ruido[..., None]); img[:int(H * 0.02)] *= 0.3
    p = TEX + '/T_Lomos_Libros.png'
    Image.fromarray((np.clip(img * 1.15, 0, 1) * 255).astype(np.uint8)).save(p)   # ya en sRGB: tonos apagados
    return meta_tex(p)

def lienzo_retrato():
    """Oleo de relleno para los retratos: busto pintado de un alumno con tunica oscura sobre fondo ocre calido,
    la cara sin rasgos (el equipo pone la foto real en el campo 'imagen' del componente Retrato).
    Mas claro que el de antes, que con la cortina descorrida se veia casi negro. Devuelve el guid de la textura."""
    from PIL import ImageFilter
    n = 1024; yy, xx = np.mgrid[0:n, 0:n] / n
    pincel = fnoise(n, 1.6, 71)[..., None]; fino = fnoise(n, 0.7, 72)[..., None]
    luz = np.clip(1.15 - 1.3 * np.hypot(xx - 0.4, yy - 0.28), 0, 1)[..., None]           # foco de taller arriba a la izquierda
    col = np.array([0.2, 0.15, 0.09]) + np.array([0.3, 0.22, 0.11]) * luz
    col = col * (1 + 0.3 * pincel + 0.08 * fino)
    def mancha(mask, r):
        return np.asarray(Image.fromarray((mask * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(r)), np.float32)[..., None] / 255
    tunica = mancha(((((xx - 0.5) / 0.4) ** 2 + ((yy - 1.02) / 0.4) ** 2) < 1), 8)
    cuello = mancha((np.abs(xx - 0.5) < 0.075) & (yy > 0.5) & (yy < 0.68), 6)
    cara = mancha((((xx - 0.5) / 0.135) ** 2 + ((yy - 0.38) / 0.17) ** 2) < 1, 7)
    pelo = mancha(((((xx - 0.5) / 0.15) ** 2 + ((yy - 0.31) / 0.13) ** 2) < 1) & (yy < 0.33), 6)
    corbata = mancha((np.abs(xx - 0.5) < 0.03 + 0.02 * (yy - 0.66) / 0.3) & (yy > 0.66) & (yy < 0.98), 3)
    piel = np.array([0.62, 0.47, 0.36]) * (0.75 + 0.35 * luz) * (1 + 0.1 * pincel)
    col = col * (1 - tunica) + np.array([0.06, 0.055, 0.06]) * (1 + 0.4 * pincel) * tunica
    col = col * (1 - cuello) + piel * 0.85 * cuello
    col = col * (1 - cara) + piel * cara
    col = col * (1 - pelo) + np.array([0.16, 0.1, 0.06]) * (1 + 0.3 * pincel) * pelo
    col = col * (1 - corbata) + np.array([0.35, 0.3, 0.22]) * corbata                   # corbata neutra: vale para las cuatro casas
    craq = (np.abs(fnoise(n, 1.0, 73)) < 0.012)[..., None]                              # craquelado del barniz viejo
    col = col * np.where(craq, 0.7, 1.0)
    vin = np.clip(1.3 - 0.9 * np.hypot(xx - 0.5, yy - 0.5), 0.45, 1)[..., None]
    p = TEX + '/T_Lienzo_Retrato.png'
    Image.fromarray((np.clip(col * vin, 0, 1) ** 0.85 * 255).astype(np.uint8)).save(p)
    return meta_tex(p)

def vision_bola():
    """Vision de la bola de cristal (relleno): un ojo de runas que se ve en el cristal. Fondo negro (aditivo)."""
    n = 512; yy, xx = (np.mgrid[0:n, 0:n] - n / 2 + 0.5) / (n / 2); r = np.hypot(xx, yy); a = np.arctan2(yy, xx)
    v = np.zeros((n, n))
    for rr, ancho in ((0.88, 0.02), (0.72, 0.012), (0.3, 0.05)):
        v += np.exp(-((r - rr) / ancho) ** 2)
    v += np.exp(-((r - 0.8) / 0.05) ** 2) * (np.cos(a * 24) > 0.7)                                         # runas del anillo
    ojo = (np.abs(yy) < 0.32 * np.sqrt(np.clip(1 - (xx / 0.62) ** 2, 0, 1)))
    v += 0.5 * ojo * np.exp(-r * 2) + 1.2 * np.exp(-(r / 0.12) ** 2)
    v *= np.clip(1 - r, 0, 1) ** 0.3 * (0.8 + 0.2 * fnoise(n, 1.2, 81).clip(-2, 2) / 2)
    col = np.clip(v[..., None] * np.array([0.55, 0.8, 1.0]), 0, 1)
    p = TEX + '/T_Vision_Bola.png'; Image.fromarray((col * 255).astype(np.uint8)).save(p)
    return meta_tex(p, clamp=True)

def manchas():
    """Mugre y humedad (sube desde el suelo, con chorretones) y hollin de antorcha. RGBA, la forma va en alfa."""
    n = 512; yy, xx = np.mgrid[0:n, 0:n] / n; v = 1 - yy                     # v = 0 abajo (la imagen se guarda de arriba abajo)
    ruido = fnoise(n, 1.4, 91) * 0.5 + fnoise(n, 0.8, 92) * 0.2
    churretes = np.repeat(fnoise(n, 1.8, 93).mean(axis=0, keepdims=True), n, axis=0)     # varia solo en horizontal
    altura = 0.35 + 0.22 * churretes + 0.08 * ruido
    a = np.clip((altura - v) * 4.0, 0, 1) ** 1.3 * np.clip(0.75 + 0.35 * ruido, 0, 1)
    col = np.stack([0.11 + 0.03 * ruido, 0.1 + 0.03 * ruido, 0.075 + 0.02 * ruido], -1) * (0.8 + 0.4 * np.clip(1 - v * 2, 0, 1))[..., None]
    p1 = TEX + '/T_Suciedad.png'
    Image.fromarray((np.dstack([np.clip(col, 0, 1), np.clip(a * 0.85, 0, 1)]) * 255).astype(np.uint8), 'RGBA').save(p1)
    # hollin: penacho que nace abajo en el centro y se abre hacia arriba
    ancho = 0.08 + 0.32 * v ** 0.8
    h = np.exp(-((xx - 0.5 + 0.03 * fnoise(n, 1.6, 94)) / ancho) ** 2) * np.clip(v * 6, 0, 1) * (1 - v) ** 0.7
    h = np.clip(h * (0.85 + 0.3 * fnoise(n, 1.0, 95)), 0, 1)
    p2 = TEX + '/T_Hollin.png'
    Image.fromarray((np.dstack([np.full((n, n, 3), 0.02), h * 0.9]) * 255).astype(np.uint8), 'RGBA').save(p2)
    return meta_tex(p1, alpha=True), meta_tex(p2, alpha=True, clamp=True)

def crear():
    alb, nor = ladrillo()
    piedra_alb = re.search(r'guid: (\w+)', open(TEX + '/T_Piedra_Albedo.png.meta').read()).group(1)
    piedra_nor = re.search(r'guid: (\w+)', open(TEX + '/T_Piedra_Normal.png.meta').read()).group(1)
    G = {n: guid_mat('M_' + n) for n in ('Madera',)}
    # terciopelo rojo real (Poly Haven velour_velvet, 28 cm): cortina de los retratos y cojines; sin relieve (es tela)
    G['Terciopelo'] = mat_pbr('M_Terciopelo', 'velour_velvet', 0.284, tinte=(0.5, 0.42, 0.42), suavidad=0.22, relieve=0.0)   # oscuro y mate: si no parece plastico
    # texturas reales CC0 (Poly Haven) para la piedra, bovedas, suelos, ladrillo, cripta y roca
    G['Piedra'] = mat_pbr('M_Piedra', 'stone_wall_04', 1.7, tinte=(0.82, 0.8, 0.76), relieve=0.014)        # sillería vieja de juntas hundidas
    G['Sillar'] = mat_pbr('M_Sillar', 'medieval_blocks_03', 2.0, tinte=(0.8, 0.78, 0.74), relieve=0.008)    # pilares, nervios, molduras
    G['Boveda'] = mat_pbr('M_Boveda', 'castle_brick_07', 2.5, tinte=(0.62, 0.6, 0.58), relieve=0.003)
    G['Losa'] = mat_pbr('M_Losa', 'monastery_stone_floor', 1.3, tinte=(0.62, 0.6, 0.57), suavidad=0.35, relieve=0.002)   # losa mas pequena y casi plana
    G['Ladrillo'] = mat_pbr('M_Ladrillo', 'medieval_red_brick', 2.0, tinte=(0.8, 0.72, 0.66))
    G['PiedraOscura'] = mat_pbr('M_PiedraOscura', 'mossy_stone_wall', 2.0, tinte=(0.6, 0.62, 0.6), relieve=0.012)
    G['Roca'] = mat_pbr('M_Roca', 'dark_rock', 2.0, tinte=(0.75, 0.73, 0.7), relieve=0.0, suavidad=0.25)   # cascote seco: mate
    G['Raiz'] = mat_pbr('M_Raiz', 'bark_brown_02', 1.0, tinte=(0.55, 0.5, 0.45), relieve=0.0, suavidad=0.3)
    G['Agua'] = mat_lit('M_Agua', (0.012, 0.022, 0.018), metal=0.0, liso=0.9, reflejos=False)
    G['Llama'] = mat_lit('M_Llama', (0, 0, 0), emision=(1.35, 0.36, 0.05), doble=True)
    G['Brasa'] = mat_lit('M_Brasa', (0.05, 0.02, 0.01), emision=(1.6, 0.35, 0.06), liso=0.1)
    G['Cera'] = mat_lit('M_Cera', (0.78, 0.72, 0.58), liso=0.45)
    G['Hierro'] = mat_lit('M_Hierro', (0.09, 0.085, 0.08), metal=0.85, liso=0.35)
    G['LlamaFria'] = mat_lit('M_LlamaFria', (0, 0, 0), emision=(0.45, 1.1, 2.8), doble=True)
    G['Grieta'] = mat_lit('M_Grieta', (0.015, 0.014, 0.013), liso=0.05)
    G['GrietaLuz'] = mat_lit('M_GrietaLuz', (0.02, 0.03, 0.05), emision=(0.12, 0.22, 0.5), liso=0.3)
    G['Cristal'] = mat_lit('M_Cristal', (0.15, 0.3, 0.45), emision=(0.15, 0.32, 0.65), liso=0.9)
    G['Hongo'] = mat_lit('M_Hongo', (0.2, 0.35, 0.3), emision=(0.25, 0.85, 0.6), liso=0.4)
    G['Hueso'] = mat_lit('M_Hueso', (0.74, 0.69, 0.56), liso=0.3)
    G['LlamaVela'] = mat_llama_vela()
    G['AguaCharco'] = mat_lit('M_AguaCharco', (0.06, 0.06, 0.055), liso=0.93)   # charco fino: casi espejo, deja ver la losa oscura
    vision_bola()
    g_suc, g_hol = manchas()
    G['Suciedad'] = mat_lit('M_Suciedad', (1, 1, 1), alb=g_suc, liso=0.15, transparente=True)
    G['Hollin'] = mat_lit('M_Hollin', (1, 1, 1), alb=g_hol, liso=0.05, reflejos=False, transparente=True)
    # objetos propios de cada casa (piezas_casas.py)
    G['Pocion'] = mat_lit('M_Pocion', (0.04, 0.22, 0.07), emision=(0.06, 0.45, 0.12), liso=0.9)
    G['Terracota'] = mat_lit('M_Terracota', (0.42, 0.2, 0.11), liso=0.2)
    G['Tierra'] = mat_lit('M_Tierra', (0.09, 0.065, 0.045), liso=0.1)
    # patio del claustro: tierra con piedras, musgo y hierbajos (Poly Haven brown_mud_rocks_01, 1,3 m); antes era tierra lisa casi negra
    G['TierraPatio'] = mat_pbr('M_TierraPatio', 'brown_mud_rocks_01', 1.3, tinte=(0.7, 0.68, 0.64), suavidad=0.3, relieve=0.01)
    G['Hoja'] = mat_lit('M_Hoja', (0.1, 0.24, 0.07), liso=0.35, doble=True)
    G['Miel'] = mat_lit('M_Miel', (0.5, 0.26, 0.03), liso=0.85)
    G['Tela'] = mat_lit('M_Tela', (0.55, 0.5, 0.4), liso=0.1)
    G['Laton'] = mat_lit('M_Laton', (0.55, 0.41, 0.17), metal=0.9, liso=0.6)
    G['Pergamino'] = mat_lit('M_Pergamino', (0.72, 0.64, 0.46), liso=0.15)
    G['Tapiz'] = mat_lit('M_Tapiz', (0.42, 0.05, 0.04), liso=0.12, doble=True)
    G['Lienzo'] = mat_lit('M_Lienzo', (1, 1, 1), alb=lienzo_retrato(), liso=0.35)
    G['Paginas'] = mat_lit('M_Paginas', (0.3, 0.26, 0.19), liso=0.12)                                  # cantos de los libros
    G['PocionTenue'] = mat_lit('M_PocionTenue', (0.03, 0.12, 0.05), emision=(0.015, 0.11, 0.035), liso=0.9)   # frascos de venenos: brillo sutil
    G['VidrioBola'] = mat_lit('M_VidrioBola', (0.08, 0.14, 0.22), emision=(0.07, 0.16, 0.38), liso=0.95)     # bola de cristal de Ravenclaw
    G['Lomos'] = mat_lit('M_Lomos', (1, 1, 1), alb=lomos_libros(), liso=0.3)   # librerias de Ravenclaw
    # el importador OBJ busca el .mtl junto al .obj: una copia en cada carpeta de mallas generadas
    import rutas
    for carpeta in ['Modelos/Arquitectura', 'Modelos/Arquitectura/Salas', 'Modelos/Arquitectura/Rocas'] + sorted({rutas.carpeta_pieza(sm) for sm in rutas.PIEZA}):
        os.makedirs(BASE + '/' + carpeta, exist_ok=True)
        open(BASE + '/' + carpeta + '/Kit.mtl', 'w', newline='\n').write(''.join(f'newmtl {n}\nKd {kd}\n' for n, kd in KD.items()))
    geo.MATERIALES_KIT.update(G)
    return G

if __name__ == '__main__':
    print(crear())
