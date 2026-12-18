import numpy as np, math, os
P=2.0  # periodo textura en metros
class M:
    def __init__(s): s.v=[];s.vt=[];s.vn=[];s.f=[];s.groups={}
    def tri_fan(s,pts,n,mat):
        # pts en orden horario visto desde fuera (convencion Unity); uv proyectado segun normal
        n=np.array(n,float); idx=[]
        for p in pts:
            p=np.array(p,float)
            if abs(n[1])>0.5: uv=(p[0]/P, p[2]/P*(1 if n[1]>0 else -1))
            elif abs(n[0])>0.5: uv=(p[2]/P*np.sign(n[0]), p[1]/P)
            else: uv=(p[0]/P*(-np.sign(n[2])), p[1]/P)
            s.v.append(p); s.vt.append(uv); s.vn.append(n); idx.append(len(s.v))
        s.groups.setdefault(mat,[]).append(idx)
    def quad(s,a,b,c,d,mat):
        a,b,c,d=map(np.array,(a,b,c,d)); n=np.cross(b-a,c-a); n=n/np.linalg.norm(n)
        s.tri_fan([a,b,c,d],n,mat)
    def box(s,mn,mx,mat,skip=()):
        x0,y0,z0=mn;x1,y1,z1=mx
        F={'-z':[(x0,y0,z0),(x0,y1,z0),(x1,y1,z0),(x1,y0,z0)],
           '+z':[(x1,y0,z1),(x1,y1,z1),(x0,y1,z1),(x0,y0,z1)],
           '-x':[(x0,y0,z1),(x0,y1,z1),(x0,y1,z0),(x0,y0,z0)],
           '+x':[(x1,y0,z0),(x1,y1,z0),(x1,y1,z1),(x1,y0,z1)],
           '+y':[(x0,y1,z0),(x0,y1,z1),(x1,y1,z1),(x1,y1,z0)],
           '-y':[(x0,y0,z1),(x0,y0,z0),(x1,y0,z0),(x1,y0,z1)]}
        for k,q in F.items():
            if k not in skip: s.quad(*q,mat)
    def save(s,path):
        name=os.path.basename(path)[:-4]
        with open(path,'w') as o:
            o.write(f'# {name} - generado, unidades en metros, pivote en el suelo\n')
            for p in s.v: o.write(f'v {-p[0]:.5f} {p[1]:.5f} {p[2]:.5f}\n')
            for t in s.vt: o.write(f'vt {t[0]:.5f} {t[1]:.5f}\n')
            for n in s.vn: o.write(f'vn {-n[0]:.5f} {n[1]:.5f} {n[2]:.5f}\n')
            o.write(f'g {name}\n')
            for mat,faces in s.groups.items():
                o.write(f'usemtl {mat}\n')
                for f in faces:
                    f=f[::-1]
                    for i in range(1,len(f)-1):
                        o.write('f '+' '.join(f'{k}/{k}/{k}' for k in (f[0],f[i],f[i+1]))+'\n')
H=4.0; T=0.5
out='obj'; os.makedirs(out,exist_ok=True)
# --- muro liso: cara interior en z=0, grosor hacia +Z
m=M(); m.box((-2,0,0),(2,H,T),'Piedra'); m.save(f'{out}/SM_Muro_4m.obj')
# --- muro con arco de medio punto: hueco 3 m, arranque 2.0, clave 3.5
m=M(); R=1.5; YS=2.0; NSEG=16
xs=[-R+2*R*i/NSEG for i in range(NSEG+1)]
def ay(x): return YS+math.sqrt(max(R*R-x*x,0))
for z,front in ((0,True),(T,False)):
    # jambas
    for xa,xb in ((-2,-R),(R,2)):
        if front: m.quad((xa,0,z),(xa,H,z),(xb,H,z),(xb,0,z),'Piedra')
        else: m.quad((xb,0,z),(xb,H,z),(xa,H,z),(xa,0,z),'Piedra')
    # timpano sobre el arco
    for xa,xb in zip(xs[:-1],xs[1:]):
        if front: m.tri_fan([(xa,ay(xa),z),(xa,H,z),(xb,H,z),(xb,ay(xb),z)],(0,0,-1),'Piedra')
        else: m.tri_fan([(xb,ay(xb),z),(xb,H,z),(xa,H,z),(xa,ay(xa),z)],(0,0,1),'Piedra')
# intrados: jambas interiores + rosca del arco (normales hacia el hueco)
m.quad((-R,0,0),(-R,YS,0),(-R,YS,T),(-R,0,T),'Piedra')
m.quad((R,0,T),(R,YS,T),(R,YS,0),(R,0,0),'Piedra')
for xa,xb in zip(xs[:-1],xs[1:]):
    a=(xa,ay(xa)); b=(xb,ay(xb))
    m.quad((xa,a[1],T),(xa,a[1],0),(xb,b[1],0),(xb,b[1],T),'Piedra')
m.box((-2,0,0),(2,H,T),'Piedra',skip=('-z','+z','-y'))
m.save(f'{out}/SM_Muro_Arco_4m.obj')
# --- suelo 4x4 (cara superior en y=0)
m=M(); m.box((-2,-0.2,-2),(2,0,2),'Losa'); m.save(f'{out}/SM_Suelo_4x4.obj')
# --- techo 4x4 de madera con viga central
m=M(); m.box((-2,H,-2),(2,H+0.2,2),'Madera')
m.box((-2,H-0.35,-0.15),(2,H,0.15),'Madera',skip=('+y',))
m.save(f'{out}/SM_Techo_4x4.obj')
# --- zocalo y cornisa 4 m (sobresalen hacia la sala, -Z)
m=M(); m.box((-2,0,-0.12),(2,0.3,0),'Piedra',skip=('+z','-y')); m.box((-2,0.3,-0.06),(2,0.36,0),'Piedra',skip=('+z','-y')); m.save(f'{out}/SM_Zocalo_4m.obj')
m=M(); m.box((-2,H-0.3,-0.08),(2,H-0.18,0),'Piedra',skip=('+z',)); m.box((-2,H-0.18,-0.2),(2,H,0),'Piedra',skip=('+z','+y')); m.save(f'{out}/SM_Cornisa_4m.obj')
# --- pilastra (va en las juntas de muro, sobresale 0.25)
m=M()
m.box((-0.35,0,-0.3),(0.35,0.5,0),'Piedra',skip=('+z','-y'))      # basa
m.box((-0.28,0.5,-0.22),(0.28,H-0.45,0),'Piedra',skip=('+z','-y'))  # fuste
m.box((-0.38,H-0.45,-0.32),(0.38,H-0.2,0),'Piedra',skip=('+z',))  # capitel
m.save(f'{out}/SM_Pilastra.obj')
# --- esquina interior (pilastra en angulo de 90 grados)
m=M(); m.box((-0.4,0,-0.4),(0,H,0),'Piedra',skip=('+z','+x','-y')); m.save(f'{out}/SM_Esquina.obj')
for f in sorted(os.listdir(out)): print(f, sum(1 for l in open(f'{out}/{f}') if l.startswith('f ')),'tris')
# --- columna exenta 
m=M()
m.box((-0.5,0,-0.5),(0.5,0.45,0.5),'Piedra',skip=('-y',))
m.box((-0.32,0.45,-0.32),(0.32,H-0.5,0.32),'Piedra',skip=('-y','+y'))
m.box((-0.5,H-0.5,-0.5),(0.5,H,0.5),'Piedra',skip=('+y',))
m.save(f'{out}/SM_Columna.obj')
