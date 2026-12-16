"""Baja los poligonos de modelos FBX con Blender (Decimate Collapse) sin tocar escala, pivote ni orientacion.
Uso (desde PowerShell):
  & "C:\\Program Files\\Blender Foundation\\Blender 5.3\\blender.exe" -b --factory-startup -P blender_decimar.py -- <origen.fbx> <destino.fbx> <triangulos_objetivo> [...]
- Importa el FBX, reduce cada malla a la proporcion necesaria para llegar al objetivo (triangulando),
  recalcula normales suaves con aristas vivas por angulo y exporta con los mismos ejes de Unity.
- No toca materiales ni texturas (Unity los remapea por nombre de material)."""
import bpy, sys, math, json

def tris(o):
    o.data.calc_loop_triangles(); return len(o.data.loop_triangles)

def procesar(src, dst, objetivo):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.fbx(filepath=src)
    mallas = [o for o in bpy.context.scene.objects if o.type == 'MESH']
    antes = sum(tris(o) for o in mallas)
    ratio = min(1.0, objetivo / max(antes, 1))
    for o in mallas:
        bpy.ops.object.select_all(action='DESELECT'); o.select_set(True); bpy.context.view_layer.objects.active = o
        if ratio < 0.98:
            mod = o.modifiers.new('Decimar', 'DECIMATE')
            mod.decimate_type = 'COLLAPSE'; mod.ratio = ratio; mod.use_collapse_triangulate = True
            bpy.ops.object.modifier_apply(modifier=mod.name)
        try:
            bpy.ops.mesh.customdata_custom_splitnormals_clear()
        except Exception:
            pass
        bpy.ops.object.shade_smooth_by_angle(angle=math.radians(40))
    despues = sum(tris(o) for o in mallas)
    bpy.ops.export_scene.fbx(filepath=dst, use_selection=False, object_types={'MESH', 'EMPTY'}, axis_forward='-Z', axis_up='Y',
                             global_scale=1.0, apply_unit_scale=True, apply_scale_options='FBX_SCALE_UNITS', bake_space_transform=False,
                             mesh_smooth_type='FACE', use_mesh_modifiers=True, add_leaf_bones=False, bake_anim=False,
                             path_mode='STRIP', embed_textures=False)
    return dict(origen=src, antes=antes, despues=despues, ratio=round(ratio, 3))

argv = sys.argv[sys.argv.index('--') + 1:]
res = [procesar(argv[i], argv[i + 1], int(argv[i + 2])) for i in range(0, len(argv), 3)]
print('RESULTADO ' + json.dumps(res))
