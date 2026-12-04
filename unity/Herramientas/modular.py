import os, uuid, itertools, math, re, glob, sys
import numpy as np
# rutas relativas a este archivo (Herramientas/..): funciona en cualquier PC
HERR=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,HERR)
BASE=os.path.normpath(os.path.join(HERR,'..','Assets','_Anuario')).replace('\\','/')
KIT=BASE+'/Prefabs/Kit'; MOD=BASE+'/Prefabs/Modulos'
os.makedirs(KIT,exist_ok=True); os.makedirs(MOD,exist_ok=True)
MAT={}
for f in glob.glob(BASE+'/Materiales/Blockout/*.mat.meta'):
    n=os.path.basename(f).split('_',1)[1].split('.')[0]
    MAT[n]=re.search(r'guid: (\w+)',open(f).read()).group(1)
H=4.0; T=0.5
ids=itertools.count(2000000001,11)
ATRIL_RY=0   # giro del atril de Sketchfab para que su frente mire a -Z
HDR="%YAML 1.1\n%TAG !u! tag:unity3d.com,2011:\n"
def q(ry):
    a=math.radians(ry)/2; return (0,round(math.sin(a),6),0,round(math.cos(a),6))
def qe(rx,ry):
    """Cuaternion de Unity para los angulos (rx, ry, 0): q = qy * qx."""
    if not rx: return q(ry)   # igual que antes para lo que solo gira en Y (no cambia los prefabs existentes)
    sx,cx=math.sin(math.radians(rx)/2),math.cos(math.radians(rx)/2); sy,cy=math.sin(math.radians(ry)/2),math.cos(math.radians(ry)/2)
    return (round(cy*sx,6),round(cx*sy,6),round(-sx*sy,6),round(cx*cy,6))
class GO:
    def __init__(s,name,parent=None,pos=(0,0,0),scale=(1,1,1),mat=None,ry=0,static=True,light=None,scripts=(),rx=0,sonda=None):
        # light: (color, intensidad, alcance) para un punto de luz, o dict con tipo='foco', ang y sombra
        if isinstance(light,tuple): light=dict(col=light[0],i=light[1],r=light[2])
        s.sonda=sonda; s.sd=next(ids) if sonda else None
        s.rx=rx; s.light=light;s.lt=next(ids) if light else None
        s.scripts=[(g,f,next(ids)) for g,f in scripts]
        s.name=name;s.parent=parent;s.pos=tuple(round(v,3) for v in pos);s.scale=scale;s.mat=mat;s.ry=ry;s.static=static
        s.go=next(ids);s.tr=next(ids);s.children=[]
        if mat: s.mf,s.mr,s.bc=next(ids),next(ids),next(ids)
        if parent: parent.children.append(s)
class PI:
    def __init__(s,src,name,parent,pos=(0,0,0),ry=0,scale=1,rx=0):
        s.rx=rx; s.src=src;s.name=name;s.parent=parent;s.pos=tuple(round(v,3) for v in pos);s.ry=ry;s.scale=scale
        s.pi=next(ids);s.tr=next(ids)
        if parent: parent.children.append(s)
def walk(n):
    yield n
    for c in getattr(n,'children',[]): yield from walk(c)
def emitGO(s,fatherTr):
    comps=[s.tr]+([s.mf,s.mr,s.bc] if s.mat else [])+([s.lt] if s.light else [])+([s.sd] if s.sonda else [])+[c for _,_,c in s.scripts]
    x,y,z,w=qe(s.rx,s.ry)
    o=f"""--- !u!1 &{s.go}
GameObject:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  serializedVersion: 6
  m_Component:
"""+''.join(f"  - component: {{fileID: {c}}}\n" for c in comps)+f"""  m_Layer: 0
  m_Name: {s.name}
  m_TagString: Untagged
  m_Icon: {{fileID: 0}}
  m_NavMeshLayer: 0
  m_StaticEditorFlags: {4294967295 if s.static else 0}
  m_IsActive: 1
--- !u!4 &{s.tr}
Transform:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {s.go}}}
  serializedVersion: 2
  m_LocalRotation: {{x: {x}, y: {y}, z: {z}, w: {w}}}
  m_LocalPosition: {{x: {s.pos[0]}, y: {s.pos[1]}, z: {s.pos[2]}}}
  m_LocalScale: {{x: {s.scale[0]}, y: {s.scale[1]}, z: {s.scale[2]}}}
  m_ConstrainProportionsScale: 0
"""
    o+=("  m_Children:\n"+''.join(f"  - {{fileID: {c.tr}}}\n" for c in s.children)) if s.children else "  m_Children: []\n"
    o+=f"  m_Father: {{fileID: {fatherTr}}}\n  m_LocalEulerAnglesHint: {{x: {s.rx}, y: {s.ry}, z: 0}}\n"
    if s.light:
        L=s.light; c,inten,rng=L['col'],L['i'],L['r']; foco=L.get('tipo')=='foco'; ang=L.get('ang',30)
        o+=f"""--- !u!108 &{s.lt}
Light:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {s.go}}}
  m_Enabled: 1
  serializedVersion: 11
  m_Type: {0 if foco else 2}
  m_Color: {{r: {c[0]:.4f}, g: {c[1]:.4f}, b: {c[2]:.4f}, a: 1}}
  m_Intensity: {inten}
  m_Range: {rng}
  m_SpotAngle: {ang}
  m_InnerSpotAngle: {round(ang*0.45,2) if foco else 21.8}
  m_CookieSize: 10
  m_Shadows:
    m_Type: {2 if L.get('sombra') else 0}
    m_Resolution: -1
    m_CustomResolution: -1
    m_Strength: 1
    m_Bias: 0.05
    m_NormalBias: 0.4
    m_NearPlane: 0.2
  m_Lightmapping: 4
  m_LightShadowCasterMode: 0
  m_BounceIntensity: 1
  m_ColorTemperature: 6570
  m_UseColorTemperature: 0
  m_RenderMode: 0
  m_CullingMask:
    serializedVersion: 2
    m_Bits: 4294967295
"""
    if s.sonda:
        sx_,sy_,sz_=s.sonda
        o+=f"""--- !u!215 &{s.sd}
ReflectionProbe:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {s.go}}}
  m_Enabled: 1
  serializedVersion: 2
  m_Type: 0
  m_Mode: 1
  m_RefreshMode: 0
  m_TimeSlicingMode: 0
  m_Resolution: 128
  m_UpdateFrequency: 0
  m_BoxSize: {{x: {sx_}, y: {sy_}, z: {sz_}}}
  m_BoxOffset: {{x: 0, y: 0, z: 0}}
  m_NearClip: 0.3
  m_FarClip: 60
  m_ShadowDistance: 0
  m_ClearFlags: 2
  m_BackGroundColor: {{r: 0, g: 0, b: 0, a: 0}}
  m_CullingMask:
    serializedVersion: 2
    m_Bits: 4294967295
  m_IntensityMultiplier: 1
  m_BlendDistance: 1
  m_HDR: 1
  m_BoxProjection: 1
  m_RenderDynamicObjects: 0
  m_UseOcclusionCulling: 1
  m_Importance: 1
  m_CustomBakedTexture: {{fileID: 0}}
"""
    for g,campos,c in s.scripts:
        o+=f"""--- !u!114 &{c}
MonoBehaviour:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {s.go}}}
  m_Enabled: 1
  m_EditorHideFlags: 0
  m_Script: {{fileID: 11500000, guid: {g}, type: 3}}
  m_Name: 
  m_EditorClassIdentifier: 
"""+''.join(f"  {k}: {v}\n" for k,v in campos.items())
    if s.mat:
        o+=f"""--- !u!33 &{s.mf}
MeshFilter:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {s.go}}}
  m_Mesh: {{fileID: 10202, guid: 0000000000000000e000000000000000, type: 0}}
--- !u!23 &{s.mr}
MeshRenderer:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {s.go}}}
  m_Enabled: {0 if s.name=='Colision' else 1}
  m_CastShadows: 1
  m_ReceiveShadows: 1
  m_DynamicOccludee: 1
  m_StaticShadowCaster: 0
  m_MotionVectors: 1
  m_LightProbeUsage: 1
  m_ReflectionProbeUsage: 1
  m_RayTracingMode: 2
  m_RayTraceProcedural: 0
  m_RenderingLayerMask: 1
  m_RendererPriority: 0
  m_Materials:
  - {{fileID: 2100000, guid: {MAT[s.mat]}, type: 2}}
  m_StaticBatchInfo:
    firstSubMesh: 0
    subMeshCount: 0
  m_StaticBatchRoot: {{fileID: 0}}
  m_ProbeAnchor: {{fileID: 0}}
  m_LightProbeVolumeOverride: {{fileID: 0}}
  m_ScaleInLightmap: 1
  m_ReceiveGI: 1
  m_PreserveUVs: 0
  m_IgnoreNormalsForChartDetection: 0
  m_ImportantGI: 0
  m_StitchLightmapSeams: 1
  m_SelectedEditorRenderState: 3
  m_MinimumChartSize: 4
  m_AutoUVMaxDistance: 0.5
  m_AutoUVMaxAngle: 89
  m_LightmapParameters: {{fileID: 0}}
  m_SortingLayerID: 0
  m_SortingLayer: 0
  m_SortingOrder: 0
  m_AdditionalVertexStreams: {{fileID: 0}}
--- !u!65 &{s.bc}
BoxCollider:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {s.go}}}
  m_Material: {{fileID: 0}}
  m_IncludeLayers:
    serializedVersion: 2
    m_Bits: 0
  m_ExcludeLayers:
    serializedVersion: 2
    m_Bits: 0
  m_LayerOverridePriority: 0
  m_IsTrigger: 0
  m_ProvidesContacts: 0
  m_Enabled: 1
  serializedVersion: 3
  m_Size: {{x: 1, y: 1, z: 1}}
  m_Center: {{x: 0, y: 0, z: 0}}
"""
    return o
def emitPI(s,fatherTr):
    g=s.src.guid; rt=s.src.root.tr; rg=s.src.root.go
    x,y,z,w=qe(s.rx,s.ry); ex=s.rx
    if isinstance(s.src,FBX) and s.src.zup:  # Tripo FBX es Z-up -> -90 X; s.ry = giro extra por modelo (antorcha -90 para pegar la placa al muro)
        a=math.radians(s.ry)/2; c,sn=math.cos(a),math.sin(a); r=math.sqrt(.5)
        x,y,z,w=round(-r*c,6),round(r*sn,6),round(r*sn,6),round(r*c,6); ex=-90
    mods=[(rt,'m_LocalPosition.x',s.pos[0]),(rt,'m_LocalPosition.y',s.pos[1]),(rt,'m_LocalPosition.z',s.pos[2]),
          (rt,'m_LocalRotation.w',w),(rt,'m_LocalRotation.x',x),(rt,'m_LocalRotation.y',y),(rt,'m_LocalRotation.z',z),
          (rt,'m_LocalEulerAnglesHint.x',ex),(rt,'m_LocalEulerAnglesHint.y',s.ry),(rt,'m_LocalEulerAnglesHint.z',0),(rg,'m_Name',s.name)]
    if isinstance(s.scale,tuple): mods+=[(rt,'m_LocalScale.x',s.scale[0]),(rt,'m_LocalScale.y',s.scale[1]),(rt,'m_LocalScale.z',s.scale[2])]
    elif s.scale!=1: mods+=[(rt,'m_LocalScale.x',s.scale),(rt,'m_LocalScale.y',s.scale),(rt,'m_LocalScale.z',s.scale)]
    o=f"""--- !u!1001 &{s.pi}
PrefabInstance:
  m_ObjectHideFlags: 0
  serializedVersion: 2
  m_Modification:
    serializedVersion: 3
    m_TransformParent: {{fileID: {fatherTr}}}
    m_Modifications:
"""
    for t,p,v in mods:
        o+=f"    - target: {{fileID: {t}, guid: {g}, type: 3}}\n      propertyPath: {p}\n      value: {v}\n      objectReference: {{fileID: 0}}\n"
    o+=f"""    m_RemovedComponents: []
    m_RemovedGameObjects: []
    m_AddedGameObjects: []
    m_AddedComponents: []
  m_SourcePrefab: {{fileID: 100100000, guid: {g}, type: 3}}
--- !u!4 &{s.tr} stripped
Transform:
  m_CorrespondingSourceObject: {{fileID: {rt}, guid: {g}, type: 3}}
  m_PrefabInstance: {{fileID: {s.pi}}}
  m_PrefabAsset: {{fileID: 0}}
"""
    return o
def emit_tree(root,fatherTr=0):
    out=[]
    def rec(n,f):
        if isinstance(n,PI): out.append(emitPI(n,f)); return
        out.append(emitGO(n,f))
        for c in n.children: rec(c,n.tr)
    rec(root,fatherTr); return ''.join(out)
class Prefab:
    def __init__(s,folder,name):
        s.path=f'{folder}/{name}.prefab'; s.name=name
        meta=s.path+'.meta'
        s.guid=re.search(r'guid: (\w+)',open(meta).read()).group(1) if os.path.exists(meta) else uuid.uuid4().hex
        s.root=GO(name,static=True)
    def save(s):
        open(s.path,'w').write(HDR+emit_tree(s.root))
        open(s.path+'.meta','w').write(f"fileFormatVersion: 2\nguid: {s.guid}\nPrefabImporter:\n  externalObjects: {{}}\n  userData: \n  assetBundleName: \n  assetBundleVariant: \n")
def cube(parent,name,c,size,mat): return GO(name,parent,c,tuple(round(v,3) for v in size),mat)
class FBX:
    class R: tr=-8679921383154817045; go=919132149155446097
    def __init__(s,name):
        p=BASE+'/'+rutas.carpeta(name)+'/'; f=[x for x in os.listdir(p) if x.endswith('.fbx')][0]   # rutas.py: carpeta por uso
        s.guid=re.search(r'guid: (\w+)',open(p+f+'.meta',encoding='utf-8').read()).group(1); s.root=FBX.R
        import fbxbounds; b=fbxbounds.read(p+f); v=[x for a in b['verts'] for x in a]
        mn=[min(v[k::3]) for k in range(3)]; mx=[max(v[k::3]) for k in range(3)]
        s.sf='Sketchfab' in rutas.MODELO[name][1]; s.centro=(0,0,0)
        if s.sf:   # FBX original de Sketchfab: Y arriba de verdad, unidades del archivo (Unity aplica UnitScaleFactor/100)
            k=b.get('UnitScaleFactor',100.0)/100; s.zup=False
            umn=(-mx[0]*k,mn[1]*k,mn[2]*k); umx=(-mn[0]*k,mx[1]*k,mx[2]*k)   # Unity niega X
            s.ext=(umx[0]-umn[0],umx[2]-umn[2],umx[1]-umn[1])
            s.centro=(-(umn[0]+umx[0])/2,-umn[1],-(umn[2]+umx[2])/2)        # para dejar el pivote en el centro de la base
            return
        e=[mx[k]-mn[k] for k in range(3)]
        s.zup=abs(mn[2])<abs(mn[1])   # la base del modelo esta en z=0 (Tripo HD / Smart Mesh) o en y=0 (P1); tolerante a mallas reducidas en Blender
        s.ext=(e[0],e[1],e[2]) if s.zup else (e[0],e[2],e[1])   # (ancho x, fondo, alto) en el marco del modelo
    def desplaza(s,ry,sc):
        """Posicion local del modelo para que su base quede centrada en el pivote del prefab (giro ry, escala sc)."""
        a=math.radians(ry); x,y,z=(c*sc for c in s.centro)
        return (round(x*math.cos(a)+z*math.sin(a),4),round(y,4),round(-x*math.sin(a)+z*math.cos(a),4))
import importlib, rutas, modelos_trellis; import materiales, geo; materiales.crear()   # texturas/materiales nuevos y mapa nombre->material para los .meta de los OBJ
sys_path=os.path.dirname(os.path.abspath(__file__))
import sys; sys.path.insert(0,sys_path)
import rutas; importlib.reload(rutas)
rutas.origenes(BASE)   # ORIGEN.txt (fuente y licencia) en la carpeta de cada modelo
# modelos FBX de Tripo y de Sketchfab (importar_tripo.py / importar_sketchfab.py; creditos en Modelos/CREDITOS.txt)
F={n:FBX(n) for n in rutas.MODELO if os.path.isdir(BASE+'/'+rutas.carpeta(n)) and any(x.endswith('.fbx') for x in os.listdir(BASE+'/'+rutas.carpeta(n)))}
_cof=BASE+'/'+rutas.carpeta('cofre')+'/cofre_cuerpo.obj'
if os.path.exists(_cof):   # cofre de Sketchfab ya partido en cuerpo y tapa (OBJ, pivote en el centro de la base)
    _V=np.array([list(map(float,l.split()[1:4])) for f_ in (_cof,_cof.replace('cuerpo','tapa')) for l in open(f_) if l.startswith('v ')])
    F['cofre']=FBX.__new__(FBX); F['cofre'].zup=False; F['cofre'].sf=True; F['cofre'].centro=(0,0,0)
    _e=_V.max(0)-_V.min(0); F['cofre'].ext=(_e[0],_e[2],_e[1])
# modelos generados con TRELLIS en la IA local (<carpeta>/<n>.obj, pivote en el centro de la base, Y arriba):
# sustituyen a los de Tripo solo los que quedaban mejor en la sala (comparados con Anuario > Fichas de modelos)
IA_USAR=('cajas','barriles','emblema_casa','estatua_caballero','trono')
def FBX_IA(n):
    p=BASE+f'/{rutas.carpeta(n)}/{n}.obj'
    o=FBX.__new__(FBX); o.guid=re.search(r'guid: (\w+)',open(p+'.meta').read()).group(1); o.root=FBX.R
    o.zup=False; o.sf=True; o.centro=(0,0,0)   # se trata como los de Sketchfab: ya viene en Y arriba y con la base en y=0
    V=np.array([list(map(float,l.split()[1:4])) for l in open(p) if l.startswith('v ')]); e=V.max(0)-V.min(0)
    o.ext=(e[0],e[2],e[1]); return o
for _n in IA_USAR:
    if os.path.exists(BASE+f'/{rutas.carpeta(_n)}/{_n}.obj.meta'): F[_n]=FBX_IA(_n)
SC={n:re.search(r'guid: (\w+)',open(BASE+f'/Scripts/Ambiente/{n}.cs.meta').read()).group(1) for n in ('ParpadeoLuz','AmbienteMagico','TintePorCasa','ZonaNiebla','NieblaPorZonas','FuegoParticulas','SonidoAmbiente','HazPolvo','Escombros','SombrasPorCalidad','AguasVivas','CortinaTerciopelo','MusicaTension')}
# sonidos CC0 (Herramientas/sonidos_cc0.py; .wav los cortos y .ogg los largos): referencia a un AudioClip y lista de clips para los campos de los scripts
AU={os.path.basename(f)[:-9]:re.search(r'guid: (\w+)',open(f).read()).group(1) for f in glob.glob(BASE+'/Audio/*.wav.meta')+glob.glob(BASE+'/Audio/*.ogg.meta')}
CLIP=lambda n: f'{{fileID: 8300000, guid: {AU[n]}, type: 3}}'
CLIPS=lambda pre: '\n'+'\n'.join(f'  - {CLIP(n)}' for n in sorted(AU) if n.startswith(pre))
SI={n:re.search(r'guid: (\w+)',open(BASE+f'/Scripts/Interaccion/{n}.cs.meta').read()).group(1) for n in ('InteraccionJugador','Retrato','Reja','Atril','Cofre','BolaCristal','Emblema','Nota','Sello','Rompible','PaginaAnuario')}
# decals de URP: el script DecalProjector esta en el paquete (guid fijo de URP) y el material de grietas en Materiales/Decals
DECAL='0777d029ed3dffa4692f417d4aba19ca'
MAT_GRIETA='{fileID: 2100000, guid: %s, type: 2}'%re.search(r'guid: (\w+)',open(BASE+'/Materiales/Decals/M_Grieta_Decal.mat.meta').read()).group(1)
FLAMA=lambda v=0.35,vel=3: (SC['ParpadeoLuz'],{'variacion':v,'velocidad':vel})
TORCH=(1.0,0.71,0.38)
# ---------- KIT (pivote: centro de celda en el suelo para suelos/techos; centro del borde para muros, +Z hacia fuera)
class OBJ:
    R=FBX.R
    def __init__(s,name,carpeta='Modelos/Arquitectura'):
        p=BASE+f'/{carpeta}/{name}.obj'
        s.guid=re.search(r'guid: (\w+)',open(p+'.meta').read()).group(1); s.root=FBX.R
O={n:OBJ(n,rutas.carpeta_pieza(n)) for n in ('SM_Suelo_4x4','SM_Techo_4x4','SM_Muro_4m','SM_Muro_Arco_4m','SM_Zocalo_4m','SM_Cornisa_4m','SM_Pilastra','SM_Esquina','SM_Columna','SM_Velo')}
suelo=Prefab(KIT,'KIT_Suelo_4x4'); PI(O['SM_Suelo_4x4'],'Malla',suelo.root); suelo.save()
techo=Prefab(KIT,'KIT_Techo_4x4'); PI(O['SM_Techo_4x4'],'Malla',techo.root); techo.save()
muro=Prefab(KIT,'KIT_Muro_4m'); PI(O['SM_Muro_4m'],'Malla',muro.root); PI(O['SM_Zocalo_4m'],'Zocalo',muro.root); PI(O['SM_Cornisa_4m'],'Cornisa',muro.root); muro.save()
puerta=Prefab(KIT,'KIT_Muro_Puerta_4m'); PI(O['SM_Muro_Arco_4m'],'Malla',puerta.root); PI(O['SM_Cornisa_4m'],'Cornisa',puerta.root); puerta.save()
pil=Prefab(KIT,'KIT_Pilastra'); PI(O['SM_Pilastra'],'Malla',pil.root); pil.save()
esq=Prefab(KIT,'KIT_Esquina'); PI(O['SM_Esquina'],'Malla',esq.root); esq.save()
ant=Prefab(KIT,'KIT_Antorcha')
import piezas as _pz
_ta=f'{BASE}/{rutas.carpeta("antorcha")}/antorcha.obj'
if os.path.exists(_ta+'.meta'):   # antorcha de TRELLIS: la placa contra el muro (z = 0) y la cabeza donde arde el fuego
    _V=modelos_trellis.vertices(_ta); _s=round(0.6/float(_V[:,1].max()),4)
    _pl=_V[:,2]<_V[:,2].min()+0.04; _giro=180 if np.ptp(_V[_pl,1])>np.ptp(_V[_V[:,2]>_V[:,2].max()-0.04,1]) else 0   # la placa es el lado alto y plano
    _sg=-1 if _giro==180 else 1; _cab=_V[_V[:,1]>_V[:,1].max()-0.08].mean(0)
    _zt=-(_V[:,2].max() if _giro==0 else -_V[:,2].min())*_s                        # lleva la placa a z = 0
    _yt=0.24-float(_cab[1])*_s                                                        # cabeza a la altura de siempre
    PI(OBJ('antorcha',rutas.carpeta('antorcha')),'Modelo',ant.root,(0,round(_yt,4),round(_zt,4)),_giro,_s)
    _fz=round(_sg*float(_cab[2])*_s+_zt,3); _fy=0.24+0.03
    for _e in ('.obj','.obj.meta'):
        if os.path.exists(f'{BASE}/{rutas.carpeta("antorcha")}/SM_Antorcha{_e}'): os.remove(f'{BASE}/{rutas.carpeta("antorcha")}/SM_Antorcha{_e}')
else:
    geo.guardar_obj(_pz.antorcha(),f'{BASE}/{rutas.carpeta_pieza("SM_Antorcha")}/SM_Antorcha.obj')
    PI(OBJ('SM_Antorcha',rutas.carpeta_pieza('SM_Antorcha')),'Modelo',ant.root)   # antorcha propia, sin llama de malla
    _fz,_fy=-0.3,0.24
GO('Luz',ant.root,(0,_fy+0.11,_fz),static=False,light=(TORCH,2.5,6),scripts=[FLAMA()])
GO('Fuego',ant.root,(0,_fy,_fz),static=False,scripts=[(SC['FuegoParticulas'],{'tamano':0.6,'frio':0,'chispas':1,'humo':1,'sonido':CLIP('Fuego_Bucle')})])
ant.save()
marco=Prefab(KIT,'KIT_Marco_Retrato'); marco.root.static=False
marco.root.scripts.append((SI['Retrato'],{'shaderLienzo':'{fileID: 4800000, guid: %s, type: 3}'%re.search(r'guid: (\w+)',open(BASE+'/Shaders/LienzoVivo.shader.meta').read()).group(1)},next(ids)))   # E - Ver retrato
# marco tallado de nogal de TRELLIS (variante D, elegida por Ivan): hueco pasante de 0,53 x 0,56 de su tamano con el centro
# a 0,446 de alto; a escala 2,3 el hueco mide 0,86 x 1,29 m y queda centrado en el origen del prefab. El lienzo va dentro
# del marco, a media profundidad, y la cortina (velo.py) a 27 cm del muro.
# marco dorado barroco de Sketchfab (Fancy Picture Frame 02 de mohamedhussien, CC-BY; Ivan, dic. 2026): mide 0,66 x 0,77 con
# un hueco de 0,392 x 0,5 centrado a 0,3855 de alto; a escala 2,58 el hueco mide 1,01 x 1,29 m y queda centrado en el origen
_MS=2.58
PI(OBJ('marco_barroco','Modelos/Decoracion/marco_barroco'),'Marco',marco.root,(0,round(-0.3855*_MS,3),round(-0.045*_MS,3)),180,_MS)
GO('Punto_Retrato',marco.root,(0,0,-0.15),static=False)
geo.guardar_obj(_pz.lienzo(1.04,1.32),f'{BASE}/{rutas.carpeta_pieza("SM_Lienzo")}/SM_Lienzo.obj')
PI(OBJ('SM_Lienzo',rutas.carpeta_pieza('SM_Lienzo')),'Lienzo',marco.root,(0,0,-0.09))   # oleo de relleno; la foto real va en Retrato.imagen
PI(O['SM_Velo'],'Velo',marco.root)   # barra y soportes; la tela es CortinaTerciopelo (dos panos que se recogen)
_MT=re.search(r'guid: (\w+)',open(BASE+'/Materiales/Kit/M_Terciopelo.mat.meta').read()).group(1)
GO('Cortina',marco.root,static=False,scripts=[(SC['CortinaTerciopelo'],{'material':f'{{fileID: 2100000, guid: {_MT}, type: 2}}'})])
marco.save()
nicho=Prefab(KIT,'KIT_Muro_Nicho_4m')
PI(muro,'Muro',nicho.root)
PI(marco,'Marco_Retrato',nicho.root,(0,1.6,0))
PI(ant,'Antorcha_A',nicho.root,(-1.2,2.2,0)); PI(ant,'Antorcha_B',nicho.root,(1.2,2.2,0))
nicho.save()
col=Prefab(KIT,'KIT_Columna'); PI(O['SM_Columna'],'Malla',col.root); col.save()
import salas
reja=Prefab(KIT,'KIT_Reja_3m'); reja.root.static=False
reja.root.scripts.append((SI['Reja'],{'sonidoSubir':CLIP('Reja_Subir'),'sonidoGolpe':CLIP('Reja_Golpe'),'altura':round(3.1*salas.ESCALA,2)},next(ids)))   # E - Abrir reja
# rastrillo de madera con refuerzos de hierro (TRELLIS): mide REJA_W x REJA_H (salas.py) y el pivote en el centro de la base
import salas; _tr=f'{BASE}/{rutas.carpeta("rastrillo")}/rastrillo.obj'; _V=modelos_trellis.vertices(_tr); _s=round(salas.REJA_W/float(np.ptp(_V[:,0])),4)
PI(OBJ('rastrillo',rutas.carpeta('rastrillo')),'Modelo',reja.root,(0,0,0),180,_s)
cube(reja.root,'Colision',(0,salas.REJA_H/2,0),(salas.REJA_W,salas.REJA_H,0.15),'Reja'); reja.save()
atril=Prefab(KIT,'KIT_Atril')
if F['atril'].sf: _s=round(1.25/F['atril'].ext[2],4); PI(F['atril'],'Modelo',atril.root,F['atril'].desplaza(ATRIL_RY,_s),ATRIL_RY,_s)   # atril de Sketchfab a 1,25 m
else: PI(F['atril'],'Modelo',atril.root,(0,0,0),-90,1.2)
atril.root.static=atril.root.static; cube(atril.root,'Colision',(0,0.6,0),(0.6,1.2,0.6),'Madera'); GO('Punto_Retrato_Final',atril.root,(0,1.6,0),static=False)
atril.root.static=False; atril.root.scripts.append((SI['Atril'],{'indice':'{fileID: 11400000, guid: '+re.search(r'guid: (\w+)',open(BASE+'/Datos/IndiceAnuario.asset.meta').read()).group(1)+', type: 2}'},next(ids))); atril.save()   # E - Leer el anuario
# ---------- PIEZAS GENERADAS (brasero, sarcofagos, trono, estatua, velas...) -> KIT_Pieza_*
import importlib, types, props, piezas, salas
for _m in (props, piezas, salas): importlib.reload(_m)
colq=Prefab(KIT,'KIT_Columna_Esquina'); PI(O['SM_Columna'],'Malla',colq.root,scale=0.8); colq.save()
def FBX_PARTE(nombre,zup):
    """Pieza del cofre (cuerpo o tapa): OBJ del de Sketchfab si esta, si no el FBX partido en Blender del de Tripo."""
    o=FBX.__new__(FBX); p=BASE+'/'+rutas.carpeta('cofre')+f'/{nombre}.obj'; zup=False
    o.guid=re.search(r'guid: (\w+)',open(p+'.meta').read()).group(1); o.root=FBX.R; o.zup=zup; return o
TEXG=lambda n: re.search(r'guid: (\w+)',open(BASE+'/Texturas/'+n+'.meta').read()).group(1)
import modelos_trellis; importlib.reload(modelos_trellis)
ctx=types.SimpleNamespace(TR=modelos_trellis,OBJ=OBJ,geo=geo,BASE=BASE,F=F,Prefab=Prefab,KIT=KIT,PI=PI,GO=GO,cube=cube,FLAMA=FLAMA,SC=SC,ids=ids,SI=SI,CLIP=CLIP,FBX_PARTE=FBX_PARTE,TEXG=TEXG)
P=props.crear(ctx)
for _f in ('KIT_Vela_Flotante','KIT_Prop_VelaFlotante'):   # las velas flotantes ya no se usan
    for _e in ('.prefab','.prefab.meta'):
        if os.path.exists(f'{KIT}/{_f}{_e}'): os.remove(f'{KIT}/{_f}{_e}')
PZ={}
import piezas_casas; importlib.reload(piezas_casas)
SIN_USO={'SM_Estatua','SM_Sarcofago','SM_Brasero','SM_Brasero_Frio','SM_Trono'}   # sustituidas por modelos de Tripo/Sketchfab/TRELLIS en props.py
for _f in SIN_USO:
    for _e in ('.prefab','.prefab.meta'):
        if os.path.exists(f'{KIT}/KIT_Pieza_{_f[3:]}{_e}'): os.remove(f'{KIT}/KIT_Pieza_{_f[3:]}{_e}')
for nombre,fn in list(piezas.PIEZAS.items())+list(piezas.RAYOS.items())+list(piezas_casas.PIEZAS_CASAS.items()):
    if nombre in SIN_USO: continue
    malla=fn(); pf=Prefab(KIT,'KIT_Pieza_'+nombre[3:]); sin_col=nombre.startswith(('SM_Llamas','SM_Fuego','SM_Velas','SM_Hongos'))
    # modelo de TRELLIS (modelos_trellis.py) si esta generado; si no, la pieza hecha a mano
    if modelos_trellis.pieza(ctx,nombre,malla,pf,colision=not sin_col) is None:
        geo.guardar_obj(malla,f'{BASE}/{rutas.carpeta_pieza(nombre)}/{nombre}.obj',colisiones=not sin_col)
        o=OBJ(nombre,rutas.carpeta_pieza(nombre)); PI(o,'Malla',pf.root)
    pf.save()
    PZ[nombre[3:].lower()]=pf
# braseros: modelo de Tripo + llamas generadas encima del cuenco
for _k,_frio in (('brasero',0),('brasero_frio',1)):
    _pf,_w,_d,_h=P['brasero']; _b=Prefab(KIT,'KIT_'+_k.title().replace('_',''))
    PI(_pf,'Modelo',_b.root); GO('Fuego',_b.root,(0,round(_h*0.86,3),0),static=False,scripts=[(SC['FuegoParticulas'],{'tamano':1.35,'frio':_frio,'chispas':1,'humo':1-_frio,'sonido':CLIP('Fuego_Bucle')})]); _b.save(); PZ[_k]=_b
_fh=Prefab(KIT,'KIT_Fuego_Hogar'); GO('Fuego',_fh.root,(0,0.05,0),static=False,scripts=[(SC['FuegoParticulas'],{'tamano':1.7,'frio':0,'chispas':1,'humo':1,'sonido':CLIP('Fuego_Bucle')})]); _fh.save(); PZ['fuego_hogar']=_fh
# clave de decorado (salas.py) -> prefab
PREF={'antorcha':ant,'marco':marco,'reja':reja,'atril':atril}
FONDO_KIT={'antorcha':0.0}   # fondo de los prefabs del kit que se apoyan en el muro (la antorcha tiene el pivote en la cara del muro)
PREF.update({k:v for k,v in PZ.items()})
FONDO={}
for n,v in P.items():
    if isinstance(v,tuple): PREF[n]=v[0]; FONDO[n]=v[2]
    else: PREF[n]=v; FONDO[n]=P[n.rsplit('_',1)[0]][2]    # estandarte_casa_<Casa> -> fondo del modelo base
PREF['brasero']=PZ['brasero']   # el brasero de Tripo con sus llamas, no el modelo suelto
# ---------- PROGRESO (Scripts/Juego/Progreso.cs): emblemas, nota del inicio, sello del sarcofago y escombros que rompe el Rayo
for _c in ('Gryffindor','Hufflepuff','Ravenclaw','Slytherin'):
    _e=Prefab(KIT,f'KIT_EmblemaProgreso_{_c}'); _e.root.static=False   # ojo: KIT_Emblema_<Casa> ya es el escudo de pared de props.py
    _e.root.scripts.append((SI['Emblema'],{},next(ids)))            # la casa la saca del nombre del objeto (Emblema_<Casa>)
    PI(PZ[f'emblema_{_c.lower()}'],'Modelo',_e.root); cube(_e.root,'Colision',(0,0.15,0),(0.3,0.32,0.12),'Madera'); _e.save()   # emblema de TRELLIS de su casa (animal y colores) si esta generado; si no, el escudo con gema
    PREF[f'emblema_{_c}']=_e
_n=Prefab(KIT,'KIT_Nota'); _n.root.static=False; _n.root.scripts.append((SI['Nota'],{},next(ids)))
PI(PZ['nota'],'Modelo',_n.root); _n.save(); PREF['nota']=_n
_s=Prefab(KIT,'KIT_Sello'); _s.root.static=False; _s.root.scripts.append((SI['Sello'],{},next(ids)))
cube(_s.root,'Colision',(0,0.03,0),(0.75,0.06,0.75),'Piedra'); _s.save(); PREF['sello']=_s
_r=Prefab(KIT,'KIT_Escombros_Rompibles'); _r.root.static=False; _r.root.scripts.append((SI['Rompible'],{},next(ids)))
PI(PZ['cascotes_b'],'Modelo',_r.root,scale=0.75); cube(_r.root,'Colision',(0,0.45,0),(1.7,0.9,1.6),'Piedra'); _r.save(); PREF['escombros_rompibles']=_r
# ---------- PROGRESO NUEVO (dic. 2026): llaves aladas, jaulas de los emblemas, elfo encadenado y salida de la cripta
SJ={n:re.search(r'guid: (\w+)',open(BASE+f'/Scripts/Juego/{n}.cs.meta').read()).group(1) for n in ('LlaveAlada','JaulaEmblema','ElfoEncadenado','SalidaCripta')}
_GM=lambda n: re.search(r'guid: (\w+)',open(BASE+f'/Materiales/Kit/{n}.mat.meta').read()).group(1)
MAT['HierroKit']=_GM('M_Hierro'); MAT['PiedraOscuraKit']=_GM('M_PiedraOscura')
_HIERRO=f"{{fileID: 2100000, guid: {MAT['HierroKit']}, type: 2}}"
_l=Prefab(KIT,'KIT_Llave_Alada'); _l.root.static=False   # llave de TRELLIS (variante C); LlaveAlada.cs le separa las alas para batirlas
if os.path.exists(BASE+'/Modelos/Decoracion/llave_alada/llave_alada.obj.meta'):
    PI(OBJ('llave_alada','Modelos/Decoracion/llave_alada'),'Modelo',_l.root,(0,-0.2,0),0,0.4)   # 40 cm de ala a ala, centrada en el pivote
_l.root.scripts.append((SJ['LlaveAlada'],{'sonidoCaida':CLIP('Reja_Golpe')},next(ids))); _l.save(); PREF['llave_alada']=_l
_j=Prefab(KIT,'KIT_Jaula'); _j.root.static=False         # modelo de TRELLIS; la cadena y los candados los pone JaulaEmblema.cs
if os.path.exists(BASE+'/Modelos/Mobiliario/jaula/jaula.obj.meta'):
    # jaula de hierro gótica de TRELLIS (opción E que eligió Ivan, dic. 2026): 58 cm de ancho, como la de barrotes de antes
    _tj=f'{BASE}/Modelos/Mobiliario/jaula/jaula.obj'; _Vj=modelos_trellis.vertices(_tj)
    PI(OBJ('jaula','Modelos/Mobiliario/jaula'),'Modelo',_j.root,(0,0,0),0,round(0.58/float(np.ptp(_Vj[:,0])),4))
# cadena (pieza de eslabones) y candados: modelos de TRELLIS que JaulaEmblema.cs instancia (la cadena es una cuerda de Verlet)
_MOD=lambda n: '{fileID: 919132149155446097, guid: %s, type: 3}'%re.search(r'guid: (\w+)',open(BASE+f'/Modelos/Mobiliario/{n}/{n}.obj.meta').read()).group(1)
_j.root.scripts.append((SJ['JaulaEmblema'],{'sonidoCadena':CLIP('Reja_Subir'),'modeloEslabon':_MOD('eslabon'),'modeloCandado':_MOD('candado')},next(ids))); _j.save(); PREF['jaula']=_j
_el=Prefab(KIT,'KIT_Elfo'); _el.root.static=False
_el.root.scripts.append((SJ['ElfoEncadenado'],{'modeloEslabon':_MOD('eslabon'),'sonidoRomper':CLIP('Reja_Golpe'),'sonidoDesaparecer':CLIP('Hechizo_Impacto')},next(ids)))
if os.path.exists(BASE+'/Modelos/Decoracion/elfo/elfo.obj.meta'):
    PI(OBJ('elfo','Modelos/Decoracion/elfo'),'Modelo',_el.root,(0,0,0),180,0.9)   # elfo de TRELLIS (variante D), 90 cm; TRELLIS mira a +Z: girado hacia la sala (-Z)
else: cube(_el.root,'Provisional',(0,0.45,0),(0.35,0.9,0.25),'Madera')
_el.save(); PREF['elfo']=_el
_pg=Prefab(KIT,'KIT_Pagina_Anuario'); _pg.root.static=False   # pagina suelta en un cofre; PaginaAnuario.cs pone de pie el pergamino de la nota
_pg.root.scripts.append((SI['PaginaAnuario'],{'modeloHoja':'{fileID: 919132149155446097, guid: %s, type: 3}'%re.search(r'guid: (\w+)',open(BASE+'/Modelos/Decoracion/nota/nota.obj.meta').read()).group(1)},next(ids)))   # la hoja: el pergamino de la nota; _pg.save(); PREF['pagina']=_pg
_rx=Prefab(KIT,'KIT_Raices_Escaneo'); _rx.root.static=True   # escaneo de Sketchfab (importar_sketchfab.CREDITOS_EXTRA), unidades a metros con 0,06
if os.path.exists(BASE+'/Modelos/Decoracion/raices_escaneo/raices_escaneo.obj.meta'):
    PI(OBJ('raices_escaneo','Modelos/Decoracion/raices_escaneo'),'Modelo',_rx.root,(0,-0.03,0),0,0.06)
_rx.save(); PREF['raices_escaneo']=_rx
_sa=Prefab(KIT,'KIT_Salida_Cripta'); _sa.root.static=False   # frente -Z hacia la camara del anuario; el tunel sigue por +Z
_sa.root.scripts.append((SJ['SalidaCripta'],{'sonidoLosa':CLIP('Reja_Subir')},next(ids)))
_tl=f'{BASE}/Modelos/Mobiliario/losa_salida/losa_salida.obj'
if os.path.exists(_tl+'.meta'):
    # losa de granito tallado de TRELLIS (Ivan, dic. 2026): a 3,1 m de alto; lo que sobra de ancho y fondo queda en el muro y el túnel
    _Vl=modelos_trellis.vertices(_tl); _sl=round(3.1/float(np.ptp(_Vl[:,1])),4)
    _lo=GO('Losa',_sa.root,(0,0,0),static=False)                       # SalidaCripta.cs hunde este objeto
    PI(OBJ('losa_salida','Modelos/Mobiliario/losa_salida'),'Modelo',_lo,(0,0,round(-0.025+float(np.ptp(_Vl[:,2]))*_sl/2,3)),180,_sl)
    cube(_lo,'Colision',(0,1.5,0.15),(2.9,3.1,0.35),'PiedraOscuraKit')   # queda dentro del modelo
else: cube(_sa.root,'Losa',(0,1.5,0.15),(2.9,3.1,0.35),'PiedraOscuraKit')
GO('Luz_Fuera',_sa.root,(0,3.6,8.5),static=False,light=dict(col=(1.0,0.95,0.82),i=9.0,r=14,tipo='punto',ang=50,sombra=False))
_sa.save(); PREF['salida_cripta']=_sa
# ---------- ROCAS, SILLARES Y RAICES para Escombros.cs: un OBJ a detalle completo y otro LOD1 de cada una
import lod; importlib.reload(lod)
ROC=BASE+'/Modelos/Arquitectura/Rocas'
NOMBRES_ESC=[f'SM_Roca_{k:02d}' for k in range(len(salas.ROCAS))]+[f'SM_Sillar_{k:02d}' for k in range(len(salas.SILLARES))]+[f'SM_Raiz_{k:02d}' for k in range(len(salas.RAICES))]
LOD0,LOD1,RAD3=[],[],[]
for k,(nombre,malla) in enumerate(zip(NOMBRES_ESC,salas.CATALOGO)):
    raiz=nombre.startswith('SM_Raiz'); mat='Raiz' if raiz else ('Piedra' if nombre.startswith('SM_Sillar') else 'Roca')
    for sufijo,mm,lista in (('',malla,LOD0),('_LOD1',lod.simplificar(malla,(4,16,2) if raiz else 5),LOD1)):
        mg=geo.M(); mg.insertar(mm,(0,0,0),mat=mat)
        geo.guardar_obj(mg,f'{ROC}/{nombre}{sufijo}.obj',colisiones=False,legible=sufijo=='_LOD1')
        lista.append(OBJ(nombre+sufijo,'Modelos/Arquitectura/Rocas'))
    RAD3.append(float(np.max(np.linalg.norm(malla['v'],axis=1))))
PRIMERA_RAIZ=len(salas.ROCAS)+len(salas.SILLARES)
MAT_INST={'Piedra','Sillar','Boveda','Losa','Ladrillo','PiedraOscura','Roca','Raiz'}   # materiales mat_pbr (Enable GPU Instancing activado)
def q_euler(rx,ry,rz):
    """Cuaternion de Unity para Quaternion.Euler(rx, ry, rz) = qy * qx * qz."""
    def qa(eje,g):
        a=math.radians(g)/2; v=[0,0,0]; v[eje]=math.sin(a); return np.array(v+[math.cos(a)])
    def mul(a,b):
        x1,y1,z1,w1=a; x2,y2,z2,w2=b
        return np.array([w1*x2+x1*w2+y1*z2-z1*y2, w1*y2-x1*z2+y1*w2+z1*x2, w1*z2+x1*y2-y1*x2+z1*w2, w1*w2-x1*x2-y1*y2-z1*z2])
    return mul(mul(qa(1,ry),qa(0,rx)),qa(2,rz))
def escombros(z):
    """Campos de Escombros.cs para las rocas de una zona, agrupadas en montones (rejilla de 3 m en planta y 4 m en alto)."""
    mats=sorted({e['mat'] for e in z.esc}); assert set(mats)<=MAT_INST, f'material sin instancing en escombros: {set(mats)-MAT_INST}'
    celdas={}
    for i,e in enumerate(z.esc):
        x,y,zz=e['pos']; celdas.setdefault((math.floor(x/3),math.floor(zz/3),math.floor(y/4)),[]).append(i)
    mon=[None]*len(z.esc); montones=[]
    for c,ids in celdas.items():
        P=np.array([z.esc[i]['pos'] for i in ids]); R=np.array([RAD3[z.esc[i]['k']]*z.esc[i]['esc'] for i in ids])
        cen=(np.min(P-R[:,None],0)+np.max(P+R[:,None],0))/2; rad=float(np.max(np.linalg.norm(P-cen,axis=1)+R))
        for i in ids: mon[i]=len(montones)
        montones.append((cen,rad))
    v3=lambda p: '{x: %s, y: %s, z: %s}'%tuple(round(float(a),3) for a in p)
    def q4(r): return '{x: %s, y: %s, z: %s, w: %s}'%tuple(round(float(a),6) for a in q_euler(*r))
    NL='\n'
    pied=''.join(f"{NL}  - malla: {e['k']}{NL}    mat: {mats.index(e['mat'])}{NL}    monton: {mon[i]}{NL}    pos: {v3(e['pos'])}"
                 f"{NL}    rot: {q4(e['rot'])}{NL}    esc: {e['esc']}" for i,e in enumerate(z.esc))
    mont=''.join(f"{NL}  - centro: {v3(c)}{NL}    radio: {round(r,3)}" for c,r in montones)
    ref=lambda o: f'{NL}  - {{fileID: 919132149155446097, guid: {o.guid}, type: 3}}'
    return {'lod0':''.join(ref(o) for o in LOD0),'lod1':''.join(ref(o) for o in LOD1),'primeraRaiz':PRIMERA_RAIZ,
            'materiales':''.join(f'{NL}  - {{fileID: 2100000, guid: {geo.MATERIALES_KIT[n]}, type: 2}}' for n in mats),
            'piedras':pied or ' []','montones':mont or ' []'}, len(montones)
# ---------- MODULOS: una malla por sala + decorado + luces (Herramientas/salas.py)
Z=salas.construir()
modulos={}
# reverberacion por sala (AudioReverbPreset): 7 Auditorium, 8 Concerthall, 6 Stoneroom, 9 Cave
REVERB={'Vestibulo':7,'Gryffindor':8,'Hufflepuff':6,'Ravenclaw':8,'Slytherin':9}
GOTEO={'Slytherin':(-4.0,4.5,0.4),'Hufflepuff':(5.0,-4.5,0.22)}   # desplazamiento x, z y volumen del goteo
HECHOS=set()   # OBJ de Salas generados en esta pasada (los demas son de antes y se borran al final)
import json
_aj=os.path.join(HERR,'ajustes_apoyo.json'); AJUSTES=json.load(open(_aj)) if os.path.exists(_aj) else {}
# caras que se pisan entre salas, pasillos y vecinas (esquinas y juntas): la de encima se adelanta unos milimetros
print('caras separadas:',geo.separar_solapes([m_ for z_ in Z.values() for m_ in [z_.m]+[e[1] for e in z_.extra]]))
for zona,z in Z.items():
    mallas=[(f'SM_Sala_{zona}',z.m,True)]+z.extra+([(f'SM_Suciedad_{zona}',z.sucio,False)] if z.sucio.ntris() else [])
    m=Prefab(MOD,f'MOD_{zona}')
    g={k:GO(k,m.root,static=k in ('Arquitectura','Decorado')) for k in ('Arquitectura','Decorado','Luces','Rejas','Niebla','Sonido')}
    # bovedas y suelos sin sombra: una luz bajo la boveda no proyecta su sombra sobre nada visible, y era media sala
    # que cada luz con sombra volvia a dibujar seis veces (Anuario > Abrir Sala apaga Cast Shadows en *_SinSombra)
    separadas=[]
    for nombre,malla,col in mallas:
        if nombre.startswith(('SM_Sala_','SM_Pasillo_')):
            mats=set(malla.groups); sin={'Boveda','Losa'}&mats
            separadas+=[(nombre,malla.filtrar(mats-sin),col),(nombre+'_SinSombra',malla.filtrar(sin),col)]
        else: separadas.append((nombre,malla,col))
    mallas=[x for x in separadas if x[1].ntris()]
    for nombre,malla,col in mallas:
        # las mallas grandes se trocean (rejilla de 6 m): Unity descarta los trozos fuera de camara y de cada sombra de luz
        trozos=malla.partir(6.0) if malla.ntris()>6000 else [malla]
        for k,t in enumerate(trozos):
            nt=f'{nombre}_{k:02d}' if len(trozos)>1 else nombre
            geo.guardar_obj(t,f'{BASE}/Modelos/Arquitectura/Salas/{nt}.obj',colisiones=col); HECHOS.add(nt)
            PI(OBJ(nt,'Modelos/Arquitectura/Salas'),nt[3:],g['Arquitectura'])
    if z.esc:   # derrumbes: rocas, sillares y raices instanciadas (GPU instancing + LOD), ya no van en la malla de la sala
        campos,nmon=escombros(z); GO('Escombros',m.root,static=False,scripts=[(SC['Escombros'],campos)])
    for d in z.deco:
        x,y,zz=d['pos']
        if d['pared']:   # se separa del muro la mitad del fondo del modelo (su frente es -Z local)
            sep=FONDO.get(d['p'],FONDO_KIT.get(d['p'],0))*d['s']/2+(0.17 if d['p'].split('_')[0] in ('estanteria','estante') and d['p'] in FONDO else 0.03); a=math.radians(d['ry'])   # los muebles de pie quedan por delante del zocalo
            x,zz=x-math.sin(a)*sep,zz-math.cos(a)*sep
        # ajuste medido en Unity (Anuario > Comprobar apoyos + pegar_apoyos.py): hueco real hasta el muro, suelo o techo
        clave=f"{zona}/{d['n']}"; a=math.radians(d['ry'])
        if not d['rx']:
            x,zz=x+math.sin(a)*AJUSTES.get(clave+'#pared',0),zz+math.cos(a)*AJUSTES.get(clave+'#pared',0)
        y=y-AJUSTES.get(clave+'#suelo',0)+AJUSTES.get(clave+'#techo',0)
        esc=d['s']   # solo escala uniforme: los modelos no se estiran
        if d['p'] not in PREF: continue   # pieza de Tripo aun no importada
        PI(PREF[d['p']],d['n'],g['Rejas' if d['p']=='reja' else 'Decorado'],(x,y,zz),d['ry'],esc,rx=d['rx'])
    for L in z.luces:
        scr=[(SC['ParpadeoLuz'],{'variacion':L['parpadeo'][0],'velocidad':L['parpadeo'][1]})] if L['parpadeo'] else []
        GO(L['n'],g['Luces'],L['pos'],static=False,rx=L['rx'],ry=L['ry'],
           light=dict(col=L['col'],i=L['i'],r=L['r'],tipo=L['tipo'],ang=L['ang'],sombra=L['sombra']),scripts=scr)
    for k,(cen_,tam_) in enumerate(z.sondas):
        GO(f'Sonda_Reflejos_{k}',g['Luces'],cen_,static=False,sonda=tam_)
        # fondo de la sala: corriente de aire y reverberacion propia (catedral, bodega de piedra, cueva...)
        GO(f'Sonido_Sala_{k}',g['Sonido'],cen_,static=False,scripts=[(SC['SonidoAmbiente'],{'clip':CLIP('Viento_Cripta' if zona=='Slytherin' else 'Viento_Galeria'),
           'volumen':0.22,'radioLleno':round(0.5*min(tam_[0],tam_[2]),2),'radioMaximo':round(0.5*max(tam_[0],tam_[2])+3,2),'reverb':REVERB.get(zona,6)})])
        if zona in GOTEO: GO(f'Sonido_Goteo_{k}',g['Sonido'],(cen_[0]+GOTEO[zona][0],cen_[1],cen_[2]+GOTEO[zona][1]),static=False,scripts=[(SC['SonidoAmbiente'],{'clip':CLIP('Goteo_Bucle'),
           'volumen':GOTEO[zona][2],'radioLleno':2.5,'radioMaximo':12,'reverb':0})])
    # grietas: decals de URP (Materiales/Decals/M_Grieta_Decal, atlas de grietas.py) proyectados contra el muro; la caja va
    # de 10 cm delante del muro (cruza las impostas) a 16 cm dentro; el zocalo sobresale 16 cm y no se pinta
    for k,gr in enumerate(z.grietas):
        GO(f'Grieta_{k}',g['Decorado'],gr['pos'],ry=gr['ry'],static=False,scripts=[(DECAL,{'m_Material':MAT_GRIETA,'m_DrawDistance':30,'m_FadeScale':0.8,
           'm_StartAngleFade':180,'m_EndAngleFade':180,'m_UVScale':'{x: %s, y: 1}'%(1/salas.GRIETAS_DECAL),'m_UVBias':'{x: %s, y: 0}'%(gr['tira']/salas.GRIETAS_DECAL),
           'm_ScaleMode':0,'m_Offset':'{x: 0, y: 0, z: 0.13}','m_Size':'{x: %s, y: %s, z: 0.26}'%(gr['ancho'],gr['alto']),'m_FadeFactor':1,'version':1})])
    for k,hz in enumerate(z.haces):
        GO(f'Haz_Grieta_{k}',g['Luces'],hz['pos'],ry=hz['ry'],rx=14,static=False,scripts=[(SC['HazPolvo'],{'largo':4.5,'ancho':hz['ancho'],'alto':hz['alto']})])
    for k,nb in enumerate(z.niebla):
        c=nb['color']
        GO(f'Zona_Niebla_{k}',g['Niebla'],nb['centro'],static=False,scripts=[(SC['ZonaNiebla'],{
            'tamano':'{x: %s, y: %s, z: %s}'%nb['tam'],'densidad':nb['densidad'],'color':'{r: %s, g: %s, b: %s, a: 1}'%c})])
    m.save(); modulos[zona]=m
    print(zona,'tris',z.m.ntris(),'+pasillo',sum(mm.ntris() for _,mm,_ in z.extra),'escombros',len(z.esc),
          'tris LOD0',sum(len(salas.CATALOGO[e['k']]['f']) for e in z.esc),'montones',nmon if z.esc else 0,'deco',len(z.deco),'luces',len(z.luces))
for _f in glob.glob(BASE+'/Modelos/Arquitectura/Salas/SM_*.obj'):   # mallas de salas de una pasada anterior (antes de trocearlas)
    if os.path.basename(_f)[:-4] not in HECHOS:
        for _e in ('','.meta'):
            if os.path.exists(_f+_e): os.remove(_f+_e)
# ---------- ESCENA
SCENE=BASE+'/Escenas/Sala.unity'
s=open(os.path.join(HERR,'Sala_base.unity.txt')).read()
head,_,_=s.partition('--- !u!1660057539')
head=head.replace('m_LocalPosition: {x: 0, y: 1, z: -10}','m_LocalPosition: {x: 0, y: 1.7, z: -4}',1)
# iluminacion de escena: oscuridad neutra casi negra; solo se ve donde hay fuego
head=re.sub(r'  m_Fog: \d','  m_Fog: 1',head,1)
head=re.sub(r'  m_FogColor: \{[^}]*\}','  m_FogColor: {r: 0.004, g: 0.004, b: 0.004, a: 1}',head,1)
head=re.sub(r'  m_FogMode: \d','  m_FogMode: 3',head,1)
head=re.sub(r'  m_FogDensity: [\d.]+','  m_FogDensity: 0.045',head,1)
head=re.sub(r'  m_AmbientMode: \d','  m_AmbientMode: 3',head,1)
head=re.sub(r'  m_AmbientSkyColor: \{[^}]*\}','  m_AmbientSkyColor: {r: 0.005, g: 0.005, b: 0.005, a: 1}',head,1)
head=re.sub(r'  m_SkyboxMaterial: \{[^}]*\}','  m_SkyboxMaterial: {fileID: 0}',head,1)
# sin reflejo de entorno por defecto: el cubemap horneado de un cielo viejo teñia todo de azul (los reflejos salen de las sondas)
head=re.sub(r'  m_ReflectionIntensity: [\d.]+','  m_ReflectionIntensity: 0',head,1)
# camara: fondo de noche (por las ventanas rotas y la boveda hundida) y plano cercano corto para primera persona
ci=head.index('--- !u!20 &330585545'); cj=head.index('--- !u!',ci+10); cam=head[ci:cj]
cam=re.sub(r'  m_ClearFlags: \d','  m_ClearFlags: 2',cam,1)
cam=re.sub(r'  m_BackGroundColor: \{[^}]*\}','  m_BackGroundColor: {r: 0.003, g: 0.003, b: 0.003, a: 1}',cam,1)
cam=cam.replace('near clip plane: 0.3','near clip plane: 0.05').replace('far clip plane: 1000','far clip plane: 150')
head=head[:ci]+cam+head[cj:]
li=head.index('m_Name: Directional Light'); seg=head[li:li+4000]
seg2=re.sub(r'  m_Intensity: [\d.]+','  m_Intensity: 0',seg,1)   # sin sol/luna global: la luz de luna entra solo por ventanas y huecos (focos)
seg2=re.sub(r'  m_Shadows:\r?\n    m_Type: \d','  m_Shadows:\n    m_Type: 0',seg2,1)
seg2=re.sub(r'  m_Color: \{[^}]*\}','  m_Color: {r: 1, g: 1, b: 1, a: 1}',seg2,1)
head=head[:li]+seg2+head[li+4000:]
amb=GO('Ambiente',static=False,scripts=[(SC['AmbienteMagico'],{'seguir':'{fileID: 330585546}','maxParticulas':300,'volumen':'{x: 14, y: 5, z: 14}','colorPolvo':'{r: 1, g: 0.82, b: 0.55, a: 0.3}','exposicion':0.15,'bloom':1.2,'vineta':0.5,'filtroColor':'{r: 1, g: 1, b: 1, a: 1}'}),
                                        (SC['NieblaPorZonas'],{'seguir':'{fileID: 330585546}','velocidad':1.5}),
                                        (SC['SombrasPorCalidad'],{'cadaSegundos':0.4}),   # cuantas luces: AjustesJuego (calidad de sombras)
                                        (SC['AguasVivas'],{'chapoteo':CLIP('Chapoteo'),'shaderAgua':'{fileID: 4800000, guid: %s, type: 3}'%re.search(r'guid: (\w+)',open(BASE+'/Shaders/Agua.shader.meta').read()).group(1)}),
                                        (SC['MusicaTension'],{'calma':CLIP('Musica_Calma'),'tension':CLIP('Musica_Tension'),'final':CLIP('Musica_Final')})])
ent=GO('Entorno',static=False)
for zona,m in modulos.items(): PI(m,zona,ent)
# ---------- JUGADOR (primera persona): capsula + script, con la camara como hija
SCRIPT_GUID=re.search(r'guid: (\w+)',open(BASE+'/Scripts/Jugador/ControladorPrimeraPersona.cs.meta').read()).group(1)
PG,PT,PC,PS,PI_,PP_,PM_=2100000001,2100000002,2100000003,2100000004,2100000005,2100000006,2100000007
MENU_GUID=re.search(r'guid: (\w+)',open(BASE+'/Scripts/Jugador/MenuPausa.cs.meta').read()).group(1)
# brazo con la varita (modelo TRELLIS de la IA local) y hechizos: Scripts/Magia
BRAZO_GUID=re.search(r'guid: (\w+)',open(BASE+'/Scripts/Magia/BrazoVarita.cs.meta').read()).group(1)
HECH_GUID=re.search(r'guid: (\w+)',open(BASE+'/Scripts/Magia/Hechizos.cs.meta').read()).group(1)
BRAZO_OBJ=re.search(r'guid: (\w+)',open(BASE+'/'+rutas.carpeta('brazo_varita')+'/brazo_varita.obj.meta').read()).group(1)
PB_,PH_=2100000008,2100000009
head=head.replace('m_LocalPosition: {x: 0, y: 1.7, z: -4}','m_LocalPosition: {x: 0, y: 1.65, z: 0}',1)
ci=head.index('--- !u!4 &330585546'); cj=head.index('--- !u!',ci+10)
head=head[:ci]+head[ci:cj].replace('m_Father: {fileID: 0}',f'm_Father: {{fileID: {PT}}}')+head[cj:]
jug=f"""--- !u!1 &{PG}
GameObject:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  serializedVersion: 6
  m_Component:
  - component: {{fileID: {PT}}}
  - component: {{fileID: {PC}}}
  - component: {{fileID: {PS}}}
  - component: {{fileID: {PI_}}}
  - component: {{fileID: {PM_}}}
  - component: {{fileID: {PB_}}}
  - component: {{fileID: {PH_}}}
  m_Layer: 0
  m_Name: Jugador
  m_TagString: Player
  m_Icon: {{fileID: 0}}
  m_NavMeshLayer: 0
  m_StaticEditorFlags: 0
  m_IsActive: 1
--- !u!4 &{PT}
Transform:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {PG}}}
  serializedVersion: 2
  m_LocalRotation: {{x: 0, y: 0, z: 0, w: 1}}
  m_LocalPosition: {{x: 0, y: 0.05, z: {round(-7.5*salas.ESCALA,3)}}}
  m_LocalScale: {{x: 1, y: 1, z: 1}}
  m_ConstrainProportionsScale: 0
  m_Children:
  - {{fileID: 330585546}}
  m_Father: {{fileID: 0}}
  m_LocalEulerAnglesHint: {{x: 0, y: 0, z: 0}}
--- !u!143 &{PC}
CharacterController:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {PG}}}
  m_Material: {{fileID: 0}}
  m_IncludeLayers:
    serializedVersion: 2
    m_Bits: 0
  m_ExcludeLayers:
    serializedVersion: 2
    m_Bits: 0
  m_LayerOverridePriority: 0
  m_ProvidesContacts: 0
  m_Enabled: 1
  serializedVersion: 3
  m_Height: 1.8
  m_Radius: 0.35
  m_SlopeLimit: 45
  m_StepOffset: 0.3
  m_SkinWidth: 0.05
  m_MinMoveDistance: 0.001
  m_Center: {{x: 0, y: 0.9, z: 0}}
--- !u!114 &{PS}
MonoBehaviour:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {PG}}}
  m_Enabled: 1
  m_EditorHideFlags: 0
  m_Script: {{fileID: 11500000, guid: {SCRIPT_GUID}, type: 3}}
  m_Name:
  m_EditorClassIdentifier:
  camara: {{fileID: 330585546}}
  velocidadAndar: 2.5
  velocidadCorrer: 4.5
  gravedad: -15
  sensibilidadRaton: 0.12
  limiteVertical: 80
  alturaSalto: 1
  margenSalto: 0.12
--- !u!114 &{PI_}
MonoBehaviour:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {PG}}}
  m_Enabled: 1
  m_EditorHideFlags: 0
  m_Script: {{fileID: 11500000, guid: {SI['InteraccionJugador']}, type: 3}}
  m_Name:
  m_EditorClassIdentifier:
  alcance: 3
--- !u!114 &{PM_}
MonoBehaviour:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {PG}}}
  m_Enabled: 1
  m_EditorHideFlags: 0
  m_Script: {{fileID: 11500000, guid: {MENU_GUID}, type: 3}}
  m_Name:
  m_EditorClassIdentifier:
--- !u!114 &{PB_}
MonoBehaviour:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {PG}}}
  m_Enabled: 1
  m_EditorHideFlags: 0
  m_Script: {{fileID: 11500000, guid: {BRAZO_GUID}, type: 3}}
  m_Name:
  m_EditorClassIdentifier:
  modelo: {{fileID: {FBX.R.go}, guid: {BRAZO_OBJ}, type: 3}}
--- !u!114 &{PH_}
MonoBehaviour:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {PG}}}
  m_Enabled: 1
  m_EditorHideFlags: 0
  m_Script: {{fileID: 11500000, guid: {HECH_GUID}, type: 3}}
  m_Name:
  m_EditorClassIdentifier:
  sonidoRayo: {CLIP('Hechizo_Rayo')}
  sonidoImpacto: {CLIP('Hechizo_Impacto')}
  sonidoLumos: {CLIP('Hechizo_Lumos')}
  sonidoApagar: {CLIP('Hechizo_Apagar')}
  sonidoAbrir: {CLIP('Hechizo_Abrir')}
  sonidoCambio: {CLIP('Hechizo_Cambio')}
"""
body=emit_tree(ent)+emit_tree(amb)+jug
roots=['410087041','832575519',str(ent.tr),str(amb.tr),str(PT)]
open(SCENE,'w').write(head+body+'--- !u!1660057539 &9223372036854775807\nSceneRoots:\n  m_ObjectHideFlags: 0\n  m_Roots:\n'+''.join(f'  - {{fileID: {x}}}\n' for x in roots))
print('ok')
