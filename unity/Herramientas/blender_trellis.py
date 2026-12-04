"""Modelo de TRELLIS (IA local, .glb en Documentos\3d) -> Assets/_Anuario/Modelos/<Categoria>/<nombre>/ (rutas.py / modelos_trellis.py): OBJ con el pivote en el
centro de la base (Y arriba) y texturas color/normal a 2048 en JPG. modular.py los usa en lugar de los de Tripo (IA_USAR) o de las piezas hechas a mano (modelos_trellis.py).
Uso: blender -b --python blender_trellis.py -- <glb> <carpeta_salida> <nombre> <caras> [lado_textura=2048]
(carpeta_salida en ruta ABSOLUTA: con una relativa Blender exporta el OBJ pero no guarda las texturas)
Luego en Unity: material URP/Lit M_<nombre> con esas texturas (normal como Normal map) y remapeado en el importador del OBJ.
El brazo con la varita (brazo_varita) se exporto igual pero sin mover el pivote: la varita apunta a +Z."""
import bpy, sys, os
argv = sys.argv[sys.argv.index('--') + 1:]
glb, salida, nombre, caras = argv[0], argv[1], argv[2], int(argv[3])
TAM = int(argv[4]) if len(argv) > 4 else 2048   # lado de las texturas (antes 1024: se veian poco nitidas)
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=glb)
o = [x for x in bpy.context.scene.objects if x.type == 'MESH'][0]
bpy.context.view_layer.objects.active = o
for x in bpy.context.scene.objects: x.select_set(x == o)
bpy.ops.object.parent_clear(type='CLEAR_KEEP_TRANSFORM')
bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
if len(o.data.polygons) > caras:
    m = o.modifiers.new('dec', 'DECIMATE'); m.ratio = caras / len(o.data.polygons); bpy.ops.object.modifier_apply(modifier='dec')
vs = [v.co.copy() for v in o.data.vertices]
mn = [min(v[i] for v in vs) for i in range(3)]; mx = [max(v[i] for v in vs) for i in range(3)]
d = (-(mn[0] + mx[0]) / 2, -(mn[1] + mx[1]) / 2, -mn[2])
for v in o.data.vertices: v.co.x += d[0]; v.co.y += d[1]; v.co.z += d[2]
os.makedirs(salida, exist_ok=True)
for n in o.active_material.node_tree.nodes:
    if n.type == 'TEX_IMAGE' and n.image:
        enl = [l.to_socket.name + '@' + l.to_node.type for l in n.outputs[0].links]
        tipo = 'color' if any('Base Color' in e for e in enl) else ('normal' if any('NORMAL' in e for e in enl) else None)
        if not tipo: continue
        img = n.image; img.scale(TAM, TAM)
        # JPG: pesan ~4 veces menos que PNG en el repositorio y en un juego no se nota
        img.filepath_raw = os.path.join(salida, f'{nombre}_{tipo}.jpg'); img.file_format = 'JPEG'
        bpy.context.scene.render.image_settings.quality = 95 if tipo == 'normal' else 92; img.save()
bpy.ops.wm.obj_export(filepath=os.path.join(salida, nombre + '.obj'), export_selected_objects=True, export_materials=False,
                      forward_axis='NEGATIVE_Z', up_axis='Y', export_normals=True, export_uv=True)
print('OK', nombre, len(o.data.polygons), 'medidas', [round(mx[i]-mn[i],3) for i in range(3)])
