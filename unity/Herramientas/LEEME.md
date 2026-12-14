# Herramientas (retiradas)

Estos scripts de Python generaron la sala del anuario: la escena `Sala.unity`, los prefabs de `Prefabs/Kit` y
`Prefabs/Modulos`, las mallas de las salas, los materiales y los .meta de los modelos.

**Desde diciembre de 2026 la sala se trabaja a mano en Unity** y lo que hay en el proyecto es lo que manda.
Volver a generar reescribiría la escena y los prefabs enteros y se perdería todo lo hecho a mano, así que
`modular.py` se niega a ejecutarse (solo arranca con `--forzar`, y no hay que usarlo).

Se quedan como referencia de cómo se hizo cada cosa:

| Script | Qué hacía |
|---|---|
| `modular.py` | Montaba la escena y todos los prefabs (punto de entrada). |
| `salas.py`, `geo.py`, `piezas*.py`, `props.py` | Mallas de las salas, decorado y dónde va cada objeto. |
| `materiales.py`, `urpmats.py`, `tex.py`, `velo.py`, `mesh.py` | Texturas y materiales URP. |
| `importar_sketchfab.py`, `importar_tripo.py`, `modelos_trellis.py`, `rutas.py` | Importar modelos y en qué carpeta va cada uno. |
| `sonidos*.py`, `ui_*.py`, `grietas.py` | Sonidos CC0, texturas de la interfaz y atlas de grietas. |

Los scripts de importación (`importar_sketchfab.py`, `importar_tripo.py`, `urpmats.py`) escriben solo en la carpeta
del modelo que se les pasa (`py -3 importar_sketchfab.py <nombre>`), así que se pueden seguir usando para traer un
modelo nuevo. Después, el prefab se monta a mano
(ver `unity/LEEME.md`).
