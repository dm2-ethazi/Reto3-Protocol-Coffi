import numpy as np, math, os
from PIL import Image
exec(open('tex.py').read().split('# ---- PIEDRA')[0])  # fnoise, normal_from_h, save, N
# ---- textura terciopelo (periodo 0.5 m)
yy,xx=np.mgrid[0:N,0:N].astype(float)
st=fnoise(N,1.3,41); fine=fnoise(N,0.6,42)
# vetas verticales: ruido que varia sobre todo en x
colnoise=np.repeat(fnoise(N,1.5,43).mean(axis=0,keepdims=True),N,axis=0)
h=0.5*colnoise+0.15*st+0.05*fine
base=np.array([0.36,0.04,0.06])
alb=base*(0.75+0.25*np.clip(colnoise*0.5+0.5,0,1)[...,None]+0.06*fine[...,None])
save('T_Terciopelo',alb,h,2.0,0.25+0*h)
# ---- malla de la cortina (coordenadas Unity, pivote = raiz de KIT_Marco_Retrato; muro en z=0, sala hacia -Z)
# a la medida del marco tallado de TRELLIS (modular.py: 1,62 x 2,28 m y 22 cm de fondo): la tela cae a 27 cm del muro
W=0.87; TOP=1.3; BOT=-1.08; ZF=-0.27; A=0.035; NX=64; NY=12
def zf(x,y): 
    k=(y-BOT)/(TOP-BOT)          # pliegues algo mas marcados abajo
    return ZF + A*(1.3-0.5*k)*math.sin(2*math.pi*(x+W)/0.19) + 0.015*math.sin(2*math.pi*(x+W)/0.53+1)
def yb(x): return BOT-0.025*math.sin(2*math.pi*(x+W)/0.19+0.6)-0.01*math.sin(7*x)
V=[];UV=[];NR=[];F=[]
def add(p,uv,n): V.append(p);UV.append(uv);NR.append(n);return len(V)
grid={}
for i in range(NX+1):
    x=-W+2*W*i/NX
    for j in range(NY+1):
        k=j/NY; y=yb(x)*(1-k)+TOP*k; z=zf(x,y)
        grid[i,j]=(x,y,z)
def nrm(i,j):
    x,y,z=grid[i,j]; e=1e-3
    dzdx=(zf(x+e,y)-zf(x-e,y))/(2*e)
    n=np.array([dzdx,0,-1.0]); return n/np.linalg.norm(n)
idx={}
for (i,j),p in grid.items(): idx[i,j]=add(p,(p[0]/0.5,p[1]/0.5),nrm(i,j))
for i in range(NX):
    for j in range(NY):
        # horario visto desde -Z: BL, TL, TR, BR
        F.append([idx[i,j],idx[i,j+1],idx[i+1,j+1],idx[i+1,j]])
# laterales (vuelta de la tela hasta el muro)
for side in (-1,1):
    i=0 if side<0 else NX
    for j in range(NY):
        x,y0,z0=grid[i,j]; _,y1,z1=grid[i,j+1]
        n=np.array([side,0,0.0])
        if side>0: q=[(x,y0,z0),(x,y1,z1),(x,y1,0),(x,y0,0)]
        else: q=[(x,y0,0),(x,y1,0),(x,y1,z1),(x,y0,z0)]
        F.append([add(np.array(p),(p[2]/0.5,p[1]/0.5),n) for p in q])
# bajo de la tela (cara inferior del dobladillo hacia el muro)
for i in range(NX):
    a=grid[i,0]; b=grid[i+1,0]; n=np.array([0,-1.0,0])
    q=[(a[0],a[1],0),(a[0],a[1],a[2]),(b[0],b[1],b[2]),(b[0],b[1],0)]
    F.append([add(np.array(p),(p[0]/0.5,p[2]/0.5),n) for p in q])
def write(path,V,UV,NR,groups):
    name=os.path.basename(path)[:-4]
    with open(path,'w') as o:
        o.write(f'# {name} - generado\nmtllib Kit.mtl\n')
        for p in V: o.write(f'v {-p[0]:.5f} {p[1]:.5f} {p[2]:.5f}\n')
        for t in UV: o.write(f'vt {t[0]:.5f} {t[1]:.5f}\n')
        for n in NR: o.write(f'vn {-n[0]:.5f} {n[1]:.5f} {n[2]:.5f}\n')
        o.write(f'g {name}\n')
        for mat,faces in groups:
            o.write(f'usemtl {mat}\n')
            for f in faces:
                f=f[::-1]
                for k in range(1,len(f)-1): o.write('f '+' '.join(f'{q}/{q}/{q}' for q in (f[0],f[k],f[k+1]))+'\n')
# barra de madera con soportes, usando la clase M del kit
src=open('mesh.py').read(); exec(src.split('H=4.0; T=0.5')[0])
m=M()
m.box((-W-0.1,TOP-0.01,ZF-0.06),(W+0.1,TOP+0.06,ZF),'Madera')
for x in (-W-0.04,W+0.04): m.box((x-0.03,TOP-0.01,ZF-0.04),(x+0.03,TOP+0.05,0),'Madera',skip=('+z',))
m.box((-W-0.02,TOP+0.06,ZF-0.04),(W+0.02,TOP+0.1,0),'Madera',skip=('+z',))   # tapa superior: cierra por arriba
# desde dic. 2026 la tela es CortinaTerciopelo.cs (dos panos que se recogen con pliegues de verdad): el OBJ lleva
# solo la barra y sus soportes. TELA_EN_OBJ=True vuelve a meter la cortina vieja de un pano.
TELA_EN_OBJ=False
if TELA_EN_OBJ:
    off=len(V); V2=V+m.v; UV2=UV+m.vt; NR2=NR+m.vn
    groups=[('Terciopelo',F)]+[(k,[[i+off for i in f] for f in fs]) for k,fs in m.groups.items()]
else:
    V2,UV2,NR2=m.v,m.vt,m.vn; groups=list(m.groups.items())
os.makedirs('obj',exist_ok=True); write('obj/SM_Velo.obj',V2,UV2,NR2,groups)
import shutil; shutil.copy('obj/SM_Velo.obj','../Assets/_Anuario/Modelos/Decoracion/retrato/SM_Velo.obj')
# comprobacion de orientacion
bad=0
for mat,fs in groups:
    for f in fs:
        a,b,c=[np.array(V2[i-1]) for i in f[:3]]; n=np.cross(b-a,c-a)
        if np.dot(n,NR2[f[0]-1])<=0: bad+=1
print('caras',sum(len(f) for _,f in groups),'mal orientadas',bad)
