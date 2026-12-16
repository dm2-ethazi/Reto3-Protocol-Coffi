"""Parte el cofre de Tripo en cuerpo y tapa por la junta (para abrirlo en el juego).
Uso: & "C:\\Program Files\\Blender Foundation\\Blender 5.3\\blender.exe" -b --factory-startup -P blender_partir_cofre.py -- <cofre.fbx> <basecolor.jpg> <carpeta_salida> [altura_junta]
- Corta con un plano horizontal a la altura de la junta (en metros, eje Z de Blender) y cierra los dos cortes.
- Las tapas del corte usan la UV del punto mas oscuro de la textura (interior en sombra).
- Las dos piezas conservan el mismo origen y orientacion que el original: en Unity van superpuestas
  y el script Cofre gira la tapa alrededor de la bisagra (arista trasera de la junta)."""
import bpy, bmesh, sys, os, math
import numpy as np
from mathutils import Vector

fbx, tex, salida = sys.argv[sys.argv.index('--') + 1:][:3]
args = sys.argv[sys.argv.index('--') + 1:]
alto = float(args[3]) if len(args) > 3 else 0.33
os.makedirs(salida, exist_ok=True)

# punto mas oscuro de la textura (media 9x9 para no coger un pixel suelto)
img = bpy.data.images.load(tex); w, h = img.size
px = np.array(img.pixels[:], np.float32).reshape(h, w, 4)[..., :3].mean(axis=2)
k = 9; pad = np.pad(px, k // 2, mode='edge'); c = np.cumsum(np.cumsum(pad, 0), 1)
media = (c[k:, k:] - c[:-k, k:] - c[k:, :-k] + c[:-k, :-k])[:h, :w] / (k * k)
iy, ix = np.unravel_index(np.argmin(media), media.shape)
uv_oscuro = ((ix + 0.5) / w, (iy + 0.5) / h)
print('UV_OSCURO', uv_oscuro, float(media[iy, ix]))

def partir(arriba):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.fbx(filepath=fbx)
    o = [x for x in bpy.context.scene.objects if x.type == 'MESH'][0]
    Mi = o.matrix_world.inverted()
    co = Mi @ Vector((0, 0, alto)); no = (o.matrix_world.to_3x3().transposed() @ Vector((0, 0, 1))).normalized()
    bm = bmesh.new(); bm.from_mesh(o.data)
    geom = bm.verts[:] + bm.edges[:] + bm.faces[:]
    r = bmesh.ops.bisect_plane(bm, geom=geom, plane_co=co, plane_no=no, clear_inner=arriba, clear_outer=not arriba)
    borde = [e for e in bm.edges if e.is_boundary]
    nuevas = bmesh.ops.triangle_fill(bm, use_beauty=True, use_dissolve=False, edges=borde)['geom']
    uv = bm.loops.layers.uv.active
    for f in [g for g in nuevas if isinstance(g, bmesh.types.BMFace)]:
        for l in f.loops: l[uv].uv = uv_oscuro
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces[:])
    bm.to_mesh(o.data); bm.free()
    o.name = 'Tapa' if arriba else 'Cuerpo'
    o.data.calc_loop_triangles(); n = len(o.data.loop_triangles)
    bpy.ops.object.select_all(action='DESELECT'); o.select_set(True); bpy.context.view_layer.objects.active = o
    bpy.ops.object.shade_smooth_by_angle(angle=math.radians(40))
    destino = os.path.join(salida, 'cofre_tapa.fbx' if arriba else 'cofre_cuerpo.fbx')
    bpy.ops.export_scene.fbx(filepath=destino, use_selection=True, object_types={'MESH'}, axis_forward='-Z', axis_up='Y',
                             global_scale=1.0, apply_unit_scale=True, apply_scale_options='FBX_SCALE_UNITS', bake_space_transform=False,
                             mesh_smooth_type='FACE', use_mesh_modifiers=True, add_leaf_bones=False, bake_anim=False,
                             path_mode='STRIP', embed_textures=False)
    mn = [min((o.matrix_world @ v.co)[i] for v in o.data.vertices) for i in range(3)]
    mx = [max((o.matrix_world @ v.co)[i] for v in o.data.vertices) for i in range(3)]
    print('PIEZA', o.name, n, [round(x, 3) for x in mn], [round(x, 3) for x in mx], [m.name for m in o.data.materials])

partir(False); partir(True)
