# Unity: La Sala de los Retratos

Escape room en primera persona hecho con Unity 6 (URP) para el anuario de la clase. El jugador cae en una mazmorra
bajo el colegio, consigue los emblemas de las cuatro casas, libera a Dobby, junta las páginas del anuario y escapa.
Los retratos de las paredes son los alumnos: sus fotos y fichas vienen de la API del anuario.

Todo se trabaja **a mano en el editor**: la escena y los prefabs son la fuente de verdad. Los scripts de Python de
`Herramientas/` los generaron al principio y están retirados (ver [Herramientas retiradas](#herramientas-retiradas)).

## Primeros pasos

1. Instala **Unity 6000.3.24f1** desde Unity Hub (la versión exacta está en `ProjectSettings/ProjectVersion.txt`).
2. En Unity Hub: *Add > Add project from disk* y elige la carpeta `unity/` del repositorio (no la raíz).
3. La primera vez tarda varios minutos en importar. Los paquetes (URP, Input System…) se bajan solos.
4. Abre la escena `Assets/_Anuario/Escenas/Sala.unity`. Es la única y la que va en la build.
5. Pulsa **Play**. Sale el menú principal con la sala de fondo: *Nueva partida* empieza desde cero y *Continuar*
   sigue la partida guardada.

Para saltarte el menú al probar algo: en Play, *Anuario > Vista previa UI > Empezar partida (sin menú principal)*.

## Controles

| Acción | Teclado y ratón | Mando (Xbox / PlayStation) |
|---|---|---|
| Moverse / mirar | WASD / ratón | Stick izquierdo / stick derecho (la velocidad sigue a la inclinación) |
| Correr | Mayús | Pulsar el stick izquierdo (o inclinarlo a tope) |
| Saltar | Espacio | A / Cruz |
| Usar, hablar, coger | E | X / Cuadrado |
| Rayo, Lumos, Abrir | 1, 2, 3 para elegir y clic para lanzar | RT, Y / Triángulo, LT (cada botón lanza el suyo) |
| Pausa | Esc | Menú / Options |
| Cambiar la calidad gráfica | F1 | Select / Share |

La leyenda de controles se ve siempre abajo a la derecha y cambia sola entre teclado y mando. Todo está definido en
`Resources/Anuario.inputactions` y se puede consultar en el juego en *Ajustes > Controles*.

## Guardado

La partida se guarda sola en `PlayerPrefs` (emblemas, llaves derribadas, páginas, Dobby, tiempo jugado). Para
empezar de cero en el editor: *Anuario > Borrar progreso*. Los ajustes (gráficos, sonido, controles) se guardan aparte
y no se borran con eso.

## API del anuario (retratos)

Los retratos piden nombre, foto y ficha de cada alumno a la API. La dirección y el token van
**cifrados dentro del juego**: no se enseñan, no salen en el registro y no se pueden cambiar.

Para jugar en el editor o generar el juego, crea `unity/api.local.json` (no se sube a Git):

```json
{"url": "https://direccion-de-la-api", "token": "token-de-unity"}
```

También valen las variables `ANUARIO_API_URL` y `ANUARIO_API_TOKEN`. Al pulsar Play o *Build* el editor lo cifra en
`Resources/ApiSellada.bytes` (`Editor/SelladorApi.cs`); sin conexión válida, la build se detiene.

El cifrado evita leer el token abriendo los archivos, pero el juego necesita descifrarlo, así que alguien con
conocimientos podría llegar a él. Por eso el token de Unity **solo permite leer**. Si hay sospecha, cámbialo en
`API_TOKENS` del servidor y genera el juego otra vez.

**Sin conexión el juego funciona igual**: usa los retratos que guardó la última vez o un lienzo de repuesto.

## Tests

*Window > General > Test Runner > EditMode > Run All*. Están en `Assets/_Anuario/Tests/EditMode` (limpieza de los
textos que llegan de la API y cifrado de la conexión).

## Hacer una build

*File > Build Profiles*, plataforma **Windows**, comprueba que `Sala.unity` está en la lista de escenas y pulsa
*Build*. La primera vez tarda bastante por los shaders.

## Dónde está cada cosa (`Assets/_Anuario`)

| Carpeta | Qué hay |
|---|---|
| `Escenas/` | `Sala.unity` y sus datos de oclusión. |
| `Prefabs/Modulos/` | Un prefab por sala (`MOD_Vestibulo`, `MOD_Gryffindor`, …). |
| `Prefabs/Kit/` | Piezas sueltas: antorchas, retratos, rejas, cofres, emblemas, llaves, jaulas, el elfo, la salida… |
| `Scripts/` | El código, por tema (ver abajo). |
| `Editor/` | Menú **Anuario** del editor. |
| `Modelos/`, `Texturas/`, `Materiales/`, `Audio/`, `Shaders/` | Recursos (ver [Recursos y créditos](#recursos-y-créditos)). |
| `Resources/` | Lo que se carga por nombre: controles (`Anuario.inputactions`), conexión cifrada (`ApiSellada.bytes`, generada), fuentes, sonidos e iconos de la interfaz. |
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
- Al cargar la escena, cada cofre (menos `Cofre_Anuario`, que guarda el libro) recibe una página suelta por código.
  Añadir un cofre es añadir una página que hay que encontrar para poder coger el anuario.
- Las llaves aladas de cada casa abren la jaula de su emblema; colocar un emblema rompe una cadena de Dobby.
- Los controles están en `Resources/Anuario.inputactions` (teclado y mando): si añades una acción, ponle tecla y
  botón de mando.

## Recursos y créditos

### Modelos (`Assets/_Anuario/Modelos`)

Ordenados por uso, no por de dónde salen:

| Carpeta | Qué hay |
|---|---|
| `Arquitectura/` | `Salas/` (la malla de cada sala) y `Rocas/` (escombros de los derrumbes). |
| `Mobiliario/` | Mesas, estanterías, alacena, armero, cofre, atril, trono, altar, sarcófagos, cajas, barriles… |
| `Decoracion/` | Estatuas, armadura, emblemas, estandartes, tapiz, retrato, plantas, cristales, hongos… |
| `Iluminacion/` | Velas, antorcha, braseros, candelabros y el fuego. |
| `Jugador/` | Brazo con la varita. |

Cada modelo está en `<Categoria>/<nombre>/` con un `ORIGEN.txt` que dice de dónde sale (Tripo, Sketchfab, TRELLIS en
la IA local o hecho por código) y con qué texto se generó. Los créditos de Sketchfab están en `Modelos/CREDITOS.txt`.

### Sonidos (`Assets/_Anuario/Audio`)

Grabaciones CC0 de Kenney y OpenGameArt; el origen de cada una está en `Audio/CREDITOS.txt`. Los efectos cortos van en
`.wav` y las músicas y bucles largos en `.ogg`.

- Para cambiar un sonido, sustituye el archivo **manteniendo el nombre y su `.meta`** (la escena lo usa por su GUID).
- `Reja_Subir` / `Reja_Golpe`: reja levadiza, losa y cadenas. `Cofre_Abrir` / `Cofre_Cerrar`: cofres.
  `Fuego_Bucle`: antorchas, braseros y chimenea. `Goteo_Bucle`: cripta y bodega.
  `Viento_Galeria` / `Viento_Cripta`: fondo de cada sala. `Musica_*`: calma, tensión y final.
- No hay sonido de pasos (se quitó a propósito).

### Fuentes (`Resources/Fuentes`)

Licencia SIL Open Font License 1.1 (se pueden usar y distribuir con el juego; licencias en `OFL_*.txt`). Las usa
`Scripts/Interfaz/EstiloUI.cs`.

- **Cinzel** (títulos y botones): https://github.com/NDISCOVER/Cinzel
- **Open Sans** (textos): https://github.com/googlefonts/opensans

Los iconos de los mandos (`Resources/UI/Mandos`) son de Kenney Input Prompts, CC0 (`LICENCIA_Kenney_CC0.txt`).

### Texturas (`_texturas_origen` y `Assets/_Anuario/Texturas/CC0`)

Texturas PBR de [Poly Haven](https://polyhaven.com), licencia CC0, descargadas a 2K. Los originales se guardan en
`unity/_texturas_origen/` (no se suben); las copias que usa Unity están en `Assets/_Anuario/Texturas/CC0`.

| Textura | Autor | Tamaño real | Material |
|---|---|---|---|
| stone_wall_04 | Amal Kumar | 1,7 × 1,7 m | `M_Piedra` (muros) |
| medieval_blocks_03 | Rob Tuytel | 2,0 × 2,0 m | `M_Sillar` (pilares, nervios, molduras) |
| castle_brick_07 | Rob Tuytel | 2,5 × 2,5 m | `M_Boveda` (bóvedas) |
| medieval_red_brick | Rob Tuytel | 2,0 × 2,0 m | `M_Ladrillo` (bodega de Hufflepuff) |
| monastery_stone_floor | Amal Kumar | 1,8 × 1,8 m | `M_Losa` (suelos) |
| mossy_stone_wall | Amal Kumar | 2,0 × 2,0 m | `M_PiedraOscura` (cripta) |
| dark_rock | Amal Kumar | 2,4 × 2,4 m | `M_Roca` (escombros y rocas) |
| bark_brown_02 | Rob Tuytel | 1,0 × 1,0 m | `M_Raiz` (raíces de muros y bóvedas) |
| velour_velvet | colormass, Rico Cilliers | 0,28 × 0,28 m | `M_Terciopelo` (cortinas de los retratos) |
| brown_mud_rocks_01 | Rob Tuytel | 1,3 × 1,3 m | `M_TierraPatio` (patio del claustro) |

Mapas de cada una: color, normal OpenGL (la que usa Unity), rugosidad (pasada a suavidad para URP), oclusión y altura.

## Herramientas retiradas

Los scripts de Python de `Herramientas/` generaron la sala: la escena, los prefabs de `Prefabs/Kit` y
`Prefabs/Modulos`, las mallas de las salas, los materiales y los `.meta` de los modelos. **Desde diciembre de 2026
la sala se trabaja a mano** y lo que hay en el proyecto es lo que manda: volver a generar reescribiría la escena y los
prefabs enteros y se perdería lo hecho a mano, así que `modular.py` se niega a ejecutarse (solo arranca con
`--forzar`, y no hay que usarlo).

| Script | Qué hacía |
|---|---|
| `modular.py` | Montaba la escena y todos los prefabs (punto de entrada). |
| `salas.py`, `geo.py`, `piezas*.py`, `props.py` | Mallas de las salas, decorado y dónde va cada objeto. |
| `materiales.py`, `urpmats.py`, `tex.py`, `velo.py`, `mesh.py` | Texturas y materiales URP. |
| `importar_sketchfab.py`, `importar_tripo.py`, `modelos_trellis.py`, `rutas.py` | Importar modelos y en qué carpeta va cada uno. |
| `sonidos*.py`, `ui_*.py`, `grietas.py` | Sonidos CC0, texturas de la interfaz y atlas de grietas. |

Los de importación (`importar_sketchfab.py`, `importar_tripo.py`, `urpmats.py`) escriben solo en la carpeta del modelo
que se les pasa (`py -3 importar_sketchfab.py <nombre>`), así que sirven para traer un modelo nuevo; después el prefab
se monta a mano. *Anuario > Detalle de modelos* lee `Herramientas/detalle.json`.

## Qué no se sube

`Packages/manifest.json` y `packages-lock.json` (llevan paquetes que solo existen en un PC), `_capturas/`,
`_descargas_sketchfab/`, `_descargas_ui/` y `_texturas_origen/`.
