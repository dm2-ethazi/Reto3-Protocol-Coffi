import numpy as np
from PIL import Image
N=1024; rng=np.random.default_rng(7)
def fnoise(n,beta,seed):
    r=np.random.default_rng(seed); f=np.fft.fftfreq(n)
    k=np.sqrt(f[:,None]**2+f[None,:]**2); k[0,0]=1
    spec=(r.normal(size=(n,n))+1j*r.normal(size=(n,n)))/k**beta; spec[0,0]=0
    x=np.real(np.fft.ifft2(spec)); return (x-x.mean())/x.std()
def normal_from_h(h,strength):
    dx=(np.roll(h,-1,1)-np.roll(h,1,1))*strength; dy=(np.roll(h,-1,0)-np.roll(h,1,0))*strength
    n=np.dstack([-dx,dy,np.ones_like(h)]); n/=np.linalg.norm(n,axis=2,keepdims=True)
    return Image.fromarray(((n*0.5+0.5)*255).astype(np.uint8))
def save(name,alb,h,strength,smooth):
    Image.fromarray(np.clip(alb*255,0,255).astype(np.uint8)).save(name+'_Albedo.png')
    normal_from_h(h,strength).save(name+'_Normal.png')
    g=np.clip(smooth,0,1); m=np.zeros((N,N,4),np.uint8); m[...,3]=(g*255).astype(np.uint8)
    Image.fromarray(m,'RGBA').save(name+'_MetalSmooth.png')
def blocks(rows,cols_fn,mortar,seed,jitter=0.0):
    """rejilla de bloques con hiladas desplazadas; devuelve id de bloque y distancia al borde (en px), tileable"""
    r=np.random.default_rng(seed); yy,xx=np.mgrid[0:N,0:N].astype(float)
    rh=N/rows; row=(yy//rh).astype(int); ly=yy-row*rh
    cols=cols_fn; cw=N/cols; off=(row%2)*cw/2
    xs=(xx+off)%N; col=(xs//cw).astype(int); lx=xs-col*cw
    bid=row*cols+col
    d=np.minimum(np.minimum(lx,cw-lx),np.minimum(ly,rh-ly))
    return bid,d
def per_block(bid,seed,n):
    r=np.random.default_rng(seed); v=r.random(n); return v[bid]
# ---- PIEDRA MURO: textura = 2m x 2m ; sillares 0.5 x 0.25 m -> 8 hiladas, 4 bloques
bid,d=blocks(8,4,0,1)
n1=fnoise(N,1.6,2); n2=fnoise(N,1.0,3)
bv=per_block(bid,4,64); bh=per_block(bid,5,64)
edge=np.clip(d/10.0,0,1)**0.6           # bisel 10px
mortar=d<4
h=edge*(0.8+0.2*bh)+0.08*n1+0.03*n2; h[mortar]=0.0+0.05*n2[mortar]
base=np.array([0.42,0.40,0.37]); warm=np.array([0.47,0.42,0.35]); cold=np.array([0.33,0.34,0.36])
t=bv[...,None]; col=base*(1-t)+np.where(t>0.5,warm,cold)*t
alb=col*(0.85+0.10*n1[...,None]*0.5+0.05*n2[...,None])
alb=alb*(0.75+0.25*edge[...,None]); alb[mortar]=np.array([0.28,0.26,0.24])*(0.9+0.1*n2[mortar,None])
save('T_Piedra',alb*0.95,h,6.0,0.18+0.08*n2*0.3)
# ---- LOSAS SUELO: 2m x 2m ; losas 1m x 0.66 -> 3 hiladas, 2 losas
bid,d=blocks(3,2,0,11)
n1=fnoise(N,1.7,12); n2=fnoise(N,0.9,13); bv=per_block(bid,14,16)
edge=np.clip(d/14.0,0,1)**0.5; mortar=d<5
h=edge*0.9+0.06*n1+0.02*n2; h[mortar]=0.02*n2[mortar]
base=np.array([0.30,0.28,0.26])+(bv[...,None]-0.5)*np.array([0.08,0.07,0.06])
alb=base*(0.88+0.08*n1[...,None]+0.04*n2[...,None]); alb=alb*(0.8+0.2*edge[...,None])
alb[mortar]=np.array([0.16,0.15,0.14])
smooth=0.35+0.1*fnoise(N,2.0,15)*0.5; smooth[mortar]=0.1
save('T_Losa',alb,h,5.0,smooth)
# ---- MADERA TECHO: 2m x 2m ; tablones de 0.25 m en X (8), juntas desplazadas cada 2 m (tileable)
yy,xx=np.mgrid[0:N,0:N].astype(float); pw=N/8; plank=(yy//pw).astype(int); ly=yy-plank*pw
d=np.minimum(ly,pw-ly); r=np.random.default_rng(21); pv=r.random(8)[plank]
grain=np.sin((yy*0.35+6*fnoise(N,2.2,22)*1.0)*1.0)*0.5+0.5
streak=fnoise(N,1.2,23)
edge=np.clip(d/4.0,0,1)
h=edge*(0.7+0.1*grain)+0.03*streak
base=np.array([0.30,0.19,0.11])*(0.8+0.4*pv[...,None])
alb=base*(0.85+0.12*grain[...,None]+0.05*streak[...,None])*(0.6+0.4*edge[...,None])
save('T_Madera',alb,h,4.0,0.25+0.05*grain)
print('ok')
