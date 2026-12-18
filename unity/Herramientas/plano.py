"""Plano de la mazmorra sobre rejilla de 4 m. Celda (i,j) centrada en (4i, 4j).
Devuelve una lista de colocaciones por zona: (pieza, nombre, (x,y,z), ry)."""
C=4.0
ZONAS={
 'Vestibulo':        [(i,j) for i in (-1,0,1) for j in (-1,0,1)],
 'Gryffindor':       [(0,2),(0,3),(-1,4),(0,4),(-1,5),(0,5),(1,5)],
 'Hufflepuff':       [(2,0),(3,0),(3,-1),(3,-2),(4,-2),(4,-3),(3,-3)],
 'Ravenclaw':        [(0,-2),(0,-3),(0,-4),(-1,-5),(0,-5),(1,-5),(1,-4)],
 'Slytherin':        [(-2,0),(-3,0),(-3,1),(-4,1),(-4,2),(-3,2),(-5,1)],
}
# arcos: (celda, direccion) ; la zona de esa celda es la duena del arco
ARCOS=[((0,1),'N'),((1,0),'E'),((0,-1),'S'),((-1,0),'O'),
       ((0,3),'N'),((3,-2),'S'),((0,-4),'S'),((-3,0),'N')]
REJAS={((1,0),'E'):'Hufflepuff',((0,-1),'S'):'Ravenclaw',((-1,0),'O'):'Slytherin'}
# retratos: (celda, direccion del muro)
RETRATOS={'Gryffindor':[((-1,5),'N'),((1,5),'E')],
          'Hufflepuff':[((4,-3),'E'),((3,-3),'S')],
          'Ravenclaw':[((-1,-5),'O'),((1,-5),'S')],
          'Slytherin':[((-5,1),'O'),((-4,2),'N')]}
D={'N':((0,1),0),'E':((1,0),90),'S':((0,-1),180),'O':((-1,0),270)}
CELDA={c:z for z,cs in ZONAS.items() for c in cs}
assert len(CELDA)==sum(len(v) for v in ZONAS.values()), 'celdas repetidas'
def borde(c,d):
    (dx,dz),ry=D[d]; return (C*c[0]+dx*C/2,0,C*c[1]+dz*C/2),ry
def colocar():
    out={z:[] for z in ZONAS}
    arcos={}
    for c,d in ARCOS:
        (dx,dz),_=D[d]; n=(c[0]+dx,c[1]+dz)
        assert c in CELDA and n in CELDA, (c,d)
        arcos[frozenset((c,n))]=(c,d)
    ret={(c,d):z for z,l in RETRATOS.items() for c,d in l}
    for c,z in CELDA.items():
        p=(C*c[0],0,C*c[1])
        out[z].append(('suelo',f'Suelo_{c[0]}_{c[1]}',p,0)); out[z].append(('techo',f'Techo_{c[0]}_{c[1]}',p,0))
        for d,((dx,dz),ry) in D.items():
            n=(c[0]+dx,c[1]+dz); pos,ry=borde(c,d)
            if n not in CELDA:
                k='nicho' if (c,d) in ret else 'muro'
                out[z].append((k,f'{k.capitalize()}_{c[0]}_{c[1]}_{d}',pos,ry))
                if (c,d) in ret: assert ret[(c,d)]==z
            elif frozenset((c,n)) in arcos and arcos[frozenset((c,n))]==(c,d):
                out[z].append(('arco',f'Arco_{c[0]}_{c[1]}_{d}',pos,ry))
                if (c,d) in REJAS:
                    x,y,zz=pos; import math; a=math.radians(ry)
                    out[z].append(('reja',f'Reja_{REJAS[(c,d)]}',(round(x+0.25*math.sin(a),3),0,round(zz+0.25*math.cos(a),3)),ry))
    # vertices
    vs=set()
    for c in CELDA:
        for a in (-1,1):
            for b in (-1,1): vs.add((c[0]*2+a,c[1]*2+b))   # en unidades de medio-celda (2 m)
    for vx,vz in vs:
        q={(sx,sz):(( (vx+sx)//2, (vz+sz)//2 ) in CELDA) for sx in (-1,1) for sz in (-1,1)}
        nf=sum(q.values()); pos=(vx*C/2,0,vz*C/2)
        zona=next(CELDA[((vx+sx)//2,(vz+sz)//2)] for (sx,sz),v in q.items() if v)
        if nf==1:
            (sx,sz),=[k for k,v in q.items() if v]
            ry={(-1,-1):0,(-1,1):90,(1,1):180,(1,-1):270}[(sx,sz)]
            out[zona].append(('esquina',f'Esquina_{vx}_{vz}',pos,ry))
        elif nf==2:
            ks=[k for k,v in q.items() if v]
            if ks[0][0]==ks[1][0]:   # ambas celdas al mismo lado en x -> muro a lo largo de z
                sx=ks[0][0]; ry=270 if sx>0 else 90
            elif ks[0][1]==ks[1][1]:
                sz=ks[0][1]; ry=180 if sz>0 else 0
            else: continue          # diagonal: no deberia pasar
            out[zona].append(('pilastra',f'Pilastra_{vx}_{vz}',pos,ry))
        elif nf==3:
            (ex,ez),=[k for k,v in q.items() if not v]
            cel=lambda sx,sz:((vx+sx)//2,(vz+sz)//2)
            if frozenset((cel(-ex,-ez),cel(-ex,ez))) in arcos:      # arco en la linea z=v -> pilastra del muro en x
                out[zona].append(('pilastra',f'Pilastra_{vx}_{vz}',pos,0 if ez>0 else 180))
            elif frozenset((cel(-ex,-ez),cel(ex,-ez))) in arcos:  # arco en la linea x=v
                out[zona].append(('pilastra',f'Pilastra_{vx}_{vz}',pos,90 if ex>0 else 270))
            else:
                out[zona].append(('columna_esq',f'ColumnaEsq_{vx}_{vz}',pos,0))
        elif nf==4 and zona!='Vestibulo':
            out[zona].append(('columna',f'Columna_{vx}_{vz}',pos,0))
    return out
if __name__=='__main__':
    o=colocar()
    from collections import Counter
    for z,l in o.items(): print(z,Counter(k for k,*_ in l))
