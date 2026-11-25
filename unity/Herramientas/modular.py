import os, uuid, itertools, math, re, glob
BASE=os.path.expanduser('~/mnt/Reto3-Protocol-Coffi/unity/Assets/_Anuario')
KIT=BASE+'/Prefabs/Kit'; MOD=BASE+'/Prefabs/Modulos'
os.makedirs(KIT,exist_ok=True); os.makedirs(MOD,exist_ok=True)
MAT={}
for f in glob.glob(BASE+'/Materiales/Blockout/*.mat.meta'):
    n=os.path.basename(f).split('_',1)[1].split('.')[0]
    MAT[n]=re.search(r'guid: (\w+)',open(f).read()).group(1)
H=4.0; T=0.5
ids=itertools.count(2000000001,11)
HDR="%YAML 1.1\n%TAG !u! tag:unity3d.com,2011:\n"
def q(ry):
    a=math.radians(ry)/2; return (0,round(math.sin(a),6),0,round(math.cos(a),6))
class GO:
    def __init__(s,name,parent=None,pos=(0,0,0),scale=(1,1,1),mat=None,ry=0,static=True,light=None,scripts=()):
        s.light=light;s.lt=next(ids) if light else None
        s.scripts=[(g,f,next(ids)) for g,f in scripts]
        s.name=name;s.parent=parent;s.pos=tuple(round(v,3) for v in pos);s.scale=scale;s.mat=mat;s.ry=ry;s.static=static
        s.go=next(ids);s.tr=next(ids);s.children=[]
        if mat: s.mf,s.mr,s.bc=next(ids),next(ids),next(ids)
        if parent: parent.children.append(s)
class PI:
    def __init__(s,src,name,parent,pos=(0,0,0),ry=0,scale=1):
        s.src=src;s.name=name;s.parent=parent;s.pos=tuple(round(v,3) for v in pos);s.ry=ry;s.scale=scale
        s.pi=next(ids);s.tr=next(ids)
        if parent: parent.children.append(s)
def walk(n):
    yield n
    for c in getattr(n,'children',[]): yield from walk(c)
def emitGO(s,fatherTr):
    comps=[s.tr]+([s.mf,s.mr,s.bc] if s.mat else [])+([s.lt] if s.light else [])+[c for _,_,c in s.scripts]
    x,y,z,w=q(s.ry)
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
    o+=f"  m_Father: {{fileID: {fatherTr}}}\n  m_LocalEulerAnglesHint: {{x: 0, y: {s.ry}, z: 0}}\n"
    if s.light:
        c,inten,rng=s.light
        o+=f"""--- !u!108 &{s.lt}
Light:
  m_ObjectHideFlags: 0
  m_CorrespondingSourceObject: {{fileID: 0}}
  m_PrefabInstance: {{fileID: 0}}
  m_PrefabAsset: {{fileID: 0}}
  m_GameObject: {{fileID: {s.go}}}
  m_Enabled: 1
  serializedVersion: 11
  m_Type: 2
  m_Color: {{r: {c[0]:.4f}, g: {c[1]:.4f}, b: {c[2]:.4f}, a: 1}}
  m_Intensity: {inten}
  m_Range: {rng}
  m_SpotAngle: 30
  m_InnerSpotAngle: 21.8
  m_CookieSize: 10
  m_Shadows:
    m_Type: 0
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
    x,y,z,w=q(s.ry); ex=0
    if isinstance(s.src,FBX) and s.src.zup:  # Tripo FBX es Z-up -> -90 X; s.ry = giro extra por modelo (antorcha -90 para pegar la placa al muro)
        a=math.radians(s.ry)/2; c,sn=math.cos(a),math.sin(a); r=math.sqrt(.5)
        x,y,z,w=round(-r*c,6),round(r*sn,6),round(r*sn,6),round(r*c,6); ex=-90
    mods=[(rt,'m_LocalPosition.x',s.pos[0]),(rt,'m_LocalPosition.y',s.pos[1]),(rt,'m_LocalPosition.z',s.pos[2]),
          (rt,'m_LocalRotation.w',w),(rt,'m_LocalRotation.x',x),(rt,'m_LocalRotation.y',y),(rt,'m_LocalRotation.z',z),
          (rt,'m_LocalEulerAnglesHint.x',ex),(rt,'m_LocalEulerAnglesHint.y',s.ry),(rt,'m_LocalEulerAnglesHint.z',0),(rg,'m_Name',s.name)]
    if s.scale!=1: mods+=[(rt,'m_LocalScale.x',s.scale),(rt,'m_LocalScale.y',s.scale),(rt,'m_LocalScale.z',s.scale)]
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
        p=BASE+f'/Modelos/Tripo/{name}/'; f=[x for x in os.listdir(p) if x.endswith('.fbx')][0]
        s.guid=re.search(r'guid: (\w+)',open(p+f+'.meta').read()).group(1); s.root=FBX.R
        import fbxbounds; b=fbxbounds.read(p+f); v=[x for a in b['verts'] for x in a]
        mn=[min(v[k::3]) for k in range(3)]; mx=[max(v[k::3]) for k in range(3)]
        e=[mx[k]-mn[k] for k in range(3)]
        s.zup=e[2]>0 and abs(mn[2])<1e-3 and abs(mn[1])>1e-3   # Tripo HD: base en z=0 ; P1: base en y=0
        s.ext=(e[0],e[1],e[2]) if s.zup else (e[0],e[2],e[1])   # (ancho x, fondo, alto) en el marco del modelo
sys_path=os.path.dirname(os.path.abspath(__file__))
import sys; sys.path.insert(0,sys_path)
F={n:FBX(n) for n in os.listdir(BASE+'/Modelos/Tripo') if os.path.isdir(BASE+'/Modelos/Tripo/'+n)}
SC={n:re.search(r'guid: (\w+)',open(BASE+f'/Scripts/Ambiente/{n}.cs.meta').read()).group(1) for n in ('ParpadeoLuz','VelaFlotante','AmbienteMagico','TintePorCasa')}
FLAMA=lambda v=0.35,vel=3: (SC['ParpadeoLuz'],{'variacion':v,'velocidad':vel})
TORCH=(1.0,0.71,0.38)
# ---------- KIT (pivote: centro de celda en el suelo para suelos/techos; centro del borde para muros, +Z hacia fuera)
class OBJ:
    R=FBX.R
    def __init__(s,name):
        p=BASE+f'/Modelos/Kit/{name}.obj'
        s.guid=re.search(r'guid: (\w+)',open(p+'.meta').read()).group(1); s.root=FBX.R
O={n:OBJ(n) for n in ('SM_Suelo_4x4','SM_Techo_4x4','SM_Muro_4m','SM_Muro_Arco_4m','SM_Zocalo_4m','SM_Cornisa_4m','SM_Pilastra','SM_Esquina','SM_Columna','SM_Velo')}
suelo=Prefab(KIT,'KIT_Suelo_4x4'); PI(O['SM_Suelo_4x4'],'Malla',suelo.root); suelo.save()
techo=Prefab(KIT,'KIT_Techo_4x4'); PI(O['SM_Techo_4x4'],'Malla',techo.root); techo.save()
muro=Prefab(KIT,'KIT_Muro_4m'); PI(O['SM_Muro_4m'],'Malla',muro.root); PI(O['SM_Zocalo_4m'],'Zocalo',muro.root); PI(O['SM_Cornisa_4m'],'Cornisa',muro.root); muro.save()
puerta=Prefab(KIT,'KIT_Muro_Puerta_4m'); PI(O['SM_Muro_Arco_4m'],'Malla',puerta.root); PI(O['SM_Cornisa_4m'],'Cornisa',puerta.root); puerta.save()
pil=Prefab(KIT,'KIT_Pilastra'); PI(O['SM_Pilastra'],'Malla',pil.root); pil.save()
esq=Prefab(KIT,'KIT_Esquina'); PI(O['SM_Esquina'],'Malla',esq.root); esq.save()
ant=Prefab(KIT,'KIT_Antorcha')
PI(F['antorcha_pared'],'Modelo',ant.root,(0,-0.3,0),-90,0.6)
GO('Luz',ant.root,(0,0.35,-0.3),static=False,light=(TORCH,2.5,6),scripts=[FLAMA()])
ant.save()
marco=Prefab(KIT,'KIT_Marco_Retrato')
PI(F['marco_retrato'],'Marco',marco.root,(0,-0.7,-0.1),0,1.4)
GO('Punto_Retrato',marco.root,(0,0,-0.05),static=False)
PI(O['SM_Velo'],'Velo',marco.root)
marco.save()
nicho=Prefab(KIT,'KIT_Muro_Nicho_4m')
PI(muro,'Muro',nicho.root)
PI(marco,'Marco_Retrato',nicho.root,(0,1.6,0))
PI(ant,'Antorcha_A',nicho.root,(-1.2,2.2,0)); PI(ant,'Antorcha_B',nicho.root,(1.2,2.2,0))
nicho.save()
col=Prefab(KIT,'KIT_Columna'); PI(O['SM_Columna'],'Malla',col.root); col.save()
reja=Prefab(KIT,'KIT_Reja_3m')
_w,_d,_h=F['reja_ala'].ext; _s=3.05/_w
PI(F['reja_ala'],'Modelo',reja.root,(0,0,0),0,round(_s,4)); cube(reja.root,'Colision',(0,1.75,0),(3,3.5,0.15),'Reja'); reja.save()
atril=Prefab(KIT,'KIT_Atril'); PI(F['atril'],'Modelo',atril.root,(0,0,0),-90,1.2); cube(atril.root,'Colision',(0,0.6,0),(0.6,1.2,0.6),'Madera'); GO('Punto_Retrato_Final',atril.root,(0,1.6,0),static=False); atril.save()
# ---------- MODULOS (uno por zona, generados desde Herramientas/plano.py)
import sys; sys.path.insert(0,os.path.expanduser('~/mnt/Reto3-Protocol-Coffi/unity/Herramientas'))
import importlib, plano; importlib.reload(plano)
colq=Prefab(KIT,'KIT_Columna_Esquina'); PI(O['SM_Columna'],'Malla',colq.root,scale=0.8); colq.save()
PIEZA={'suelo':suelo,'techo':techo,'muro':muro,'nicho':nicho,'arco':puerta,'pilastra':pil,'esquina':esq,'columna_esq':colq,'columna':col,'reja':reja}
GRUPO={'suelo':'Suelo','techo':'Techo','muro':'Muros','nicho':'Muros','arco':'Muros','pilastra':'Muros','esquina':'Muros','columna_esq':'Muros','columna':'Decorado','reja':'Rejas'}
import types, props; importlib.reload(props)
ctx=types.SimpleNamespace(F=F,Prefab=Prefab,KIT=KIT,PI=PI,GO=GO,cube=cube,FLAMA=FLAMA,SC=SC,ids=ids)
P=props.crear(ctx)
modulos={}
for zona,items in plano.colocar().items():
    m=Prefab(MOD,f'MOD_{zona}')
    g={k:GO(k,m.root) for k in ('Suelo','Techo','Muros','Decorado','Rejas')}
    nmuro=0; antorchas=set()
    for k,n,pos,ry in sorted(items,key=lambda it:it[1]):
        PI(PIEZA[k],n,g[GRUPO[k]],pos,ry)
        if k=='muro':
            nmuro+=1
            if zona=='Vestibulo' or nmuro%2==0:
                PI(ant,'Antorcha_'+n[5:],g['Decorado'],(pos[0],2.2,pos[2]),ry); antorchas.add(n)
    props.decorar(ctx,P,zona,items,g,antorchas,plano.ZONAS[zona])
    if zona=='Vestibulo':
        for x,z in ((4,4),(-4,4),(4,-4),(-4,-4)): PI(col,f'Columna_{x}_{z}',g['Decorado'],(x,0,z))
        PI(atril,'Atril',g['Decorado'],(0,0,0))
        _,_,_,hc=P['candelabro']; PI(P['candelabro'][0],'Candelabro_Central',g['Decorado'],(0,round(3.75-hc,3),0))
    m.save(); modulos[zona]=m
# ---------- ESCENA
SCENE=BASE+'/Escenas/Sala.unity'
s=open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'Sala_base.unity.txt')).read()
head,_,_=s.partition('--- !u!1660057539')
head=head.replace('m_LocalPosition: {x: 0, y: 1, z: -10}','m_LocalPosition: {x: 0, y: 1.7, z: -4}',1)
# iluminacion de escena: niebla azul noche, ambiente plano oscuro, luz direccional como luna tenue
head=re.sub(r'  m_Fog: \d','  m_Fog: 1',head,1)
head=re.sub(r'  m_FogColor: \{[^}]*\}','  m_FogColor: {r: 0.05, g: 0.075, b: 0.11, a: 1}',head,1)
head=re.sub(r'  m_FogMode: \d','  m_FogMode: 3',head,1)
head=re.sub(r'  m_FogDensity: [\d.]+','  m_FogDensity: 0.045',head,1)
head=re.sub(r'  m_AmbientMode: \d','  m_AmbientMode: 3',head,1)
head=re.sub(r'  m_AmbientSkyColor: \{[^}]*\}','  m_AmbientSkyColor: {r: 0.075, g: 0.085, b: 0.13, a: 1}',head,1)
li=head.index('m_Name: Directional Light'); seg=head[li:li+4000]
seg2=re.sub(r'  m_Intensity: [\d.]+','  m_Intensity: 0.15',seg,1)
seg2=re.sub(r'  m_Color: \{[^}]*\}','  m_Color: {r: 0.55, g: 0.62, b: 0.85, a: 1}',seg2,1)
head=head[:li]+seg2+head[li+4000:]
amb=GO('Ambiente',static=False,scripts=[(SC['AmbienteMagico'],{'seguir':'{fileID: 330585546}','maxParticulas':350,'volumen':'{x: 14, y: 4, z: 14}','colorPolvo':'{r: 1, g: 0.86, b: 0.55, a: 0.55}','exposicion':0.8,'bloom':1.0,'vineta':0.3,'filtroColor':'{r: 0.9, g: 0.93, b: 1, a: 1}'})])
ent=GO('Entorno',static=False)
for zona,m in modulos.items(): PI(m,zona,ent)
# ---------- JUGADOR (primera persona): capsula + script, con la camara como hija
SCRIPT_GUID=re.search(r'guid: (\w+)',open(BASE+'/Scripts/Jugador/ControladorPrimeraPersona.cs.meta').read()).group(1)
PG,PT,PC,PS=2100000001,2100000002,2100000003,2100000004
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
  m_LocalPosition: {{x: 0, y: 0.05, z: -4}}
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
"""
body=emit_tree(ent)+emit_tree(amb)+jug
roots=['410087041','832575519',str(ent.tr),str(amb.tr),str(PT)]
open(SCENE,'w').write(head+body+'--- !u!1660057539 &9223372036854775807\nSceneRoots:\n  m_ObjectHideFlags: 0\n  m_Roots:\n'+''.join(f'  - {{fileID: {x}}}\n' for x in roots))
print('ok')
