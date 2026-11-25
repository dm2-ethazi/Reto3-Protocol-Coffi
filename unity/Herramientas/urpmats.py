import os,re,glob,sys
D=os.path.expanduser('~/mnt/Reto3-Protocol-Coffi/unity/Assets/_Anuario/Modelos/Tripo')
def g(p): return re.search(r'guid: (\w+)',open(p+'.meta').read()).group(1) if p and os.path.exists(p+'.meta') else None
EMIS={'vela_flotante':0.8,'bola_cristal':0.4,'estante_pociones':0.45,'caldero':0.4}
for mdir in sorted(glob.glob(D+'/*/')):
    em=EMIS.get(os.path.basename(mdir.rstrip('/')),0)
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
    - _Metallic: {1 if ms else 0}
    - _Smoothness: {1 if ms else 0.25}
    - _SmoothnessTextureChannel: 0
    - _WorkflowMode: 1
    - _Surface: 0
    - _ReceiveShadows: 1
    - _EnvironmentReflections: 1
    - _SpecularHighlights: 1
    m_Colors:
    - _BaseColor: {{r: 1, g: 1, b: 1, a: 1}}
    - _Color: {{r: 1, g: 1, b: 1, a: 1}}
    - _EmissionColor: {{r: {em}, g: {em}, b: {em}, a: 1}}
  m_BuildTextureStacks: []
  m_AllowLocking: 1
""")
        print('mat',name,bool(base),bool(nrm),bool(ms))
