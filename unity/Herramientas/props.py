"""Catalogo de props de decorado (modelos de Tripo, Sketchfab y TRELLIS; carpetas en rutas.py) y reglas para repartirlos por la mazmorra.
Se usa desde modular.py:  P=props.crear(ctx). El reparto por salas esta ahora en salas.py (decorado a mano)."""
import math, random
import numpy as np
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
 'emblema_casa':      dict(size=0.9, tipo='colgado', col=False, ry_sf=180),   # ry_sf: el de TRELLIS (Decoracion/emblema_casa) mira a +Z
 'candelabro':        dict(size=2.6, tipo='techo', col=False, luz=((1.0,0.72,0.4),4.0,12), luz_y=0.3),
 # modelos Tripo del rediseno subterraneo (Smart Mesh P1.0 + textura, ~4.800 triangulos)
 'sarcofago':         dict(size=2.2, tipo='suelo', ry=90, ry_sf=0),   # ry_sf: giro del modelo de Sketchfab
 'trono':             dict(size=3.0, tipo='suelo', alto=True, ry=180, ry_sf=180),
 'estatua_caballero': dict(size=2.6, tipo='suelo', alto=True, ry=180, ry_sf=180),
 'brasero':           dict(size=1.15,tipo='suelo'),
 'cadenas':           dict(size=2.4, tipo='techo', col=False),
}
# props de Tripo sustituidos por modelos generados (no pegaban con la mazmorra o tenian mala escala)
PROPIOS={'bola_cristal':'SM_Bola_Cristal','mesa_libros':'SM_Mesa_Estudio'}
CASA={'Gryffindor':(0.62,0.08,0.07),'Slytherin':(0.08,0.38,0.2),'Ravenclaw':(0.12,0.22,0.6),'Hufflepuff':(0.9,0.68,0.12)}
SUELO_ANTIGUO={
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
    import piezas_casas
    for n,d in CAT.items():
        pf=c.Prefab(c.KIT,'KIT_Prop_'+n.title().replace('_',''))
        if n in PROPIOS:   # modelo generado (piezas_casas.py) en vez del de Tripo: medidas reales, sin escalar
            nombre=PROPIOS[n]; malla=piezas_casas.PIEZAS_CASAS[nombre](); sc=1
            hecho=c.TR.pieza(c,nombre,malla,pf,colision=False)   # modelo de TRELLIS en su sitio, si esta generado
            if hecho: w,h,dp=hecho
            else:
                import rutas
                c.geo.guardar_obj(malla,f'{c.BASE}/{rutas.carpeta_pieza(nombre)}/{nombre}.obj',colisiones=False)
                V=np.array(malla.v); w,h,dp=(V.max(0)-V.min(0))
                c.PI(c.OBJ(nombre,rutas.carpeta_pieza(nombre)),'Modelo',pf.root)
        else:
            f=c.F[n]; w,dp,h=f.ext; sc=d['size']/max(w,dp,h); ry=d.get('ry_sf',0) if getattr(f,'sf',False) else d.get('ry',0)
            if ry%180==90: w,dp=dp,w
            w,dp,h=w*sc,dp*sc,h*sc
        if n in PROPIOS: pass
        elif n=='cofre':     # cofre partido en Blender (cuerpo + tapa) para abrirlo con E
            for parte,nombre in (('cofre_cuerpo','Modelo'),('cofre_tapa','Tapa')):
                c.PI(c.FBX_PARTE(parte,f.zup),nombre,pf.root,(0,0,0),ry,round(sc,4))
            pf.root.static=False
            pf.root.scripts.append((c.SI['Cofre'],{'sonidoAbrir':c.CLIP('Cofre_Abrir'),'sonidoCerrar':c.CLIP('Cofre_Cerrar')},next(c.ids)))
        else:
            c.PI(f,'Modelo',pf.root,f.desplaza(ry,round(sc,4)) if getattr(f,'sf',False) else (0,0,0),ry,round(sc,4))
        if n=='bola_cristal':
            pf.root.static=False
            bola=((round(0.82*h,3),round(0.18*h,3)) if c.TR.carpeta(PROPIOS[n]) and hecho else (piezas_casas.BOLA['centro'],piezas_casas.BOLA['radio'])) if n in PROPIOS else (round(0.79*h,3),round(0.21*h,3))
            pf.root.scripts.append((c.SI['BolaCristal'],{'alturaBola':bola[0],'radioBola':bola[1],
                'imagen':'{fileID: 2800000, guid: '+c.TEXG('T_Vision_Bola.png')+', type: 3}'},next(c.ids)))
        if d.get('col',True): c.cube(pf.root,'Colision',(0,h/2,0),(w*0.9,h,dp*0.9),'Madera')
        if 'luz' in d:
            col,i,r=d['luz']; c.GO('Luz',pf.root,(0,h*d.get('luz_y',0.8),0),static=False,light=(col,i,r),scripts=[c.FLAMA(0.25,2.5)])
        pf.save(); P[n]=(pf,w,dp,h)
    # estandartes y emblemas por casa (tinte con MaterialPropertyBlock)
    for casa,col in CASA.items():
        for n,mez in (('estandarte_casa',1.0),('emblema_casa',0.45)):
            cc=tuple(round(1-(1-x)*mez,3) for x in col)
            pf=c.Prefab(c.KIT,f'KIT_{n.split("_")[0].title()}_{casa}')
            pf.root.scripts=[(c.SC['TintePorCasa'],{'color':f'{{r: {cc[0]}, g: {cc[1]}, b: {cc[2]}, a: 1}}'},next(c.ids))]
            c.PI(P[n][0],'Modelo',pf.root); pf.save(); P[f'{n}_{casa}']=pf
    return P

