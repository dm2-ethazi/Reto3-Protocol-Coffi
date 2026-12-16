"""
Imágenes de los mandos para Ajustes > Controles: silueta de cada mando y los iconos de sus botones.

Origen: "Input Prompts" de Kenney (CC0, https://kenney.nl/assets/input-prompts), descargado en unity/_descargas_ui/ip
(no se sube). Uso (desde unity/Herramientas):  python ui_mandos.py   (necesita pymupdf y pillow)

Escribe Assets/_Anuario/Resources/UI/Mandos/<Familia>/:
- Mando.png: silueta blanca del mando vista de frente, 1024x1024 (el SVG de 64x64 a 16x). EstiloUI la tiñe.
- <clave>.png: icono de cada botón (128x128), con las claves que usa ControlesMando.cs
  (sur, este, oeste, norte, start, select, lb, rb, lt, rt, stick_l, stick_r, l3, r3, cruceta).
"""
import io
import os
import pymupdf
from PIL import Image

AQUI = os.path.dirname(os.path.abspath(__file__))
IP = os.path.normpath(os.path.join(AQUI, "..", "_descargas_ui", "ip"))
SALIDA = os.path.normpath(os.path.join(AQUI, "..", "Assets", "_Anuario", "Resources", "UI", "Mandos"))

FAMILIAS = {
    "Xbox": ("Xbox Series", "controller_xboxseries", {
        "sur": "xbox_button_a", "este": "xbox_button_b", "oeste": "xbox_button_x", "norte": "xbox_button_y",
        "start": "xbox_button_menu", "select": "xbox_button_view", "lb": "xbox_lb", "rb": "xbox_rb",
        "lt": "xbox_lt", "rt": "xbox_rt", "stick_l": "xbox_stick_l", "stick_r": "xbox_stick_r",
        "l3": "xbox_stick_l_press", "r3": "xbox_stick_r_press", "cruceta": "xbox_dpad"}),
    "PlayStation": ("PlayStation Series", "controller_playstation5", {
        "sur": "playstation_button_cross", "este": "playstation_button_circle", "oeste": "playstation_button_square",
        "norte": "playstation_button_triangle", "start": "playstation5_button_options", "select": "playstation5_button_create",
        "lb": "playstation_trigger_l1", "rb": "playstation_trigger_r1", "lt": "playstation_trigger_l2", "rt": "playstation_trigger_r2",
        "stick_l": "playstation_stick_l", "stick_r": "playstation_stick_r", "l3": "playstation_button_l3",
        "r3": "playstation_button_r3", "cruceta": "playstation_dpad"}),
    "Switch": ("Nintendo Switch", "controller_switch_pro", {
        # en Switch el botón de abajo es la B y el de la derecha la A (al revés que Xbox)
        "sur": "switch_button_b", "este": "switch_button_a", "oeste": "switch_button_y", "norte": "switch_button_x",
        "start": "switch_button_plus", "select": "switch_button_minus", "lb": "switch_button_l", "rb": "switch_button_r",
        "lt": "switch_button_zl", "rt": "switch_button_zr", "stick_l": "switch_stick_l", "stick_r": "switch_stick_r",
        "l3": "switch_stick_l_press", "r3": "switch_stick_r_press", "cruceta": "switch_dpad"}),
}


def svg_a_png(ruta, escala):
    doc = pymupdf.open(ruta)
    pix = doc[0].get_pixmap(matrix=pymupdf.Matrix(escala, escala), alpha=True)
    return Image.open(io.BytesIO(pix.tobytes("png"))).convert("RGBA")


def main():
    for familia, (carpeta, mando, botones) in FAMILIAS.items():
        destino = os.path.join(SALIDA, familia)
        os.makedirs(destino, exist_ok=True)
        svg_a_png(os.path.join(IP, carpeta, "Vector", mando + ".svg"), 16).save(os.path.join(destino, "Mando.png"))
        for clave, nombre in botones.items():
            png = os.path.join(IP, carpeta, "Double", nombre + ".png")
            if not os.path.exists(png):
                print("  falta", png)
                continue
            Image.open(png).convert("RGBA").save(os.path.join(destino, clave + ".png"))
        print(familia, "ok")


if __name__ == "__main__":
    main()
