# Escena temporal: todos los props en fila con ry=0, camara mirando hacia +Z (ve la cara que mira a -Z = hacia la sala)
import runpy, sys, os, re
g=runpy.run_path('modular.py')
P=g['P']; GO=g['GO']; PI=g['PI']; emit_tree=g['emit_tree']
s=open('Sala_base.unity.txt').read(); head,_,_=s.partition('--- !u!1660057539')
head=head.replace('m_LocalPosition: {x: 0, y: 1, z: -10}','m_LocalPosition: {x: 0, y: 2.2, z: -17}',1)
row=GO('Fila',static=False)
names=[n for n in P if isinstance(P[n],tuple)]
for i,n in enumerate(names):
    x=(i-(len(names)-1)/2)*1.9
    PI(P[n][0],n,row,(x,0,0),0)
    GO('Luz_'+n,row,(x,2.5,-2),static=False,light=((1,1,1),3,6))
open(g['SCENE'],'w').write(head+emit_tree(row)+'--- !u!1660057539 &9223372036854775807\nSceneRoots:\n  m_ObjectHideFlags: 0\n  m_Roots:\n  - {fileID: 410087041}\n  - {fileID: 832575519}\n  - {fileID: %d}\n'%row.tr)
print(names)
