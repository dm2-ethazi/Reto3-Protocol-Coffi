using System;
using System.Collections.Generic;
using System.Linq;
using Anuario.Interfaz;
using Anuario.Juego;
using UnityEngine;
using UnityEngine.InputSystem;

namespace Anuario.Jugador
{
    /// <summary>
    /// Menú de ajustes como el de cualquier juego de PC: pestañas (Pantalla, Gráficos, Controles, Sonido), cada opción
    /// con su selector ◀ valor ▶ o su barra, y a la derecha qué hace la opción y cuánto cuesta. Los cambios se
    /// preparan y se aplican con "Aplicar"; si se sale con cambios pendientes pregunta. Al cambiar la pantalla
    /// (resolución o modo) pide confirmarla en 15 s o vuelve a la anterior.
    /// Lo abre <see cref="MenuPausa"/>; también dibuja el contador de FPS si está activado.
    /// </summary>
    public class MenuAjustes : MonoBehaviour
    {
        /// <summary>Pestañas de los ajustes.</summary>
        private enum Pestana { Pantalla, Graficos, Controles, Sonido, Accesibilidad }
        private static string[] NombresPestana => new[] { Idioma.T("Pantalla", "Display"), Idioma.T("Gráficos", "Graphics"), Idioma.T("Controles", "Controls"), Idioma.T("Sonido", "Sound"), Idioma.T("Accesibilidad", "Accessibility") };

        /// <summary>Una fila del menú: cómo se lee y se cambia, y su ayuda.</summary>
        private class Opcion
        {
            public string nombre, ayuda, coste;
            public Func<AjustesJuego.Valores, string[]> valores;           // selector: lista de valores
            public Func<AjustesJuego.Valores, int> leer;
            public Action<AjustesJuego.Valores, int> escribir;
            public float min, max; public Func<float, string> formato;     // barra
            public Func<AjustesJuego.Valores, float> leerF;
            public Action<AjustesJuego.Valores, float> escribirF;
            public bool grafica;                                            // al tocarla, el preajuste pasa a Personalizada
            public bool EsBarra => leerF != null;
        }

        public bool Abierto { get; private set; }
        /// <summary>Fotograma en que se cerró (para que el mismo Esc no cierre también la pausa).</summary>
        public int FrameCierre { get; private set; } = -1;
        private Action alCerrar;
        private Pestana pestana;
        private AjustesJuego.Valores editando;
        private Opcion resaltada;
        private Vector2 scroll;
        private int foco;               // fila elegida con el mando o las flechas
        private bool preguntarSalir;
        // confirmación de pantalla (solo fuera del editor)
        private AjustesJuego.Valores pantallaAnterior;
        private float confirmarHasta;
        // contador de FPS
        private float fpsSuave, msSuave;

        private Dictionary<Pestana, List<Opcion>> opciones;
        private List<(int w, int h)> resoluciones;
        private GUIStyle sAyudaTituloCentro, sCosteCentro, sTablaCab, sTabla, sTitulo, sPestana, sPestanaSel, sFila, sFilaSel, sValor, sFlecha, sAyudaTitulo, sAyuda, sCoste, sBoton, sFps;
        private Texture2D tFondo, tFila, tFilaSel, tOro, tBarra, tBarraLlena;
        private int altoEstilos;

        private static readonly Color Oro = EstiloUI.Oro, Texto = EstiloUI.Tinta, Apagado = EstiloUI.Apagado;

        // ------------------------------------------------------------------ abrir y cerrar
        /// <summary>Abre los ajustes y guarda la acción que se ejecuta al cerrarlos.</summary>
        public void Abrir(Action cerrado)
        {
            alCerrar = cerrado;
            editando = AjustesJuego.Actual.Copia();
            Abierto = true; preguntarSalir = false; scroll = Vector2.zero;
            if (opciones == null || idiomaOpciones != Idioma.Actual) CrearOpciones();
        }

        private bool HayCambios => editando != null && !editando.Igual(AjustesJuego.Actual);

        /// <summary>Vuelve atrás y pregunta si hay cambios sin aplicar.</summary>
        private void Volver()
        {
            if (HayCambios) { preguntarSalir = true; return; }
            Cerrar();
        }

        /// <summary>Cierra los ajustes.</summary>
        private void Cerrar()
        {
            Abierto = false; preguntarSalir = false; FrameCierre = Time.frameCount;
            alCerrar?.Invoke();
        }

        /// <summary>Aplica los cambios.</summary>
        private void Aplicar()
        {
            var antes = AjustesJuego.Actual.Copia();
            bool pantalla = antes.modoPantalla != editando.modoPantalla || antes.ancho != editando.ancho || antes.alto != editando.alto;
            AjustesJuego.Aplicar(editando);
            editando = AjustesJuego.Actual.Copia();
            if (pantalla && !Application.isEditor) { pantallaAnterior = antes; confirmarHasta = Time.unscaledTime + 15f; }
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            float dt = Time.unscaledDeltaTime;
            if (dt > 0f) { fpsSuave = Mathf.Lerp(fpsSuave <= 0f ? 1f / dt : fpsSuave, 1f / dt, 0.05f); msSuave = 1000f / Mathf.Max(fpsSuave, 1f); }

            if (pantallaAnterior != null && Time.unscaledTime > confirmarHasta)   // no ha confirmado: se vuelve a la pantalla de antes
            {
                var v = AjustesJuego.Actual.Copia();
                v.modoPantalla = pantallaAnterior.modoPantalla; v.ancho = pantallaAnterior.ancho; v.alto = pantallaAnterior.alto;
                pantallaAnterior = null; AjustesJuego.Aplicar(v); editando = AjustesJuego.Actual.Copia();
            }
            if (pantallaAnterior != null)                       // ¿mantener la pantalla? A sí, B no
            {
                if (Entrada.Aceptar) pantallaAnterior = null; else if (Entrada.Volver) confirmarHasta = 0f;
                return;
            }
            if (!Abierto) return;
            if (preguntarSalir)                                 // cambios sin aplicar: A aplicar, X descartar, B seguir
            {
                if (Entrada.Aceptar) { Aplicar(); if (pantallaAnterior == null) Cerrar(); else preguntarSalir = false; }
                else if (Entrada.BotonRestablecer) { editando = AjustesJuego.Actual.Copia(); Cerrar(); }
                else if (Entrada.Volver) preguntarSalir = false;
                return;
            }
            if (Entrada.Volver) { Volver(); return; }
            if (Entrada.PestanaAnterior) { pestana = (Pestana)(((int)pestana + 4) % 5); foco = 0; scroll = Vector2.zero; }
            if (Entrada.PestanaSiguiente) { pestana = (Pestana)(((int)pestana + 1) % 5); foco = 0; scroll = Vector2.zero; }
            if (Entrada.BotonAplicar && HayCambios) Aplicar();
            if (Entrada.BotonRestablecer) Restablecer();
            // filas con la cruceta o el stick: arriba/abajo elige, izquierda/derecha cambia el valor
            var lista = opciones[pestana];
            var nav = Entrada.Navegar();
            if (nav.y != 0) { foco = (foco - nav.y + lista.Count) % lista.Count; resaltada = lista[foco]; }
            if (nav.x != 0)
            {
                var o = lista[Mathf.Clamp(foco, 0, lista.Count - 1)]; resaltada = o;
                if (o.EsBarra) o.escribirF(editando, Mathf.Clamp(o.leerF(editando) + nav.x * (o.max - o.min) * 0.05f, o.min, o.max));
                else Cambiar(o, nav.x);
            }
            if (Entrada.Aceptar && !lista[Mathf.Clamp(foco, 0, lista.Count - 1)].EsBarra) Cambiar(lista[foco], 1);
        }

        // ------------------------------------------------------------------ opciones
        private static string[] SiNo => new[] { Idioma.T("Desactivado", "Off"), Idioma.T("Activado", "On") };

        /// <summary>Crea una opción que se elige de una lista de valores.</summary>
        private static Opcion Selector(string nombre, string ayuda, string coste, Func<AjustesJuego.Valores, string[]> valores,
            Func<AjustesJuego.Valores, int> leer, Action<AjustesJuego.Valores, int> escribir, bool grafica = false) =>
            new Opcion { nombre = nombre, ayuda = ayuda, coste = coste, valores = valores, leer = leer, escribir = escribir, grafica = grafica };

        /// <summary>Crea una opción que se ajusta con una barra entre un mínimo y un máximo.</summary>
        private static Opcion Barra(string nombre, string ayuda, string coste, float min, float max, Func<float, string> formato,
            Func<AjustesJuego.Valores, float> leer, Action<AjustesJuego.Valores, float> escribir) =>
            new Opcion { nombre = nombre, ayuda = ayuda, coste = coste, min = min, max = max, formato = formato, leerF = leer, escribirF = escribir };

        private Idioma.Lengua idiomaOpciones;

        /// <summary>Crea las opciones de cada pestaña.</summary>
        private void CrearOpciones()
        {
            idiomaOpciones = Idioma.Actual;
            resoluciones = Screen.resolutions.Select(r => (r.width, r.height)).Distinct().OrderByDescending(r => r.width * 10000 + r.height).ToList();
            string[] Res(AjustesJuego.Valores v) => new[] { Idioma.T("Escritorio", "Desktop") }.Concat(resoluciones.Select(r => $"{r.w} × {r.h}")).ToArray();
            int LeerRes(AjustesJuego.Valores v) => v.ancho <= 0 ? 0 : Mathf.Max(0, resoluciones.IndexOf((v.ancho, v.alto)) + 1);
            void EscribirRes(AjustesJuego.Valores v, int i) { if (i == 0) v.ancho = v.alto = 0; else (v.ancho, v.alto) = resoluciones[i - 1]; }
            string enEditor = Application.isEditor ? Idioma.T("\n\nEn el editor de Unity no cambia: manda la ventana Game.", "\n\nIn the Unity editor this has no effect: the Game window decides.") : "";
            string cBajo = Idioma.T("Bajo", "Low"), cMedio = Idioma.T("Medio", "Medium"), cAlto = Idioma.T("Alto", "High"),
                cMuyAlto = Idioma.T("Muy alto", "Very high"), cNinguno = Idioma.T("Ninguno", "None");

            opciones = new Dictionary<Pestana, List<Opcion>>
            {
                [Pestana.Pantalla] = new List<Opcion>
                {
                    Selector(Idioma.T("Modo de pantalla", "Screen mode"), Idioma.T("Pantalla completa da el mejor rendimiento. La ventana sin bordes ocupa toda la pantalla pero deja cambiar de programa al momento.", "Fullscreen gives the best performance. Borderless window fills the whole screen but lets you switch programs instantly.") + enEditor, cBajo,
                        v => new[] { Idioma.T("Pantalla completa", "Fullscreen"), Idioma.T("Ventana sin bordes", "Borderless window"), Idioma.T("Ventana", "Window") }, v => v.modoPantalla, (v, i) => v.modoPantalla = i),
                    Selector(Idioma.T("Resolución", "Resolution"), Idioma.T("Tamaño de la imagen en la pantalla. La resolución de render (pestaña Gráficos) es lo que de verdad cuesta.", "Size of the image on screen. The render resolution (Graphics tab) is what really costs performance.") + enEditor, cAlto,
                        Res, LeerRes, EscribirRes),
                    Selector(Idioma.T("Sincronización vertical", "Vertical sync"), Idioma.T("Espera al refresco del monitor: quita el tearing (la imagen partida) a cambio de algo más de retardo. Con ella activada no se usa el límite de FPS.", "Waits for the monitor refresh: removes tearing (the split image) at the cost of a little extra latency. While it is on, the FPS limit is not used."), cBajo,
                        v => SiNo, v => v.vsync ? 1 : 0, (v, i) => v.vsync = i == 1),
                    Selector(Idioma.T("Límite de FPS", "FPS limit"), Idioma.T("Fotogramas por segundo como máximo. Limitarlos baja el calor y el ruido del ordenador.", "Maximum frames per second. Limiting them lowers the heat and noise of your computer."), cNinguno,
                        v => AjustesJuego.LimitesFps.Select(f => f > 0 ? f.ToString() : Idioma.T("Sin límite", "No limit")).ToArray(), v => v.limiteFps, (v, i) => v.limiteFps = i),
                    Barra(Idioma.T("Campo de visión", "Field of view"), Idioma.T("Ángulo vertical que ve la cámara. Más grande se ve más a los lados, pero las cosas parecen más lejos.", "Vertical angle the camera sees. A larger value shows more to the sides, but things look farther away."), cBajo,
                        55f, 100f, f => Mathf.RoundToInt(f) + "°", v => v.campoVision, (v, f) => v.campoVision = Mathf.Round(f)),
                    Barra(Idioma.T("Brillo", "Brightness"), Idioma.T("Aclara u oscurece la imagen. Ajústalo hasta que se distinga la piedra en las zonas oscuras sin que el negro se vuelva gris.", "Lightens or darkens the image. Adjust it until you can make out the stone in dark areas without the black turning grey."), cNinguno,
                        -1f, 1f, f => (f >= 0 ? "+" : "") + f.ToString("0.0"), v => v.brillo, (v, f) => v.brillo = Mathf.Round(f * 10f) / 10f),
                    Selector(Idioma.T("Mostrar FPS", "Show FPS"), Idioma.T("Contador de fotogramas por segundo y milisegundos por fotograma en la esquina.", "Counter of frames per second and milliseconds per frame in the corner."), cNinguno,
                        v => SiNo, v => v.mostrarFps ? 1 : 0, (v, i) => v.mostrarFps = i == 1),
                },
                [Pestana.Graficos] = new List<Opcion>
                {
                    Selector(Idioma.T("Preajuste", "Preset"), Idioma.T("Cambia todas las opciones de gráficos a la vez.\n\nBaja: ordenadores muy justos.\nMedia: los PCs del aula sin tarjeta gráfica (60 FPS).\nAlta: PCs con tarjeta gráfica.\nUltra: lo máximo.\n\nSi tocas cualquier opción, pasa a Personalizada.", "Changes all the graphics options at once.\n\nLow: very weak computers.\nMedium: the classroom PCs without a graphics card (60 FPS).\nHigh: PCs with a graphics card.\nUltra: the maximum.\n\nIf you change any option, it switches to Custom."), "",
                        v => AjustesJuego.NombresPreajuste, v => (int)v.preajuste,
                        (v, i) => { if (i < 4) { var p = AjustesJuego.DePreajuste((AjustesJuego.Preajuste)i, v); CopiarGraficos(p, v); } else v.preajuste = AjustesJuego.Preajuste.Personalizada; }),
                    Selector(Idioma.T("Resolución de render", "Render resolution"), Idioma.T("Resolución a la que se dibuja la imagen antes de escalarla a la pantalla con AMD FSR. Es lo que más FPS da en gráficas integradas: al 75 % se dibuja poco más de la mitad de píxeles.", "Resolution the image is drawn at before being scaled to the screen with AMD FSR. It is what gives the most FPS on integrated graphics: at 75 % a little over half the pixels are drawn."), cMuyAlto,
                        v => AjustesJuego.Escalados.Select(e => e.nombre).ToArray(), v => v.escalado, (v, i) => v.escalado = i, true),
                    Selector(Idioma.T("Antialiasing", "Antialiasing"), Idioma.T("Suaviza los bordes en diente de sierra. FXAA es casi gratis pero emborrona un poco; SMAA es más nítido.", "Smooths jagged edges. FXAA is almost free but blurs a little; SMAA is sharper."), cBajo,
                        v => new[] { Idioma.T("Desactivado", "Off"), "FXAA", "SMAA" }, v => v.antialias, (v, i) => v.antialias = i, true),
                    Selector(Idioma.T("Calidad de texturas", "Texture quality"), Idioma.T("Tamaño de las texturas en la memoria de vídeo. Baja usa una cuarta parte de la resolución; Media, la mitad.", "Size of the textures in video memory. Low uses a quarter of the resolution; Medium, half."), Idioma.T("Medio (memoria)", "Medium (memory)"),
                        v => new[] { Idioma.T("Baja", "Low"), Idioma.T("Media", "Medium"), Idioma.T("Alta", "High") }, v => v.texturas, (v, i) => v.texturas = i, true),
                    Selector(Idioma.T("Filtrado anisotrópico", "Anisotropic filtering"), Idioma.T("Mantiene nítidos los suelos y muros que se ven de lado y a lo lejos.", "Keeps floors and walls sharp when seen from the side and at a distance."), cBajo,
                        v => SiNo, v => v.anisotropico ? 1 : 0, (v, i) => v.anisotropico = i == 1, true),
                    Selector(Idioma.T("Calidad de sombras", "Shadow quality"), Idioma.T("Resolución de las sombras de las antorchas y cuántas luces proyectan sombra a la vez. Cada luz con sombra vuelve a dibujar lo que tiene alrededor seis veces.", "Resolution of the torch shadows and how many lights cast shadows at once. Each light with a shadow redraws everything around it six times."), cAlto,
                        v => new[] { Idioma.T("Desactivadas", "Off"), Idioma.T("Baja", "Low"), Idioma.T("Media", "Medium"), Idioma.T("Alta", "High"), "Ultra" }, v => v.sombras, (v, i) => v.sombras = i, true),
                    Selector(Idioma.T("Oclusión ambiental", "Ambient occlusion"), Idioma.T("Oscurece los rincones y las juntas donde llega menos luz (SSAO). Da mucha profundidad a la piedra.", "Darkens corners and joints where less light reaches (SSAO). Gives the stone a lot of depth."), cAlto,
                        v => SiNo, v => v.oclusion ? 1 : 0, (v, i) => v.oclusion = i == 1, true),
                    Selector(Idioma.T("Grietas (decals)", "Cracks (decals)"), Idioma.T("Grietas proyectadas sobre los muros.", "Cracks projected onto the walls."), cBajo,
                        v => SiNo, v => v.decals ? 1 : 0, (v, i) => v.decals = i == 1, true),
                    Selector(Idioma.T("Efectos", "Effects"), Idioma.T("Cantidad de partículas: llamas, chispas, humo y polvo en los haces de luz.", "Amount of particles: flames, sparks, smoke and dust in the light beams."), cMedio,
                        v => new[] { Idioma.T("Bajos", "Low"), Idioma.T("Medios", "Medium"), Idioma.T("Altos", "High") }, v => v.efectos, (v, i) => v.efectos = i, true),
                    Selector(Idioma.T("Distancia de detalle", "Detail distance"), Idioma.T("Hasta dónde se ven los escombros y los modelos con todo su detalle antes de simplificarse o desaparecer.", "How far the rubble and models are seen in full detail before being simplified or disappearing."), cMedio,
                        v => new[] { Idioma.T("Baja", "Low"), Idioma.T("Media", "Medium"), Idioma.T("Alta", "High"), "Ultra" }, v => v.detalle, (v, i) => v.detalle = i, true),
                    Selector(Idioma.T("Resplandor (bloom)", "Glow (bloom)"), Idioma.T("Halo de luz alrededor del fuego y de las cosas que brillan.", "Halo of light around fire and glowing things."), cBajo,
                        v => SiNo, v => v.bloom ? 1 : 0, (v, i) => v.bloom = i == 1, true),
                },
                [Pestana.Controles] = new List<Opcion>
                {
                    Barra(Idioma.T("Sensibilidad del ratón", "Mouse sensitivity"), Idioma.T("Cuánto gira la cámara al mover el ratón.", "How much the camera turns when you move the mouse."), cNinguno,
                        0.2f, 3f, f => f.ToString("0.0") + "×", v => v.sensibilidad, (v, f) => v.sensibilidad = Mathf.Round(f * 10f) / 10f),
                    Selector(Idioma.T("Invertir eje vertical", "Invert vertical axis"), Idioma.T("Mover el ratón hacia delante mira hacia abajo, como en un simulador de vuelo.", "Moving the mouse forward looks down, like in a flight simulator."), cNinguno,
                        v => SiNo, v => v.invertirY ? 1 : 0, (v, i) => v.invertirY = i == 1),
                },
                [Pestana.Sonido] = new List<Opcion>
                {
                    Barra(Idioma.T("Volumen general", "Master volume"), Idioma.T("Volumen de todo el juego.", "Volume of the whole game."), cNinguno,
                        0f, 1f, f => Mathf.RoundToInt(f * 100f) + " %", v => v.volumen, (v, f) => v.volumen = Mathf.Round(f * 100f) / 100f),
                    Barra(Idioma.T("Música", "Music"), Idioma.T("Volumen de la música de fondo (cambia con la tensión: llaves cerca, el final).", "Volume of the background music (it changes with the tension: keys nearby, the ending)."), cNinguno,
                        0f, 1f, f => Mathf.RoundToInt(f * 100f) + " %", v => v.musica, (v, f) => v.musica = Mathf.Round(f * 100f) / 100f),
                },
                [Pestana.Accesibilidad] = new List<Opcion>
                {
                    Selector(Idioma.T("Idioma", "Language"), Idioma.T("Idioma de todos los textos del juego: menús, avisos, subtítulos y el anuario. Los datos de los alumnos llegan tal cual del anuario.", "Language of all the game's texts: menus, prompts, subtitles and the yearbook. The students' data comes as-is from the yearbook."), cNinguno,
                        v => Idioma.Nombres, v => v.idioma, (v, i) => v.idioma = i),
                    Selector(Idioma.T("Subtítulos", "Subtitles"), Idioma.T("Lo que dicen los retratos, el elfo y las voces, escrito abajo con el nombre de quien habla.", "What the portraits, the elf and the voices say, written at the bottom with the speaker's name."), cNinguno,
                        v => SiNo, v => v.subtitulos ? 1 : 0, (v, i) => v.subtitulos = i == 1),
                    Selector(Idioma.T("Fondo de los subtítulos", "Subtitle background"), Idioma.T("Una franja oscura detrás de los subtítulos para leerlos mejor sobre zonas claras.", "A dark band behind the subtitles to read them better over bright areas."), cNinguno,
                        v => SiNo, v => v.fondoSubtitulos ? 1 : 0, (v, i) => v.fondoSubtitulos = i == 1),
                    Selector(Idioma.T("Tamaño del texto", "Text size"), Idioma.T("Tamaño de los subtítulos, los avisos, el objetivo y el libro del atril.", "Size of the subtitles, prompts, objective and the lectern book."), cNinguno,
                        v => new[] { Idioma.T("Pequeño", "Small"), Idioma.T("Normal", "Normal"), Idioma.T("Grande", "Large"), Idioma.T("Muy grande", "Very large") }, v => v.tamTexto, (v, i) => v.tamTexto = i),
                },
            };
        }

        /// <summary>Copia solo los valores gráficos.</summary>
        private static void CopiarGraficos(AjustesJuego.Valores de, AjustesJuego.Valores a)
        {
            a.preajuste = de.preajuste; a.escalado = de.escalado; a.antialias = de.antialias; a.texturas = de.texturas;
            a.anisotropico = de.anisotropico; a.sombras = de.sombras; a.oclusion = de.oclusion; a.decals = de.decals;
            a.efectos = de.efectos; a.detalle = de.detalle; a.bloom = de.bloom;
        }

        /// <summary>Valores por defecto de la pestaña abierta (los gráficos vuelven al preajuste Alta).</summary>
        private void Restablecer()
        {
            var def = new AjustesJuego.Valores();
            switch (pestana)
            {
                case Pestana.Pantalla:
                    editando.modoPantalla = def.modoPantalla; editando.ancho = def.ancho; editando.alto = def.alto; editando.vsync = def.vsync;
                    editando.limiteFps = def.limiteFps; editando.campoVision = def.campoVision; editando.brillo = def.brillo; editando.mostrarFps = def.mostrarFps; break;
                case Pestana.Graficos: CopiarGraficos(AjustesJuego.DePreajuste(AjustesJuego.Preajuste.Alta), editando); break;
                case Pestana.Controles: editando.sensibilidad = def.sensibilidad; editando.invertirY = def.invertirY; break;
                case Pestana.Sonido: editando.volumen = def.volumen; editando.musica = def.musica; break;
            case Pestana.Accesibilidad: editando.idioma = def.idioma; editando.subtitulos = def.subtitulos; editando.tamTexto = def.tamTexto; editando.fondoSubtitulos = def.fondoSubtitulos; break;
            }
        }

        /// <summary>Cambia una opción un paso adelante o atrás.</summary>
        private void Cambiar(Opcion o, int paso)
        {
            var lista = o.valores(editando);
            o.escribir(editando, (o.leer(editando) + paso + lista.Length) % lista.Length);
            if (o.grafica) editando.preajuste = AjustesJuego.Detectar(editando);
        }

        // ------------------------------------------------------------------ dibujo
        private static Texture2D Color1(Color c) { var t = new Texture2D(1, 1); t.SetPixel(0, 0, c); t.Apply(); return t; }

        /// <summary>Prepara los estilos de texto.</summary>
        private void Estilos()
        {
            int h = Screen.height;
            if (sTitulo != null && altoEstilos == h) return;
            altoEstilos = h;
            if (tFondo == null)
            {
                // estilo Brasa: negro cálido, filetes color hueso y lo elegido en color antorcha
                tFondo = Color1(new Color(0.03f, 0.02f, 0.015f, 0.7f));
                tFila = Color1(new Color(Texto.r, Texto.g, Texto.b, 0.035f)); tFilaSel = Color1(new Color(Texto.r, Texto.g, Texto.b, 0.14f));
                tOro = Color1(EstiloUI.OroClaro); tBarra = Color1(new Color(Texto.r, Texto.g, Texto.b, 0.16f)); tBarraLlena = Color1(EstiloUI.Brasa);
            }
            int F(float k) => Mathf.Max(10, Mathf.RoundToInt(h * k));
            GUIStyle Etiqueta(float k, Color c, TextAnchor a, FontStyle f = FontStyle.Normal)
            {
                var s = new GUIStyle(GUI.skin.label) { fontSize = F(k), alignment = a, fontStyle = f, wordWrap = true, richText = true };
                s.normal.textColor = c; return EstiloUI.SinRaton(s);
            }
            sTitulo = Etiqueta(0.046f, Texto, TextAnchor.MiddleLeft); sTitulo.font = EstiloUI.Cinzel;
            // pestañas en una sola línea ("Accesibilidad" se partía en dos)
            sPestana = Etiqueta(0.02f, Apagado, TextAnchor.MiddleCenter); sPestana.font = EstiloUI.Cinzel; sPestana.wordWrap = false; sPestana.clipping = TextClipping.Overflow;
            sPestanaSel = Etiqueta(0.02f, Texto, TextAnchor.MiddleCenter, FontStyle.Bold); sPestanaSel.font = EstiloUI.Cinzel; sPestanaSel.wordWrap = false; sPestanaSel.clipping = TextClipping.Overflow;
            sTablaCab = Etiqueta(0.019f, Oro, TextAnchor.MiddleLeft, FontStyle.Bold); sTablaCab.font = EstiloUI.Cinzel; sTablaCab.wordWrap = false;
            sTabla = Etiqueta(0.018f, Texto, TextAnchor.MiddleLeft); sTabla.wordWrap = false; sTabla.clipping = TextClipping.Clip;
            sAyudaTituloCentro = Etiqueta(0.022f, Oro, TextAnchor.MiddleCenter, FontStyle.Bold); sAyudaTituloCentro.font = EstiloUI.Cinzel; sAyudaTituloCentro.wordWrap = false;
            sCosteCentro = Etiqueta(0.018f, Apagado, TextAnchor.MiddleCenter, FontStyle.Italic);
            sFila = Etiqueta(0.024f, Texto, TextAnchor.MiddleLeft); sFila.padding = new RectOffset(F(0.015f), 0, 0, 0);
            sFilaSel = new GUIStyle(sFila); sFilaSel.normal.textColor = new Color(1f, 0.95f, 0.86f); EstiloUI.SinRaton(sFilaSel);
            sValor = Etiqueta(0.024f, Texto, TextAnchor.MiddleCenter);
            sFlecha = Etiqueta(0.019f, Oro, TextAnchor.MiddleCenter); sFlecha.hover.textColor = EstiloUI.OroClaro;
            sAyudaTitulo = Etiqueta(0.026f, Texto, TextAnchor.UpperLeft); sAyudaTitulo.font = EstiloUI.Cinzel;
            sAyuda = Etiqueta(0.023f, Texto, TextAnchor.UpperLeft);
            sCoste = Etiqueta(0.021f, Apagado, TextAnchor.UpperLeft, FontStyle.Italic);
            sBoton = new GUIStyle(GUI.skin.button) { fontSize = F(0.019f), font = EstiloUI.Cinzel };
            sBoton.normal.textColor = sBoton.hover.textColor = Texto;
            sFps = Etiqueta(0.02f, new Color(0.7f, 1f, 0.7f), TextAnchor.UpperLeft, FontStyle.Bold);
        }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            if (Abierto && idiomaOpciones != Idioma.Actual) CrearOpciones();   // se acaba de aplicar otro idioma
            EstiloUI.Empezar();
            Estilos();
            if (AjustesJuego.Actual.mostrarFps)
                GUI.Label(new Rect(12, 8, 400, 40), $"{Mathf.RoundToInt(fpsSuave)} FPS  ·  {msSuave:0.0} ms", sFps);
            if (pantallaAnterior != null) { EstiloUI.Usar(EstiloUI.Estilo.Piedra); DibujarConfirmarPantalla(); EstiloUI.Usar(EstiloUI.Estilo.Brasa); return; }
            if (!Abierto) return;

            float W = Screen.width, H = Screen.height;
            GUI.DrawTexture(new Rect(0, 0, W, H), tFondo);
            var panel = new Rect(W * 0.08f, H * 0.08f, W * 0.84f, H * 0.84f);
            EstiloUI.Panel(panel);
            float m = H * 0.03f;
            EstiloUI.Separador(panel.x + m, panel.y + H * 0.11f, panel.width - 2 * m, 0.7f);

            GUI.Label(new Rect(panel.x + m, panel.y + m * 0.5f, panel.width * 0.3f, H * 0.07f), Idioma.T("AJUSTES", "SETTINGS"), sTitulo);
            // pestañas
            float tw = panel.width * 0.11f, tx = panel.x + panel.width * 0.3f, ty = panel.y + m * 0.6f, th = H * 0.06f;
            GUI.Label(new Rect(tx - tw * 0.35f, ty, tw * 0.3f, th), Entrada.UsandoMando ? Entrada.Boton("lb") : "Q", sPestana);
            var nombresPestana = NombresPestana;
            for (int i = 0; i < 5; i++)
            {
                var r = new Rect(tx + i * tw, ty, tw, th);
                bool sel = (int)pestana == i;
                if (GUI.Button(r, nombresPestana[i], sel ? sPestanaSel : sPestana)) { pestana = (Pestana)i; scroll = Vector2.zero; }
                if (sel) GUI.DrawTexture(new Rect(r.x + r.width * 0.15f, r.yMax - 3, r.width * 0.7f, 3), tOro);
            }
            GUI.Label(new Rect(tx + 5 * tw + tw * 0.05f, ty, tw * 0.3f, th), Entrada.UsandoMando ? Entrada.Boton("rb") : "E", sPestana);

            // filas
            var lista = opciones[pestana];
            bool controles = pestana == Pestana.Controles;   // en Controles, a la derecha va el dibujo del mando en vez de la ayuda
            var zona = new Rect(panel.x + m, panel.y + H * 0.13f, panel.width * (controles ? 0.45f : 0.6f) - m, panel.height - H * 0.13f - H * 0.1f);
            float fh = Mathf.Min(H * 0.058f, zona.height / lista.Count - 4f);   // sin barra de desplazamiento si caben
            var interior = new Rect(0, 0, zona.width - 20, lista.Count * (fh + 4));
            scroll = GUI.BeginScrollView(zona, scroll, interior, false, false);
            bool algunaResaltada = false;
            for (int i = 0; i < lista.Count; i++)
            {
                var o = lista[i];
                var r = new Rect(0, i * (fh + 4), interior.width, fh);
                bool sobre = Entrada.UsandoMando ? i == foco : r.Contains(Event.current.mousePosition);
                if (Entrada.UsandoMando && i == foco && Event.current.type == EventType.Repaint)   // que la fila elegida se vea
                    scroll.y = Mathf.Clamp(scroll.y, r.yMax - zona.height, r.y);
                if (sobre) { resaltada = o; algunaResaltada = true; }
                // la fila elegida (con el mando, o la que tiene el ratón encima) brilla como una brasa
                bool brilla = sobre;
                if (brilla) EstiloUI.Foco(r);
                GUI.DrawTexture(new Rect(r.x, r.yMax + 1, r.width, 1), tBarra);
                GUI.Label(new Rect(r.x, r.y, r.width * 0.45f, r.height), o.nombre, brilla ? sFilaSel : sFila);
                var c = new Rect(r.x + r.width * 0.46f, r.y + fh * 0.12f, r.width * 0.52f, fh * 0.76f);
                if (o.EsBarra) DibujarBarra(o, c);
                else DibujarSelector(o, c);
            }
            GUI.EndScrollView();
            if (pestana == Pestana.Controles)
                DibujarControles(new Rect(zona.x, zona.y + lista.Count * (fh + 4) + H * 0.025f, zona.width, zona.yMax - (zona.y + lista.Count * (fh + 4) + H * 0.025f)));
            if (!algunaResaltada && (resaltada == null || !lista.Contains(resaltada))) resaltada = lista[0];

            if (controles) DibujarMando(new Rect(panel.x + panel.width * 0.47f, zona.y, panel.width * 0.53f - m, zona.height));
            // ayuda de la opción
            var ayuda = new Rect(panel.x + panel.width * 0.63f, zona.y, panel.width * 0.37f - m, zona.height);
            if (!controles)
            {
            GUI.DrawTexture(new Rect(ayuda.x - m * 0.5f, ayuda.y, 1, ayuda.height), tBarra);
            if (resaltada != null)
            {
                GUI.Label(new Rect(ayuda.x, ayuda.y, ayuda.width, H * 0.05f), resaltada.nombre, sAyudaTitulo);
                float alto = sAyuda.CalcHeight(new GUIContent(resaltada.ayuda), ayuda.width);
                GUI.Label(new Rect(ayuda.x, ayuda.y + H * 0.06f, ayuda.width, alto), resaltada.ayuda, sAyuda);
                if (!string.IsNullOrEmpty(resaltada.coste))
                    GUI.Label(new Rect(ayuda.x, ayuda.y + H * 0.07f + alto, ayuda.width, H * 0.04f), Idioma.T("Impacto en el rendimiento: ", "Performance impact: ") + resaltada.coste, sCoste);
            }
            }

            // botones de abajo
            float bw = panel.width * 0.17f, bh = H * 0.055f, by = panel.yMax - bh - m * 1.1f;   // separados de los adornos de las esquinas
            if (EstiloUI.Boton(new Rect(panel.x + m, by, bw, bh), Entrada.UsandoMando ? $"({Entrada.Boton("oeste")}) {Idioma.T("Restablecer", "Reset")}" : Idioma.T("Restablecer", "Reset"), false, 0.019f)) Restablecer();
            GUI.enabled = HayCambios;
            if (EstiloUI.Boton(new Rect(panel.xMax - m - bw * 3 - m, by, bw, bh), Idioma.T("Descartar", "Discard"), false, 0.019f)) editando = AjustesJuego.Actual.Copia();
            if (EstiloUI.Boton(new Rect(panel.xMax - m - bw * 2 - m * 0.5f, by, bw, bh), Entrada.UsandoMando ? $"({Entrada.Boton("norte")}) {Idioma.T("Aplicar", "Apply")}" : Idioma.T("Aplicar", "Apply"), false, 0.019f)) Aplicar();
            GUI.enabled = true;
            if (EstiloUI.Boton(new Rect(panel.xMax - m - bw, by, bw, bh), Entrada.UsandoMando ? $"({Entrada.Boton("este")}) {Idioma.T("Volver", "Back")}" : Idioma.T("Volver (Esc)", "Back (Esc)"), false, 0.019f)) Volver();
            if (HayCambios) GUI.Label(new Rect(panel.x + m + bw + m, by, panel.width * 0.25f, bh), Idioma.T("Hay cambios sin aplicar", "There are unapplied changes"), sCoste);

            if (preguntarSalir) { EstiloUI.Usar(EstiloUI.Estilo.Piedra); DibujarPreguntaSalir(); EstiloUI.Usar(EstiloUI.Estilo.Brasa); }   // confirmaciones: losa de piedra
        }

        // acciones que se enseñan en la pestaña Controles: (nombre, mapa, acciones del Input System separadas por comas)
        private static (string nombre, string mapa, string acciones)[] TablaControles => new[]
        {
            (Idioma.T("Moverse", "Move"), "Jugador", "Move"), (Idioma.T("Mirar", "Look"), "Jugador", "Look"), (Idioma.T("Correr", "Sprint"), "Jugador", "Sprint"),
            (Idioma.T("Saltar", "Jump"), "Jugador", "Jump"), (Idioma.T("Usar / hablar", "Use / talk"), "Jugador", "Interact"), (Idioma.T("Lanzar hechizo", "Cast spell"), "Jugador", "Cast"),
            (Idioma.T("Cambiar de hechizo", "Switch spell"), "Jugador", "PreviousSpell,NextSpell"), (Idioma.T("Rayo / Lumos / Abrir", "Bolt / Lumos / Unlock"), "Jugador", "Spell1,Spell2,Spell3"),
            (Idioma.T("Pausa", "Pause"), "Jugador", "Pause"), (Idioma.T("Volver / cerrar", "Back / close"), "Jugador", "Close"), (Idioma.T("Calidad gráfica", "Graphics quality"), "Jugador", "GraphicsPreset"),
            (Idioma.T("Navegar por menús", "Navigate menus"), "Menus", "Navigate"), (Idioma.T("Aceptar", "Accept"), "Menus", "Submit"), (Idioma.T("Cambiar de pestaña", "Change tab"), "Menus", "PreviousTab,NextTab"),
        };

        private int vistaMando = -1;   // -1: el mando conectado; si no, la familia elegida con las flechas

        private Entrada.TipoMando FamiliaVista => vistaMando < 0 ? Entrada.Familia : (Entrada.TipoMando)vistaMando;

        /// <summary>Dibujo del mando (ControlesMando) con flechas para ver los otros tipos y qué mando hay conectado.</summary>
        private void DibujarMando(Rect z)
        {
            float H = Screen.height, fila = H * 0.045f;
            GUI.DrawTexture(new Rect(z.x - H * 0.012f, z.y, 1, z.height), tBarra);
            var t = FamiliaVista;
            float a = fila * 0.8f, wn = z.width * 0.6f, x = z.center.x - wn / 2f;
            if (GUI.Button(new Rect(x - a, z.y, a, fila), "◀", sFlecha)) vistaMando = ((int)t + 2) % 3;
            GUI.Label(new Rect(x, z.y, wn, fila), Idioma.T("Mando de ", "Controller: ") + t, sAyudaTituloCentro);   // nombre corto; el largo va debajo
            if (GUI.Button(new Rect(x + wn, z.y, a, fila), "▶", sFlecha)) vistaMando = ((int)t + 1) % 3;
            string estado = Entrada.NombreFamilia(t) + " · " + (!Entrada.HayMando ? Idioma.T("no hay ningún mando conectado", "no controller connected") :
                t == Entrada.Familia ? Idioma.T("es el mando conectado", "this is the connected controller") : Idioma.T("conectado: ", "connected: ") + Entrada.NombreFamilia(Entrada.Familia));
            GUI.Label(new Rect(z.x, z.y + fila, z.width, fila * 0.7f), estado, sCosteCentro);
            ControlesMando.Dibujar(new Rect(z.x, z.y + fila * 1.9f, z.width, z.height - fila * 1.9f), t);
        }

        /// <summary>Tabla de controles (teclado y ratón, y mando), sacada de las acciones de Anuario.inputactions.</summary>
        private void DibujarControles(Rect z)
        {
            var tabla = TablaControles;
            int n = tabla.Length + 1;
            float fila = Mathf.Min(z.height / n, Screen.height * 0.036f);
            float c0 = z.width * 0.35f, c1 = z.width * 0.36f, c2 = z.width - c0 - c1;
            GUI.Label(new Rect(z.x + 8, z.y, c0, fila), Idioma.T("Acción", "Action"), sTablaCab);
            GUI.Label(new Rect(z.x + c0, z.y, c1, fila), Idioma.T("Teclado y ratón", "Keyboard and mouse"), sTablaCab);
            GUI.Label(new Rect(z.x + c0 + c1, z.y, c2, fila), Idioma.T("Mando", "Controller"), sTablaCab);
            EstiloUI.Liso(new Rect(z.x, z.y + fila - 2, z.width, 1), new Color(Oro.r, Oro.g, Oro.b, 0.5f));
            for (int i = 0; i < tabla.Length; i++)
            {
                var t = tabla[i];
                float y = z.y + (i + 1) * fila;
                if (i % 2 == 0) GUI.DrawTexture(new Rect(z.x, y, z.width, fila), tFila);
                string Teclas(bool mando)
                {
                    var partes = new List<string>();
                    foreach (var a in t.acciones.Split(','))
                    {
                        string s = Entrada.Controles(t.mapa, a, mando, FamiliaVista);
                        if (mando) s = s.Replace("izquierdo", "izq.").Replace("derecho", "der.").Replace("left stick", "L. stick").Replace("right stick", "R. stick").Replace("Left stick", "L. stick").Replace("Right stick", "R. stick");   // que quepa en la columna
                        if (s != "—" && !partes.Contains(s)) partes.Add(s);
                    }
                    return partes.Count == 0 ? "—" : string.Join(" / ", partes);
                }
                GUI.Label(new Rect(z.x + 8, y, c0 - 8, fila), t.nombre, sTabla);
                GUI.Label(new Rect(z.x + c0, y, c1 - 6, fila), Teclas(false), sTabla);
                GUI.Label(new Rect(z.x + c0 + c1, y, c2, fila), Teclas(true), sTabla);
            }
        }

        /// <summary>Dibuja una opción con flechas.</summary>
        private void DibujarSelector(Opcion o, Rect c)
        {
            var lista = o.valores(editando);
            int i = Mathf.Clamp(o.leer(editando), 0, lista.Length - 1);
            float a = c.height;
            if (GUI.Button(new Rect(c.x, c.y, a, a), "◀", sFlecha)) Cambiar(o, -1);
            if (GUI.Button(new Rect(c.x + a, c.y, c.width - 2 * a, a), lista[i], sValor)) Cambiar(o, 1);
            if (GUI.Button(new Rect(c.xMax - a, c.y, a, a), "▶", sFlecha)) Cambiar(o, 1);
            // puntos: cuántos valores hay y cuál está puesto (con muchos, como las resoluciones, no)
            if (lista.Length > 8) return;
            float pw = Mathf.Min(10f, (c.width - 2 * a) / lista.Length - 3f), px = c.center.x - lista.Length * (pw + 3f) / 2f;
            for (int k = 0; k < lista.Length; k++)
                GUI.DrawTexture(new Rect(px + k * (pw + 3f), c.yMax - 3, pw, 2), k == i ? tOro : tBarra);
        }

        /// <summary>Dibuja una opción con barra.</summary>
        private void DibujarBarra(Opcion o, Rect c)
        {
            float v = o.leerF(editando), tw = c.width * 0.22f;
            var barra = new Rect(c.x, c.center.y - 3, c.width - tw - 8, 6);
            GUI.DrawTexture(barra, tBarra);
            float t = Mathf.InverseLerp(o.min, o.max, v);
            GUI.DrawTexture(new Rect(barra.x, barra.y, barra.width * t, barra.height), tBarraLlena);
            GUI.DrawTexture(new Rect(barra.x + barra.width * t - 4, barra.y - 6, 8, 18), tOro);
            var e = Event.current;
            var zona = new Rect(barra.x - 6, c.y, barra.width + 12, c.height);
            if ((e.type == EventType.MouseDown || e.type == EventType.MouseDrag) && e.button == 0 && zona.Contains(e.mousePosition))
            {
                o.escribirF(editando, Mathf.Lerp(o.min, o.max, Mathf.InverseLerp(barra.x, barra.xMax, e.mousePosition.x)));
                e.Use();
            }
            GUI.Label(new Rect(c.xMax - tw, c.y, tw, c.height), o.formato(v), sValor);
        }

        /// <summary>Dibuja el fondo de un diálogo y devuelve su hueco.</summary>
        private Rect Dialogo(float w, float h)
        {
            GUI.DrawTexture(new Rect(0, 0, Screen.width, Screen.height), tFondo);
            var r = new Rect((Screen.width - w) / 2f, (Screen.height - h) / 2f, w, h);
            EstiloUI.Panel(r);
            return r;
        }

        /// <summary>Pregunta qué hacer con los cambios sin aplicar.</summary>
        private void DibujarPreguntaSalir()
        {
            float H = Screen.height;
            var r = Dialogo(Screen.width * 0.4f, H * 0.24f);
            GUI.Label(new Rect(r.x + 20, r.y + 15, r.width - 40, H * 0.08f), Idioma.T("Hay cambios sin aplicar. ¿Qué quieres hacer?", "There are unapplied changes. What do you want to do?"), EstiloUI.Titulo(0.024f, TextAnchor.UpperCenter));
            float bw = (r.width - 80) / 3f, bh = H * 0.055f, by = r.yMax - bh - 20;
            if (EstiloUI.Boton(new Rect(r.x + 20, by, bw, bh), Idioma.T("Aplicar", "Apply"), false, 0.019f)) { Aplicar(); if (pantallaAnterior == null) Cerrar(); else preguntarSalir = false; }
            if (EstiloUI.Boton(new Rect(r.x + 40 + bw, by, bw, bh), Idioma.T("Descartar", "Discard"), false, 0.019f)) { editando = AjustesJuego.Actual.Copia(); Cerrar(); }
            if (EstiloUI.Boton(new Rect(r.x + 60 + 2 * bw, by, bw, bh), Idioma.T("Seguir editando", "Keep editing"), false, 0.019f)) preguntarSalir = false;
        }

        /// <summary>Pide confirmar la nueva pantalla.</summary>
        private void DibujarConfirmarPantalla()
        {
            float H = Screen.height;
            var r = Dialogo(Screen.width * 0.4f, H * 0.24f);
            int s = Mathf.CeilToInt(confirmarHasta - Time.unscaledTime);
            GUI.Label(new Rect(r.x + 20, r.y + 15, r.width - 40, H * 0.1f), Idioma.T($"¿Mantener esta configuración de pantalla?\nSe volverá a la anterior en {s} s.", $"Keep this display setting?\nReverting to the previous one in {s} s."), EstiloUI.Titulo(0.024f, TextAnchor.UpperCenter));
            float bw = (r.width - 60) / 2f, bh = H * 0.055f, by = r.yMax - bh - 20;
            if (EstiloUI.Boton(new Rect(r.x + 20, by, bw, bh), Idioma.T("Mantener", "Keep"), false, 0.019f)) pantallaAnterior = null;
            if (EstiloUI.Boton(new Rect(r.x + 40 + bw, by, bw, bh), Idioma.T("Volver a la anterior", "Revert"), false, 0.019f)) confirmarHasta = 0f;
        }
    }
}
