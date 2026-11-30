import os,re,glob,sys
import rutas   # los de Tripo estan repartidos por uso en Modelos/<Categoria>/<nombre>
SOLO=sys.argv[1:]   # nombres de carpeta: si se dan, solo se rehacen esas
def g(p): return re.search(r'guid: (\w+)',open(p+'.meta').read()).group(1) if p and os.path.exists(p+'.meta') else None
METAL={'brasero':(0.85,0.5),'cadenas':(0.9,0.55),'candelabro':(0.85,0.55),'candelabro_pie':(0.85,0.55),'reja_ala':(0.9,0.5),
       'antorcha_pared':(0.55,0.45),'caldero':(0.8,0.45),'cofre':(0.35,0.45),'marco_retrato':(0.5,0.5),'emblema_casa':(0.6,0.5),'bola_cristal':(0.3,0.85)}
PIEDRA={'estatua_caballero','trono','sarcofago','escombros'}   # piedra: mate
TINTE={'trono':(0.62,0.6,0.57),'sarcofago':(0.6,0.6,0.58),'estatua_caballero':(0.85,0.85,0.85),'escombros':(0.6,0.6,0.58),'atril':(0.8,0.78,0.75)}
EMIS={'vela_flotante':0.8,'bola_cristal':0.4,'estante_pociones':0.45,'caldero':0.4}
for mdir in sorted(rutas.MODELOS+'/'+rutas.MODELO[n][0]+'/'+n+'/' for n in rutas.MODELO if rutas.MODELO[n][1]==rutas.TRIPO):
    if SOLO and os.path.basename(os.path.normpath(mdir)) not in SOLO: continue
    carpeta=os.path.basename(os.path.normpath(mdir)); em=EMIS.get(carpeta,0)
    fbm=glob.glob(mdir+'*.fbm')
    if not fbm: continue
    fbm=fbm[0]
    def tex(suf):
        c=glob.glob(f'{fbm}/*_{suf}')
        return g(c[0]) if c else None
    base=tex('basecolor.jpg'); nrm=tex('normal.jpg'); ms=tex('metallic_Smoothness.png')
    for mat in glob.glob(mdir+'Materials/*.mat'):
        name=os.path.basename(mat)[:-4]
        def te(n,gu): return f"    - {n}:\n        m_Texture: {{fileID: {2800000 if gu else 0}{', guid: '+gu+', type: 3' if gu else ''}}}\n        m_Scale: {{x: 1, y: 1}}\n        m_Offset: {{x: 0, y: 0}}\n"
        kws=[k for k,c in (('_NORMALMAP',nrm),('_METALLICSPECGLOSSMAP',ms),('_EMISSION',em)) if c]
        open(mat,'w').write(f"""%YAML 1.1
%TAG !u! tag:unity3d.com,2011:
--- !u!21 &2100000
Material:
  serializedVersion: 8
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_Name: {name}
  m_Shader: {{fileID: 4800000, guid: 933532a4fcc9baf4fa0491de14d08ed7, type: 3}}
  m_Parent: {{fileID: 0}}
  m_ModifiedSerializedProperties: 0
  m_ValidKeywords:{''.join(chr(10)+'  - '+k for k in kws) if kws else ' []'}
  m_InvalidKeywords: []
  m_LightmapFlags: {2 if em else 4}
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
"""+te('_BaseMap',base)+te('_MainTex',base)+te('_BumpMap',nrm)+te('_MetallicGlossMap',ms)+(te('_EmissionMap',base) if em else '')+f"""    m_Ints: []
    m_Floats:
    - _BumpScale: 1
    - _Cull: {0 if 'tela' in name else 2}
    - _Metallic: {1 if ms else METAL.get(carpeta,(0,0))[0]}
    - _Smoothness: {1 if ms else (METAL[carpeta][1] if carpeta in METAL else (0.12 if carpeta in PIEDRA else 0.25))}
    - _SmoothnessTextureChannel: 0
    - _WorkflowMode: 1
    - _Surface: 0
    - _ReceiveShadows: 1
    - _EnvironmentReflections: 1
    - _SpecularHighlights: 1
    m_Colors:
    - _BaseColor: {{r: {TINTE.get(carpeta,(1,1,1))[0]}, g: {TINTE.get(carpeta,(1,1,1))[1]}, b: {TINTE.get(carpeta,(1,1,1))[2]}, a: 1}}
    - _Color: {{r: {TINTE.get(carpeta,(1,1,1))[0]}, g: {TINTE.get(carpeta,(1,1,1))[1]}, b: {TINTE.get(carpeta,(1,1,1))[2]}, a: 1}}
    - _EmissionColor: {{r: {em}, g: {em}, b: {em}, a: 1}}
  m_BuildTextureStacks: []
  m_AllowLocking: 1
""")
        print('mat',name,bool(base),bool(nrm),bool(ms))
