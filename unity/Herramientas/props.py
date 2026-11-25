"""Catalogo de props de decorado (modelos Tripo) y reglas para repartirlos por la mazmorra.
Se usa desde modular.py:  P=props.crear(ctx)  y  props.decorar(ctx, zona, items, grupos)."""
import math, random
# nombre -> tamano (m) de la dimension mayor, giro extra del modelo, tipo de colocacion
#   tipo: 'suelo' (contra el muro), 'colgado' (en la pared), 'techo', 'centro'
CAT={
 'estanteria_libros': dict(size=2.5, tipo='suelo', alto=True, ry=180),
 'estante_pociones':  dict(size=1.6, tipo='suelo', y=0.0, luz=((0.55,0.35,1.0),0.7,2.5)),
 'cofre':             dict(size=0.95,tipo='suelo'),
 'barriles':          dict(size=1.35,tipo='suelo', ry=90),
 'cajas':             dict(size=1.6, tipo='suelo'),
 'escombros':         dict(size=1.5, tipo='suelo'),
 'mesa_libros':       dict(size=1.7, tipo='suelo', luz=((1.0,0.72,0.4),0.8,3), luz_y=1.05),
 'candelabro_pie':    dict(size=1.9, tipo='suelo', alto=True, luz=((1.0,0.7,0.38),1.6,5), luz_y=0.92),
 'caldero':           dict(size=0.95,tipo='centro', luz=((0.35,1.0,0.45),1.4,3.5), luz_y=0.9),
 'bola_cristal':      dict(size=1.25,tipo='centro', luz=((0.4,0.6,1.0),1.5,4), luz_y=0.9),
 'puerta_madera':     dict(size=2.9, tipo='suelo', alto=True, col=False),
 'estandarte_casa':   dict(size=2.4, tipo='colgado', col=False),
 'emblema_casa':      dict(size=0.9, tipo='colgado', col=False),
 'candelabro':        dict(size=1.7, tipo='techo', col=False, luz=((1.0,0.72,0.4),4.0,12), luz_y=0.3),
 'vela_flotante':     dict(size=0.32,tipo='techo', col=False),
}
CASA={'Gryffindor':(0.62,0.08,0.07),'Slytherin':(0.08,0.38,0.2),'Ravenclaw':(0.12,0.22,0.6),'Hufflepuff':(0.9,0.68,0.12)}
SUELO={
 'Vestibulo': ['estanteria_libros','cofre','candelabro_pie','estanteria_libros'],
 'Gryffindor':['mesa_libros','estanteria_libros','cofre','candelabro_pie','barriles','escombros'],
 'Hufflepuff':['barriles','cajas','mesa_libros','escombros','cofre','barriles'],
 'Ravenclaw': ['estanteria_libros','mesa_libros','candelabro_pie','escombros','estanteria_libros','cofre'],
 'Slytherin': ['estante_pociones','escombros','estanteria_libros','cajas','estante_pociones','candelabro_pie'],
}
DESTACADO={'Slytherin':'caldero','Ravenclaw':'bola_cristal','Gryffindor':'candelabro_pie','Hufflepuff':'mesa_libros'}

def crear(c):
    """Crea un prefab KIT_Prop_<nombre> por modelo: modelo escalado + colision + luz opcional."""
    P={}
    for n,d in CAT.items():
        f=c.F[n]; w,dp,h=f.ext; sc=d['size']/max(w,dp,h); ry=d.get('ry',0)
        if ry%180==90: w,dp=dp,w
        w,dp,h=w*sc,dp*sc,h*sc
        pf=c.Prefab(c.KIT,'KIT_Prop_'+n.title().replace('_',''))
        c.PI(f,'Modelo',pf.root,(0,0,0),ry,round(sc,4))
        if d.get('col',True): c.cube(pf.root,'Colision',(0,h/2,0),(w*0.9,h,dp*0.9),'Madera')
        if 'luz' in d:
            col,i,r=d['luz']; c.GO('Luz',pf.root,(0,h*d.get('luz_y',0.8),0),static=False,light=(col,i,r),scripts=[c.FLAMA(0.25,2.5)])
        pf.save(); P[n]=(pf,w,dp,h)
    # vela flotante: envoltorio animado (VelaFlotante) + modelo
    vf=c.Prefab(c.KIT,'KIT_Vela_Flotante')
    a=c.GO('Flotar',vf.root,static=False,scripts=[(c.SC['VelaFlotante'],{'amplitud':0.1,'velocidad':0.6,'balanceo':4})])
    pv,_,_,_=P['vela_flotante']; c.PI(pv,'Vela',a)
    vf.save(); P['vela_grupo']=vf
    # estandartes y emblemas por casa (tinte con MaterialPropertyBlock)
    for casa,col in CASA.items():
        for n,mez in (('estandarte_casa',1.0),('emblema_casa',0.45)):
            cc=tuple(round(1-(1-x)*mez,3) for x in col)
            pf=c.Prefab(c.KIT,f'KIT_{n.split("_")[0].title()}_{casa}')
            pf.root.scripts=[(c.SC['TintePorCasa'],{'color':f'{{r: {cc[0]}, g: {cc[1]}, b: {cc[2]}, a: 1}}'},next(c.ids))]
            c.PI(P[n][0],'Modelo',pf.root); pf.save(); P[f'{n}_{casa}']=pf
    return P

def local(pos,ry,x,z):
    a=math.radians(ry); return (round(pos[0]+x*math.cos(a)+z*math.sin(a),3), round(pos[2]-x*math.sin(a)+z*math.cos(a),3))

def decorar(c,P,zona,items,g,antorchas,celdas):
    rng=random.Random('anuario-'+zona)
    muros=sorted([(n,pos,ry) for k,n,pos,ry in items if k=='muro'])
    lista=SUELO[zona]; idx=rng.randrange(len(lista)); her=0; puertas=0
    def pon(n,nombre,pos,ry,x,z,y=0):
        px,pz=local(pos,ry,x,z); c.PI(P[n][0] if isinstance(P[n],tuple) else P[n],nombre,g['Decorado'],(px,y,pz),ry)
    reservado=set()
    # pieza destacada: en la esquina interior de una celda con dos muros en angulo (nunca en mitad de un pasillo)
    if zona in DESTACADO:
        V={'N':(0,1),'E':(1,0),'S':(0,-1),'O':(-1,0)}; mur={}; nic=set()
        for k,n,pos,ry in items:
            if k in ('muro','nicho'):
                p_=n.split('_'); cel=(int(p_[1]),int(p_[2]))
                (mur.setdefault(cel,[]).append(p_[3]) if k=='muro' else nic.add(cel))
        cand=[]
        for cel,ds in mur.items():
            if cel in nic: continue
            for a in ds:
                for b in ds:
                    if V[a][0]*V[b][0]+V[a][1]*V[b][1]==0 and V[a][0]!=0: cand.append((cel,a,b))
        if cand:
            cel,a,b=sorted(cand)[rng.randrange(len(cand))]; n=DESTACADO[zona]
            off=1.05 if P[n][1]<1.2 else 0.95
            x=cel[0]*4+(V[a][0]+V[b][0])*off; z=cel[1]*4+(V[a][1]+V[b][1])*off
            ryw={'N':0,'E':90,'S':180,'O':270}[b]
            c.PI(P[n][0],f'Destacado_{n}',g['Decorado'],(round(x,3),0,round(z,3)),ryw)
            RY={'N':0,'E':90,'S':180,'O':270}
            for w_,o_ in ((a,b),(b,a)):
                r_=math.radians(RY[w_]); dx,dz=math.cos(r_),-math.sin(r_)
                lado=1 if dx*V[o_][0]+dz*V[o_][1]>0 else -1
                reservado.add((f'Muro_{cel[0]}_{cel[1]}_{w_}',lado))
    for nombre,pos,ry in muros:
        tag=nombre[5:]; torch=nombre in antorchas
        if zona in CASA and not torch and her<2:
            her+=1; _,_,d,_=P['estandarte_casa']
            for sx in (-1.1,1.1): pon(f'estandarte_casa_{zona}',f'Estandarte_{tag}_{"I" if sx<0 else "D"}',pos,ry,sx,-(d/2+0.05),0.75)
            _,_,d,_=P['emblema_casa']; pon(f'emblema_casa_{zona}',f'Emblema_{tag}',pos,ry,0,-(d/2+0.05),1.9); continue
        r=rng.random()
        if not torch and puertas<1 and r<0.22:
            puertas+=1; _,_,d,_=P['puerta_madera']; pon('puerta_madera',f'Puerta_{tag}',pos,ry,0,-(d/2+0.02)); continue
        if r>0.85: continue                       # algun muro desnudo: que no parezca un almacen
        lados=[-1,1] if (torch or rng.random()<0.6) else [0]
        if len(lados)==2 and rng.random()<0.45: lados=[rng.choice(lados)]
        lados=[l for l in lados if (nombre,l) not in reservado]
        for lado in lados:
            for _ in range(len(lista)):
                n=lista[idx%len(lista)]; idx+=1
                _,w,d,h=P[n]
                if lado and w>1.45: continue      # en los lados solo caben piezas estrechas
                if torch and lado==0 and CAT[n].get('alto'): continue
                break
            x=lado*(2.0-0.3-w/2) if lado else 0
            pon(n,f'{n.split("_")[0].title()}_{tag}_{"ICD"[lado+1]}',pos,ry,x,-(d/2+0.14))
    # velas flotantes: un grupo por celda con una sola luz
    for cel in celdas:
        if zona=='Vestibulo' and cel==(0,0): continue
        grp=c.GO(f'Velas_{cel[0]}_{cel[1]}',g['Decorado'],(cel[0]*4,0,cel[1]*4),static=False)
        for i in range(rng.randint(3,5)):
            c.PI(P['vela_grupo'],f'Vela_{i}',grp,(round(rng.uniform(-1.3,1.3),2),round(rng.uniform(2.55,3.25),2),round(rng.uniform(-1.3,1.3),2)),rng.randrange(360))
        c.GO('Luz',grp,(0,3.0,0),static=False,light=((1.0,0.78,0.5),1.8,6.5),scripts=[c.FLAMA(0.2,2)])
