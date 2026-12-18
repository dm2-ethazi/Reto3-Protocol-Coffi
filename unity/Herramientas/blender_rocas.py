"""Genera con Blender una coleccion de rocas y sillares rotos (no cajas) para los escombros de la mazmorra.
Uso:  & "C:\\Program Files\\Blender Foundation\\Blender 5.3\\blender.exe" -b --factory-startup -P blender_rocas.py -- <carpeta_salida>
Salida: roca_00..roca_09.obj (piedra natural) y sillar_00..sillar_05.obj (bloques tallados partidos), ~1 m, base plana en y=0,
con UV (proyeccion inteligente) y normales suavizadas por angulo. salas.py los carga con geo.cargar_obj()."""
import bpy, bmesh, sys, os, math, random
from mathutils import Vector, noise

def limpiar():
    bpy.ops.wm.read_factory_settings(use_empty=True)

def aplicar(o, tipo, **k):
    m = o.modifiers.new(tipo, tipo)
    for a, v in k.items(): setattr(m, a, v)
    bpy.context.view_layer.objects.active = o; bpy.ops.object.modifier_apply(modifier=m.name)

def asentar(o, corte=0.18):
    """Aplana la base (para que apoye en el suelo) y la deja en y=0 (z=0 en Blender)."""
    me = o.data; zs = [v.co.z for v in me.vertices]; zmin, zmax = min(zs), max(zs)
    zc = zmin + (zmax - zmin) * corte
    for v in me.vertices:
        if v.co.z < zc: v.co.z = zc
    for v in me.vertices: v.co.z -= zc
    # centrado en planta
    cx = sum(v.co.x for v in me.vertices) / len(me.vertices); cy = sum(v.co.y for v in me.vertices) / len(me.vertices)
    for v in me.vertices: v.co.x -= cx; v.co.y -= cy

def uv_y_suavizado(o):
    bpy.context.view_layer.objects.active = o; o.select_set(True)
    bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT')
    bpy.ops.uv.smart_project(angle_limit=math.radians(60), island_margin=0.02)
    bpy.ops.object.mode_set(mode='OBJECT')
    bpy.ops.object.shade_smooth_by_angle(angle=math.radians(35))

def exportar(o, ruta):
    bpy.ops.object.select_all(action='DESELECT'); o.select_set(True); bpy.context.view_layer.objects.active = o
    bpy.ops.wm.obj_export(filepath=ruta, export_selected_objects=True, export_materials=False, export_uv=True,
                          export_normals=True, forward_axis='NEGATIVE_Z', up_axis='Y', apply_modifiers=True)

def roca(semilla, tris):
    random.seed(semilla)
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=5, radius=0.5)
    o = bpy.context.object
    o.scale = (random.uniform(0.8, 1.25), random.uniform(0.7, 1.1), random.uniform(0.45, 0.8))
    bpy.ops.object.transform_apply(scale=True)
    off = Vector((semilla * 7.31, semilla * 3.17, semilla * 1.93))
    for v in o.data.vertices:
        p = v.co.copy(); d = p.normalized()
        n = noise.fractal(p * 2.3 + off, 0.55, 2.0, 5) * 0.16 + noise.noise(p * 7 + off) * 0.025
        v.co = p + d * n
    # caras de fractura: unos cuantos cortes planos
    bm = bmesh.new(); bm.from_mesh(o.data)
    for _ in range(random.randint(2, 4)):
        nrm = Vector((random.uniform(-1, 1), random.uniform(-1, 1), random.uniform(-0.2, 1))).normalized()
        co = nrm * random.uniform(0.18, 0.32)
        bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=co, plane_no=nrm, clear_outer=True)
        r = bmesh.ops.contextual_create(bm, geom=[e for e in bm.edges if e.is_boundary])
    bm.to_mesh(o.data); bm.free()
    retopo(o, 0.035, 0.018, off, tris)
    asentar(o)
    uv_y_suavizado(o)
    return o

def retopo(o, voxel, grano, off, tris):
    """Malla uniforme (remesh), aristas algo gastadas, grano fino de piedra y reduccion limpia a 'tris'."""
    aplicar(o, 'REMESH', mode='VOXEL', voxel_size=voxel)
    aplicar(o, 'SMOOTH', factor=0.5, iterations=3)
    o.data.update()
    for v in o.data.vertices:
        v.co += v.normal * (noise.fractal(v.co * 11 + off, 0.6, 2.0, 3) * grano)
    aplicar(o, 'DECIMATE', decimate_type='COLLAPSE', ratio=min(1.0, tris / max(1, len(o.data.polygons) * 2)), use_collapse_triangulate=True)

def sillar(semilla, tris):
    """Bloque tallado partido: caja biselada con esquinas desconchadas y un lado roto."""
    random.seed(1000 + semilla)
    bpy.ops.mesh.primitive_cube_add(size=1.0)
    o = bpy.context.object
    o.scale = (random.uniform(0.55, 0.75), random.uniform(0.3, 0.45), random.uniform(0.25, 0.38))
    bpy.ops.object.transform_apply(scale=True)
    aplicar(o, 'BEVEL', width=0.025, segments=2, limit_method='NONE')
    aplicar(o, 'SUBSURF', levels=2, subdivision_type='SIMPLE')
    off = Vector((semilla * 5.7, semilla * 2.3, 0))
    for v in o.data.vertices:                      # desgaste leve de la superficie
        v.co += v.normal * (noise.noise(v.co * 6 + off) * 0.012)
    bm = bmesh.new(); bm.from_mesh(o.data)
    # lado roto: corte inclinado con ruido
    nrm = Vector((random.choice((-1, 1)), random.uniform(-0.4, 0.4), random.uniform(-0.3, 0.3))).normalized()
    bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=nrm * random.uniform(0.12, 0.22), plane_no=nrm, clear_outer=True)
    bmesh.ops.contextual_create(bm, geom=[e for e in bm.edges if e.is_boundary])
    # esquinas desconchadas
    for _ in range(random.randint(2, 4)):
        c = Vector((random.choice((-1, 1)) * 0.3, random.choice((-1, 1)) * 0.2, random.choice((-1, 1)) * 0.17))
        nrm = c.normalized()
        bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=c * random.uniform(0.75, 0.9), plane_no=nrm, clear_outer=True)
        bmesh.ops.contextual_create(bm, geom=[e for e in bm.edges if e.is_boundary])
    bm.to_mesh(o.data); bm.free()
    retopo(o, 0.022, 0.008, off, tris)
    asentar(o, corte=0.02)
    uv_y_suavizado(o)
    return o

salida = sys.argv[sys.argv.index('--') + 1]; os.makedirs(salida, exist_ok=True)
hechos = []
for i in range(10):
    limpiar(); o = roca(i + 1, 320); exportar(o, os.path.join(salida, f'roca_{i:02d}.obj')); hechos.append((f'roca_{i:02d}', len(o.data.polygons)))
for i in range(6):
    limpiar(); o = sillar(i + 1, 260); exportar(o, os.path.join(salida, f'sillar_{i:02d}.obj')); hechos.append((f'sillar_{i:02d}', len(o.data.polygons)))
print('RESULTADO', hechos)
