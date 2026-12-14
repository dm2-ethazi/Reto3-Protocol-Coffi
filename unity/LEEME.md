# Unity: la sala del anuario

Escape room en primera persona (Unity 6, URP). Escena única: `Assets/_Anuario/Escenas/Sala.unity`.
Todo se trabaja **a mano en el editor**: la escena y los prefabs son la fuente de verdad. Los scripts de Python de
`Herramientas/` los generaron al principio y están retirados (ver `Herramientas/LEEME.md`).

## Dónde está cada cosa (`Assets/_Anuario`)

| Carpeta | Qué hay |
|---|---|
| `Escenas/` | `Sala.unity` y sus datos de oclusión. |
| `Prefabs/Modulos/` | Un prefab por sala (`MOD_Vestibulo`, `MOD_Gryffindor`, …). |
| `Prefabs/Kit/` | Piezas sueltas: antorchas, retratos, rejas, cofres, emblemas, llaves, jaulas, el elfo, la salida… |
| `Scripts/` | El código, por tema (ver abajo). |
| `Editor/` | Menú **Anuario** del editor. |
| `Modelos/`, `Texturas/`, `Materiales/`, `Audio/`, `Shaders/` | Recursos. Créditos en `Modelos/CREDITOS.txt` y `Audio/CREDITOS.txt`. |
| `Resources/` | Lo que se carga por nombre: controles (`Anuario.inputactions`), API (`ApiAnuario.json`), fuentes, sonidos e iconos de la interfaz. |
| `Datos/` | `IndiceAnuario.asset`: el índice del anuario del atril. |

### Scripts

| Carpeta | Qué hace |
|---|---|
| `Jugador/` | Movimiento (`ControladorPrimeraPersona`), entrada de teclado y mando (`Entrada`), menús de pausa y ajustes. |
| `Magia/` | Hechizos (Rayo, Lumos, Abrir) y el brazo con la varita. |
| `Interaccion/` | Todo lo que se usa con E: retratos, atril, cofres, rejas, nota, bola de cristal, páginas, emblemas… |
| `Juego/` | Reglas de la partida: `Progreso` (guardado, objetivos, HUD), llaves aladas, jaulas, el elfo, la salida, menú principal. |
| `Ambiente/` | Fuego, niebla, agua, luces que parpadean, sonido y música. |
| `Api/` | Conexión con la API del anuario y caché de retratos (el juego funciona sin conexión). |
| `Interfaz/` | Estilo de la interfaz y nombres de botones de cada mando. |

## Cómo está montada la escena

```
Sala
├── Directional Light, Global Volume
├── Entorno
│   └── una sala por módulo (instancias de Prefabs/Modulos/MOD_*)
│       ├── Arquitectura   mallas de muros, bóvedas y suelos (estáticas)
│       ├── Decorado       muebles y objetos (instancias de Prefabs/Kit)
│       ├── Luces, Rejas, Niebla, Sonido
├── Ambiente
└── Jugador (con la Main Camera)
```

## Trabajar a mano

- **Cambiar un valor (velocidad, luz, sonido…):** selecciona el objeto y cámbialo en el inspector. Pasa el ratón por
  encima del campo para ver qué hace.
- **Cambiar algo de todas las copias de una pieza** (todas las antorchas, por ejemplo): abre el prefab de
  `Prefabs/Kit` y cámbialo ahí, o cámbialo en una copia de la escena y usa *Overrides > Apply All*.
- **Cambiar una sala:** edítala en la escena. Si quieres que el cambio quede en el prefab `MOD_*`, aplica los overrides.
- **Añadir un objeto:** arrastra el prefab de `Prefabs/Kit` dentro del `Decorado` de su sala.
- **Añadir un modelo nuevo:** mételo en `Modelos/<Categoria>/<nombre>/` con un `ORIGEN.txt` que diga de dónde sale
  (solo licencias CC0, CC-BY o CC-BY-NC, con su crédito en `Modelos/CREDITOS.txt`), haz un prefab en `Prefabs/Kit` y colócalo.
- **Después de mover muros o salas:** menú *Anuario > Preparar escena (estáticos y oclusión)*. Marca la arquitectura
  como estática y vuelve a hornear la oclusión (sin eso se dibujan salas que no se ven y baja el rendimiento).

## Menú Anuario

| Opción | Para qué |
|---|---|
| Preparar escena (estáticos y oclusión) | Después de cambiar la arquitectura. Guarda la escena. |
| Comprobar apoyos | Detecta objetos que flotan o se hunden más de 2 cm y los deja seleccionados. |
| Medir rendimiento (Play) | En Play: recorre las salas y guarda FPS, triángulos y capturas en `_capturas`. |
| Informe de polígonos, Fichas de modelos | Revisar el peso y el aspecto de los modelos. |
| Detalle de modelos | Pone relieve de detalle a los materiales de los modelos de TRELLIS (se puede repetir). |
| Borrar progreso | Empieza la partida desde cero (borra el guardado). |
| Vista previa UI | Abre en Play un menú o una pantalla concreta para probarla. |

## Reglas del juego (para no romperlas)

- Hay que conseguir los 4 emblemas, ir a ver a Dobby para liberarlo, juntar todas las páginas sueltas, coger el
  anuario del atril, leer la última página y salir por la cripta. `Juego/Progreso.cs` lleva el orden y el guardado.
- Cada cofre normal guarda una página: si añades o quitas cofres, revisa que el número de páginas siga cuadrando.
- Los controles están en `Resources/Anuario.inputactions` (teclado y mando).

## Qué no se sube

`Packages/manifest.json` y `packages-lock.json` (llevan paquetes que solo existen en un PC), `_capturas/`,
`_descargas_sketchfab/` y `_descargas_ui/`.
