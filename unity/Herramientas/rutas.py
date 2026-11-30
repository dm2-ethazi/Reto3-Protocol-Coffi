"""Donde vive cada modelo en Assets/_Anuario/Modelos. Se ordenan por uso, no por de donde salen:
  Arquitectura/  muros, suelos, columnas (raiz), Salas/ (mallas de cada sala) y Rocas/ (escombros de derrumbes)
  Mobiliario/    muebles: mesas, estanterias, cofres, tronos, sarcofagos...
  Decoracion/    objetos de adorno: estatuas, tapices, retratos, plantas, cristales...
  Iluminacion/   velas, antorchas, braseros, candelabros y el fuego
  Jugador/       el brazo con la varita
Cada modelo va en su carpeta Modelos/<Categoria>/<nombre>/ con un ORIGEN.txt (fuente y licencia).
Los creditos de Sketchfab estan tambien juntos en Modelos/CREDITOS.txt."""
import os

AQUI = os.path.dirname(os.path.abspath(__file__))
MODELOS = os.path.normpath(os.path.join(AQUI, '..', 'Assets', '_Anuario', 'Modelos')).replace('\\', '/')
CATEGORIAS = ('Arquitectura', 'Mobiliario', 'Decoracion', 'Iluminacion', 'Jugador')

TRIPO = 'Tripo AI (Smart Mesh P1.0 + Texture), generado por el equipo'
TRELLIS = 'TRELLIS.2 en la IA local del equipo (Herramientas/modelos_trellis.py, exportado con blender_trellis.py)'
PROPIO = 'Hecho por codigo en Herramientas ({}), sin recursos de terceros'

# nombre de carpeta -> (categoria, origen)
MODELO = {
    # mobiliario
    'estanteria_libros': ('Mobiliario', TRIPO), 'estante_pociones': ('Mobiliario', TRIPO), 'puerta_madera': ('Mobiliario', TRIPO),
    'reja_ala': ('Mobiliario', TRIPO),
    'cofre': ('Mobiliario', 'Sketchfab (ver CREDITOS.txt)'), 'atril': ('Mobiliario', 'Sketchfab (ver CREDITOS.txt)'),
    'sarcofago': ('Mobiliario', 'Sketchfab (ver CREDITOS.txt)'),
    'cajas': ('Mobiliario', TRELLIS), 'barriles': ('Mobiliario', TRELLIS), 'trono': ('Mobiliario', TRELLIS),
    # decoracion
    'estandarte_casa': ('Decoracion', TRIPO), 'escombros': ('Decoracion', TRIPO), 'cadenas': ('Decoracion', TRIPO),
    'caldero': ('Decoracion', TRIPO),
    'emblema_casa': ('Decoracion', TRELLIS), 'estatua_caballero': ('Decoracion', TRELLIS),
    'retrato': ('Decoracion', PROPIO.format('piezas.py: marco y lienzo; velo.py: cortina')),
    # iluminacion
    'brasero': ('Iluminacion', TRIPO), 'candelabro': ('Iluminacion', TRIPO), 'candelabro_pie': ('Iluminacion', TRIPO),
    'antorcha': ('Iluminacion', PROPIO.format('piezas.py: antorcha')),
    'fuego': ('Iluminacion', PROPIO.format('piezas.py: llamas (las anima el shader Anuario/LlamaVela y FuegoParticulas)')),
    # jugador
    'brazo_varita': ('Jugador', TRELLIS + '; se le quito la varita gorda para poner la tallada'),
    'varita': ('Jugador', PROPIO.format('piezas.py: varita')),
}

# piezas hechas por codigo (SM_*) que aun se usan -> carpeta donde se guardan
PIEZA = {
    'SM_Antorcha': 'antorcha', 'SM_Marco': 'retrato', 'SM_Lienzo': 'retrato', 'SM_Velo': 'retrato', 'SM_Varita': 'varita',
    'SM_Llamas': 'fuego', 'SM_Llamas_Frias': 'fuego', 'SM_Fuego_Hogar': 'fuego',
}

def carpeta(nombre):
    """Ruta relativa a Assets/_Anuario de la carpeta del modelo ('Modelos/Mobiliario/cofre')."""
    return f'Modelos/{MODELO[nombre][0]}/{nombre}'

def carpeta_pieza(sm):
    """Carpeta de una pieza hecha por codigo (SM_*): la de su modelo si esta en PIEZA, si no Arquitectura."""
    return carpeta(PIEZA[sm]) if sm in PIEZA else 'Modelos/Arquitectura'

def origenes(base_assets):
    """Escribe ORIGEN.txt en cada carpeta de modelo (tambien las de TRELLIS de modelos_trellis.py)."""
    import modelos_trellis
    todos = dict(MODELO)
    for sm, (cat, texto, _, _) in modelos_trellis.MODELOS.items():
        todos.setdefault(sm[3:].lower(), (cat, TRELLIS))
    for n, (cat, origen) in todos.items():
        d = f'{base_assets}/Modelos/{cat}/{n}'
        if not os.path.isdir(d): continue
        txt = f'Modelo: {n}\nCategoria: {cat}\nOrigen: {origen}\n'
        for sm, (c2, texto, _, _) in modelos_trellis.MODELOS.items():
            if sm[3:].lower() == n: txt += f'Texto usado para generarlo: {texto}\n'
        p = f'{d}/ORIGEN.txt'
        if not os.path.exists(p) or open(p, encoding='utf-8').read() != txt:
            open(p, 'w', encoding='utf-8', newline='\n').write(txt)
