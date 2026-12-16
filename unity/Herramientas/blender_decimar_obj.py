"""Baja los poligonos de modelos OBJ con Blender (Decimate Collapse) sin tocar escala, pivote, orientacion ni UV.
Uso (desde PowerShell):
  & "C:\Program Files\Blender Foundation\Blender 5.3\blender.exe" -b --factory-startup -P blender_decimar_obj.py -- <origen.obj> <destino.obj> <triangulos_objetivo> [...]
- Importa el OBJ con los mismos ejes con los que se exporta (ida y vuelta sin girar nada), lo reduce hasta el
  objetivo, recalcula normales suaves con aristas vivas por angulo y lo exporta sin .mtl.
- Unity sigue usando el mismo material (lo remapea por nombre: estos OBJ no tienen usemtl) y el mismo nombre de
  objeto (se copia la linea "o" del original), asi que los prefabs y la escena no notan el cambio.
- Lo lanza reducir_modelos.py, que guarda antes una copia de los originales en unity/_modelos_originales."""
import bpy, sys, math, json

def tris(o):
    o.data.calc_loop_triangles(); return len(o.data.loop_triangles)

def nombre_objeto(path):
    with open(path, encoding='utf-8', errors='ignore') as f:
        for linea in f:
            if linea.startswith('o '): return linea[2:].strip()
    return None

def procesar(src, dst, objetivo):
    nombre = nombre_objeto(src)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.wm.obj_import(filepath=src, forward_axis='NEGATIVE_Z', up_axis='Y')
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
    bpy.ops.object.select_all(action='SELECT')
    bpy.ops.wm.obj_export(filepath=dst, forward_axis='NEGATIVE_Z', up_axis='Y', export_materials=False,
                          export_uv=True, export_normals=True, export_triangulated_mesh=True, apply_modifiers=True)
    # mismo nombre de objeto que el original y sin lineas de material
    with open(dst, encoding='utf-8') as f: lineas = f.readlines()
    fuera = []
    for l in lineas:
        if l.startswith(('mtllib', 'usemtl')): continue
        if l.startswith('o ') and nombre: l = f'o {nombre}\n'
        fuera.append(l)
    with open(dst, 'w', encoding='utf-8', newline='\n') as f: f.writelines(fuera)
    return dict(origen=src, antes=antes, despues=despues, ratio=round(ratio, 3))

argv = sys.argv[sys.argv.index('--') + 1:]
res = [procesar(argv[i], argv[i + 1], int(argv[i + 2])) for i in range(0, len(argv), 3)]
print('RESULTADO ' + json.dumps(res))
