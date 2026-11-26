"""Raices que bajan por muros y bovedas (catacumbas): varias variantes hechas con curvas en Blender.
Uso: & "C:\\Program Files\\Blender Foundation\\Blender 5.3\\blender.exe" -b --factory-startup -P blender_raices.py -- <carpeta_salida>
Cada raiz cuelga desde y=0 hacia abajo (unos 3 m), pegada a un plano z=0 (la cara del muro) y con ramas.
Salida: raiz_00..raiz_03.obj con UV a lo largo (para una textura de corteza)."""
import bpy, sys, os, math, random
from mathutils import Vector, noise

def raiz(semilla, largo=3.2):
    random.seed(semilla)
    curva = bpy.data.curves.new(f'raiz_{semilla}', 'CURVE'); curva.dimensions = '3D'
    curva.bevel_depth = 0.035; curva.bevel_resolution = 2; curva.use_fill_caps = True
    curva.resolution_u = 6
    def tramo(p0, dirx, largo_, grosor, nivel):
        sp = curva.splines.new('NURBS'); n = 7; sp.points.add(n - 1)
        p = Vector(p0)
        for i in range(n):
            t = i / (n - 1)
            sp.points[i].co = (p.x, p.y, p.z, 1.0)
            sp.points[i].radius = grosor * (1.0 - 0.85 * t)
            paso = largo_ / (n - 1)
            p = p + Vector((dirx * paso * 0.35 + noise.noise(p * 2 + Vector((semilla, 0, 0))) * 0.25 * paso,
                            abs(noise.noise(p * 3)) * 0.04, -paso))
            p.y = min(max(p.y, 0.0), 0.06)              # pegada al muro (y = fuera del muro en Blender)
            if nivel < 2 and i in (2, 4) and random.random() < 0.7:
                tramo(p.copy(), random.choice((-1, 1)) * random.uniform(0.6, 1.4), largo_ * random.uniform(0.35, 0.55), grosor * 0.55, nivel + 1)
        sp.use_endpoint_u = True
    tramo((0, 0.02, 0), random.uniform(-0.4, 0.4), largo, 1.6, 0)
    o = bpy.data.objects.new(f'raiz_{semilla}', curva); bpy.context.collection.objects.link(o)
    bpy.context.view_layer.objects.active = o; o.select_set(True)
    bpy.ops.object.convert(target='MESH')
    o = bpy.context.object
    bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT')
    bpy.ops.uv.smart_project(angle_limit=math.radians(70), island_margin=0.01)
    bpy.ops.object.mode_set(mode='OBJECT')
    return o

salida = sys.argv[sys.argv.index('--') + 1]; os.makedirs(salida, exist_ok=True)
res = []
for i in range(4):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    o = raiz(i + 1, largo=random.uniform(2.4, 3.4))
    bpy.ops.object.select_all(action='DESELECT'); o.select_set(True)
    # en Blender el muro es el plano y=0 y la raiz sale hacia +y; al exportar con forward -Z, up Y: y(Blender) -> -z(OBJ)
    bpy.ops.wm.obj_export(filepath=os.path.join(salida, f'raiz_{i:02d}.obj'), export_selected_objects=True, export_materials=False,
                          export_uv=True, export_normals=True, forward_axis='NEGATIVE_Z', up_axis='Y')
    res.append((f'raiz_{i:02d}', len(o.data.polygons)))
print('RESULTADO', res)
