using System.Collections.Generic;
using UnityEngine;

namespace Anuario.Interfaz
{
    /// <summary>
    /// Estilo común de todas las interfaces (IMGUI), en tres variantes elegidas mirando juegos de fantasía oscura
    /// (Souls, Darkest Dungeon, Blasphemous) para que pegue con la cripta, que es negra y cálida (ver <see cref="Estilo"/>).
    /// Títulos y botones en Cinzel y textos en Open Sans (las dos con licencia OFL, en Resources/Fuentes).
    /// Uso: llamar a <see cref="Empezar"/> con el estilo de la pantalla al principio de cada OnGUI; así los GUIStyle
    /// hechos a partir de GUI.skin ya salen con las fuentes del juego. Para dibujar: <see cref="Panel"/>,
    /// <see cref="Separador"/>, <see cref="Boton"/>, <see cref="Foco"/> y los estilos <see cref="Titulo"/> y <see cref="Texto"/>.
    /// </summary>
    public static class EstiloUI
    {
        /// <summary>Las tres variantes de la interfaz; cada pantalla usa la que pega con lo que enseña.</summary>
        public enum Estilo
        {
            Brasa,       // pausa, ajustes, HUD y avisos: negro cálido opaco, letra color hueso y la opción elegida como una brasa
            Pergamino,   // anuario, nota y fichas: pergamino con los bordes quemados y tinta oscura
            Piedra,      // menú principal y confirmaciones: losa de piedra con marco de hierro, letra dorada y carmesí
        }

        public static Estilo Actual { get; private set; } = Estilo.Brasa;

        // colores del estilo Brasa (el de la mayoría de pantallas). El contrato pide texto siempre sobre panel opaco y
        // antorcha #FFB561 para resaltar; el fondo es madera muy oscura (de la madera #3B2A1E del contrato) en vez de la
        // noche azul, que no pegaba con la cripta. Texto hueso sobre ese fondo: contraste de más de 12:1.
        public static readonly Color Oro = new Color(0.84f, 0.72f, 0.52f);                        // latón pálido (líneas y títulos)
        public static readonly Color OroClaro = new Color(1f, 0.71f, 0.38f);                       // antorcha #FFB561
        public static readonly Color Tinta = new Color(0.87f, 0.82f, 0.72f);                       // hueso
        public static readonly Color Apagado = new Color(0.62f, 0.57f, 0.5f);
        public static readonly Color FondoPanel = new Color(0.063f, 0.047f, 0.039f, 1f);           // madera casi negra
        public static readonly Color Brasa = new Color(0.91f, 0.55f, 0.24f);

        // colores de cada estilo: texto, texto apagado, título, acento (lo elegido) y líneas
        private static readonly Color[][] paletas =
        {
            new[] { Tinta, Apagado, Tinta, OroClaro, Tinta },
            new[] { new Color(0.2f, 0.13f, 0.07f), new Color(0.4f, 0.29f, 0.18f), new Color(0.24f, 0.14f, 0.07f), new Color(0.52f, 0.1f, 0.08f), new Color(0.3f, 0.19f, 0.1f) },
            new[] { new Color(0.88f, 0.8f, 0.64f), new Color(0.6f, 0.53f, 0.43f), new Color(0.84f, 0.67f, 0.4f), OroClaro, new Color(0.62f, 0.57f, 0.5f) },
        };
        public static Color ColTexto => paletas[(int)Actual][0];
        public static Color ColApagado => paletas[(int)Actual][1];
        public static Color ColTitulo => paletas[(int)Actual][2];
        public static Color ColAcento => paletas[(int)Actual][3];
        public static Color ColLinea => paletas[(int)Actual][4];

        private static Font cinzel, openSans;
        private static GUISkin skin;
        private static Texture2D tPanel, tOro, tRombo, tLinea, tBoton, tBotonFoco, tBotonPulsado;
        // texturas dibujadas por Herramientas/ui_texturas.py (Resources/UI); si faltan, se usa el estilo liso de antes
        private static Texture2D uPanel, uBoton, uBotonFoco, uBotonPulsado, uSeparador, uCirculo;
        private static Texture2D uBrasaPanel, uBrasaFoco, uPergamino, uPiedraPanel, uPiedraBoton, uPiedraFoco, uPiedraPulsado, uSeparadorBlanco;
        private static GUIStyle botonVacio;
        private static readonly Dictionary<long, GUIStyle> cache = new Dictionary<long, GUIStyle>();
        private static int altoCache;

        public static Font Cinzel => cinzel != null ? cinzel : cinzel = Resources.Load<Font>("Fuentes/Cinzel");
        public static Font OpenSans => openSans != null ? openSans : openSans = Resources.Load<Font>("Fuentes/OpenSans");

        /// <summary>Limpia los datos estáticos al empezar a jugar.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.SubsystemRegistration)]
        private static void Reiniciar() { skin = null; cache.Clear(); altoCache = 0; Actual = Estilo.Brasa; }

        /// <summary>Cambia el estilo a mitad de un OnGUI (por ejemplo, una confirmación de piedra sobre los ajustes) y devuelve el anterior.</summary>
        public static Estilo Usar(Estilo e) { var antes = Actual; Actual = e; return antes; }

        /// <summary>Pone la piel del juego (fuentes y botones) y el estilo de la pantalla. Llamar al principio de cada OnGUI.</summary>
        public static void Empezar(Estilo estilo = Estilo.Brasa)
        {
            Actual = estilo;
            if (skin == null) CrearPiel();
            GUI.skin = skin;
            if (altoCache != Screen.height) { cache.Clear(); altoCache = Screen.height; }
        }

        /// <summary>Crea el estilo común de los menús.</summary>
        private static void CrearPiel()
        {
            Texturas();
            skin = Object.Instantiate(GUI.skin);
            skin.name = "PielAnuario";
            skin.font = OpenSans;
            skin.label.normal.textColor = Tinta;
            var b = skin.button;
            b.font = Cinzel;
            b.normal.background = tBoton; b.hover.background = tBotonFoco; b.active.background = tBotonPulsado; b.focused.background = tBotonFoco;
            b.onNormal.background = tBotonFoco; b.onHover.background = tBotonFoco; b.onActive.background = tBotonPulsado;
            b.normal.textColor = Tinta; b.hover.textColor = OroClaro; b.active.textColor = Oro; b.focused.textColor = OroClaro;
            b.onNormal.textColor = OroClaro; b.onHover.textColor = OroClaro;
            b.border = new RectOffset(4, 4, 4, 4);
            b.padding = new RectOffset(10, 10, 4, 4);
            b.alignment = TextAnchor.MiddleCenter;
        }

        /// <summary>Textura de un solo color.</summary>
        private static Texture2D Liso(Color c) { var t = new Texture2D(1, 1) { hideFlags = HideFlags.DontSave }; t.SetPixel(0, 0, c); t.Apply(); return t; }

        /// <summary>Botón de 12x12: fondo oscuro, filete dorado de 1 px y una línea interior más tenue (se estira con border = 4).</summary>
        private static Texture2D TexturaBoton(Color fondo, Color filete, Color interior)
        {
            const int n = 12;
            var t = new Texture2D(n, n) { hideFlags = HideFlags.DontSave, filterMode = FilterMode.Point, wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    int d = Mathf.Min(Mathf.Min(x, y), Mathf.Min(n - 1 - x, n - 1 - y));
                    t.SetPixel(x, y, d == 0 ? filete : d == 2 ? interior : fondo);
                }
            t.Apply();
            return t;
        }

        /// <summary>Carga las texturas de los menús.</summary>
        private static void Texturas()
        {
            if (tOro != null) return;
            tOro = Liso(Color.white);
            // panel: degradado vertical muy suave (algo más claro arriba)
            tPanel = new Texture2D(1, 64) { hideFlags = HideFlags.DontSave, wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < 64; y++) tPanel.SetPixel(0, y, Color.Lerp(new Color(0.075f, 0.095f, 0.18f, 1f), FondoPanel, y / 63f));
            tPanel.Apply();
            // línea que se desvanece en los extremos
            tLinea = new Texture2D(128, 1) { hideFlags = HideFlags.DontSave, wrapMode = TextureWrapMode.Clamp };
            for (int x = 0; x < 128; x++) { float u = x / 127f; tLinea.SetPixel(x, 0, new Color(1, 1, 1, Mathf.SmoothStep(0, 1, Mathf.Min(u, 1 - u) * 4f))); }
            tLinea.Apply();
            // rombo para las esquinas y el centro de los separadores
            const int r = 15;
            tRombo = new Texture2D(r, r) { hideFlags = HideFlags.DontSave };
            for (int y = 0; y < r; y++)
                for (int x = 0; x < r; x++)
                {
                    float d = Mathf.Abs(x - r / 2) + Mathf.Abs(y - r / 2);
                    tRombo.SetPixel(x, y, new Color(1, 1, 1, Mathf.Clamp01(r / 2f + 0.5f - d)));
                }
            tRombo.Apply();
            var oscuro = new Color(0.08f, 0.1f, 0.19f, 1f);
            tBoton = TexturaBoton(oscuro, new Color(Oro.r, Oro.g, Oro.b, 0.55f), new Color(Oro.r, Oro.g, Oro.b, 0.12f));
            tBotonFoco = TexturaBoton(new Color(0.16f, 0.18f, 0.3f, 1f), OroClaro, new Color(Oro.r, Oro.g, Oro.b, 0.35f));
            tBotonPulsado = TexturaBoton(new Color(0.05f, 0.06f, 0.12f, 1f), Oro, new Color(Oro.r, Oro.g, Oro.b, 0.2f));
            uPanel = Cargar("UI_Panel"); uBoton = Cargar("UI_Boton"); uBotonFoco = Cargar("UI_Boton_Foco");
            uBotonPulsado = Cargar("UI_Boton_Pulsado"); uSeparador = Cargar("UI_Separador"); uCirculo = Cargar("UI_Circulo");
            uBrasaPanel = Cargar("UI_Brasa_Panel"); uBrasaFoco = Cargar("UI_Brasa_Foco"); uPergamino = Cargar("UI_Pergamino");
            uPiedraPanel = Cargar("UI_Piedra_Panel"); uPiedraBoton = Cargar("UI_Piedra_Boton"); uPiedraFoco = Cargar("UI_Piedra_Boton_Foco");
            uPiedraPulsado = Cargar("UI_Piedra_Boton_Pulsado"); uSeparadorBlanco = Cargar("UI_Separador_Blanco");
        }

        /// <summary>Carga una textura por su nombre.</summary>
        private static Texture2D Cargar(string n)
        {
            var t = Resources.Load<Texture2D>("UI/" + n);
            if (t != null) t.wrapMode = TextureWrapMode.Clamp;   // los trozos del 9-slice no deben arrastrar el borde opuesto
            return t;
        }

        /// <summary>Dibuja t en 9 trozos: las esquinas (borde b de la textura, de 0 a 0,5) a tamaño c en pantalla y el resto estirado.</summary>
        private static void NueveTrozos(Rect r, Texture t, float bx, float by, float cx, float cy, Color c)
        {
            var antes = GUI.color;
            GUI.color = new Color(c.r, c.g, c.b, c.a * antes.a);
            // en píxeles enteros: con bordes fraccionarios quedaba una raya de 1 px entre trozos
            float x0 = Mathf.Round(r.x), x3 = Mathf.Round(r.xMax), y0 = Mathf.Round(r.y), y3 = Mathf.Round(r.yMax);
            cx = Mathf.Round(cx); cy = Mathf.Round(cy);
            float[] xs = { x0, x0 + cx, x3 - cx, x3 }, ys = { y0, y0 + cy, y3 - cy, y3 };
            float[] us = { 0, bx, 1 - bx, 1 }, vs = { 1, 1 - by, by, 0 };   // v va de abajo arriba en la textura
            for (int j = 0; j < 3; j++)
                for (int i = 0; i < 3; i++)
                {
                    var p = new Rect(xs[i], ys[j], xs[i + 1] - xs[i], ys[j + 1] - ys[j]);
                    if (p.width <= 0 || p.height <= 0) continue;
                    GUI.DrawTextureWithTexCoords(p, t, new Rect(us[i], vs[j + 1], us[i + 1] - us[i], vs[j] - vs[j + 1]));
                }
            GUI.color = antes;
        }

        /// <summary>Dibuja una textura teñida del color indicado.</summary>
        private static void Dibujar(Rect r, Texture t, Color c)
        {
            var antes = GUI.color;
            GUI.color = new Color(c.r, c.g, c.b, c.a * antes.a);
            GUI.DrawTexture(r, t);
            GUI.color = antes;
        }

        private static Texture2D tDegradado;

        /// <summary>
        /// Velo del estilo Brasa para los menús a pantalla completa: opaco desde la izquierda hasta xOpaco (ahí va el
        /// texto, que el contrato quiere sobre fondo opaco) y luego se aclara hasta alfaFin en xFin; el juego se sigue viendo a la derecha.
        /// </summary>
        public static void VeloLateral(float xOpaco, float xFin, float alfaFin = 0.45f)
        {
            Texturas();
            if (tDegradado == null)
            {
                tDegradado = new Texture2D(256, 1) { hideFlags = HideFlags.DontSave, wrapMode = TextureWrapMode.Clamp };
                for (int x = 0; x < 256; x++) tDegradado.SetPixel(x, 0, new Color(1, 1, 1, 1f - Mathf.SmoothStep(0, 1, x / 255f)));
                tDegradado.Apply();
            }
            float W = Screen.width, H = Screen.height;
            var c = FondoPanel;
            // opaco del todo a la izquierda; a la derecha, el velo de alfaFin con el degradado encima
            Dibujar(new Rect(0, 0, xOpaco, H), tOro, c);
            Dibujar(new Rect(xOpaco, 0, W - xOpaco, H), tOro, new Color(c.r, c.g, c.b, alfaFin));
            Dibujar(new Rect(xOpaco, 0, xFin - xOpaco, H), tDegradado, c);
        }

        /// <summary>Velo negro a pantalla completa (detrás de menús y paneles).</summary>
        public static void Velo(float alfa)
        {
            Texturas();
            Dibujar(new Rect(0, 0, Screen.width, Screen.height), tOro, new Color(0, 0, 0, alfa));
        }

        /// <summary>
        /// Panel de la noche con marco de oro achaflanado: abanico de arcos y gema de antorcha en cada esquina.
        /// El marco sale un poco por fuera de r (la sombra), así que el contenido puede ir pegado al borde de r.
        /// </summary>
        public static void Panel(Rect r, float alfa = 1f)
        {
            Texturas();
            float minimo = Mathf.Min(r.width, r.height), H = Screen.height;
            // cada textura: borde de la textura (px y tamaño), lo que sobresale por fuera (sombra) y tamaño de esquina en pantalla
            Texture2D t = Actual switch { Estilo.Pergamino => uPergamino, Estilo.Piedra => uPiedraPanel, _ => uBrasaPanel };
            if (t != null)
            {
                float borde, fuera, esquina;
                switch (Actual)
                {
                    case Estilo.Pergamino: borde = 300f; fuera = 30f; esquina = Mathf.Min(H * 0.12f, minimo * 0.4f); break;
                    case Estilo.Piedra: borde = 200f; fuera = 26f; esquina = Mathf.Min(H * 0.09f, minimo * 0.36f); break;
                    default: borde = 160f; fuera = 22f; esquina = Mathf.Min(H * 0.06f, minimo * 0.36f); break;
                }
                float mg = esquina * fuera / borde, k = borde / t.width;
                NueveTrozos(new Rect(r.x - mg, r.y - mg, r.width + 2 * mg, r.height + 2 * mg), t, k, k, esquina, esquina, new Color(1, 1, 1, alfa));
                return;
            }
            if (uPanel != null)
            {
                // el marco se dibuja algo por fuera de r (sombra y filete exterior) para dejar el interior libre al contenido;
                // en paneles pequeños las esquinas se reducen para que los adornos no tapen el texto
                float c = Mathf.Min(Screen.height * 0.075f, Mathf.Min(r.width, r.height) * 0.36f), mg = c * 34f / 160f;
                NueveTrozos(new Rect(r.x - mg, r.y - mg, r.width + 2 * mg, r.height + 2 * mg), uPanel, 160f / 512f, 160f / 512f, c, c, new Color(1, 1, 1, alfa));
                return;
            }
            Dibujar(r, tPanel, new Color(1, 1, 1, alfa));
            var oro = new Color(Oro.r, Oro.g, Oro.b, 0.9f * alfa);
            Marco(r, 1f, oro);
            float m = Mathf.Max(4f, Screen.height * 0.006f);
            Marco(new Rect(r.x + m, r.y + m, r.width - 2 * m, r.height - 2 * m), 1f, new Color(Oro.r, Oro.g, Oro.b, 0.28f * alfa));
            float s = Mathf.Max(9f, Screen.height * 0.013f);
            foreach (var p in new[] { new Vector2(r.x, r.y), new Vector2(r.xMax, r.y), new Vector2(r.x, r.yMax), new Vector2(r.xMax, r.yMax) })
                Dibujar(new Rect(p.x - s / 2, p.y - s / 2, s, s), tRombo, new Color(OroClaro.r, OroClaro.g, OroClaro.b, alfa));
        }

        /// <summary>Rectángulo hueco de grosor g.</summary>
        public static void Marco(Rect r, float g, Color c)
        {
            Texturas();
            Dibujar(new Rect(r.x, r.y, r.width, g), tOro, c);
            Dibujar(new Rect(r.x, r.yMax - g, r.width, g), tOro, c);
            Dibujar(new Rect(r.x, r.y, g, r.height), tOro, c);
            Dibujar(new Rect(r.xMax - g, r.y, g, r.height), tOro, c);
        }

        /// <summary>Línea dorada horizontal que se desvanece en los extremos, con un rombo en medio.</summary>
        public static void Separador(float x, float y, float ancho, float alfa = 1f)
        {
            Texturas();
            if (Actual == Estilo.Brasa)
            {
                // en Brasa, solo un filete fino que se apaga en las puntas
                Dibujar(new Rect(x, Mathf.Round(y), ancho, 1f), tLinea, new Color(Tinta.r, Tinta.g, Tinta.b, 0.4f * alfa));
                return;
            }
            if (uSeparadorBlanco != null)
            {
                float h = Mathf.Max(14f, Screen.height * 0.026f), w = Mathf.Min(ancho, h * 16f);
                var c = Actual == Estilo.Pergamino ? ColLinea : ColTitulo;
                Dibujar(new Rect(x + (ancho - w) / 2, y - h / 2, w, h), uSeparadorBlanco, new Color(c.r, c.g, c.b, 0.85f * alfa));
                return;
            }
            if (uSeparador != null)
            {
                // ojo en el centro y líneas que se apagan; alto proporcional a la pantalla, sin deformar el ojo
                float h = Mathf.Max(14f, Screen.height * 0.026f), w = Mathf.Min(ancho, h * 16f);
                Dibujar(new Rect(x + (ancho - w) / 2, y - h / 2, w, h), uSeparador, new Color(1, 1, 1, alfa));
                return;
            }
            Dibujar(new Rect(x, y, ancho, 1f), tLinea, new Color(Oro.r, Oro.g, Oro.b, 0.85f * alfa));
            float s = Mathf.Max(7f, Screen.height * 0.009f);
            Dibujar(new Rect(x + ancho / 2 - s / 2, y - s / 2 + 0.5f, s, s), tRombo, new Color(OroClaro.r, OroClaro.g, OroClaro.b, alfa));
        }

        /// <summary>Rectángulo liso de color (barras, fondos de iconos...).</summary>
        public static void Liso(Rect r, Color c) { Texturas(); Dibujar(r, tOro, c); }

        /// <summary>Resalta la opción elegida (estilo Brasa): un resplandor de brasa que se apaga hacia la derecha, con una barra a la izquierda.</summary>
        public static void Foco(Rect r, float alfa = 1f)
        {
            Texturas();
            if (uBrasaFoco != null && Event.current.type == EventType.Repaint) Dibujar(r, uBrasaFoco, new Color(1, 1, 1, alfa));
        }

        /// <summary>
        /// Botón del juego, según el estilo: en Brasa, texto color hueso que con foco (ratón encima o elegido con mando o
        /// teclado) se enciende como una brasa; en Piedra, una losa con remaches que con foco brilla en carmesí.
        /// </summary>
        private static GUIStyle medidor;
        /// <summary>
        /// Parte del botón que responde al ratón en los estilos Brasa y Pergamino: solo el texto (con su sangría y un
        /// poco de margen), no la fila entera; así pasar por el hueco vacío a la derecha no ilumina nada.
        /// </summary>
        public static Rect ZonaBoton(Rect r, string texto, float tamano = 0.026f)
        {
            if (Actual == Estilo.Piedra) return r;
            if (medidor == null) medidor = new GUIStyle { font = Cinzel, fontStyle = FontStyle.Bold };
            medidor.fontSize = Tam(tamano);
            float ancho = r.height * 0.45f + medidor.CalcSize(new GUIContent(texto)).x + r.height * 0.6f;
            return new Rect(r.x, r.y, Mathf.Min(r.width, ancho), r.height);
        }

        /// <summary>Dibuja un botón con el estilo del juego e indica si se ha pulsado.</summary>
        public static bool Boton(Rect r, string texto, bool foco = false, float tamano = 0.026f)
        {
            Texturas();
            var s = foco ? BotonFoco(tamano) : BotonNormal(tamano);
            var zona = ZonaBoton(r, texto, tamano);
            bool encima = GUI.enabled && zona.Contains(Event.current.mousePosition);
            bool apretado = encima && GUIUtility.hotControl != 0;
            if (Actual != Estilo.Piedra && uBrasaFoco != null)
            {
                bool luz = GUI.enabled && (foco || encima);   // encima: solo sobre el texto (ZonaBoton), no la fila entera
                if (Event.current.type == EventType.Repaint)
                {
                    if (luz) Foco(r, apretado ? 1f : 0.85f);
                    else Dibujar(new Rect(r.x, Mathf.Round(r.yMax) - 1, r.width, 1), tLinea, new Color(ColLinea.r, ColLinea.g, ColLinea.b, 0.3f));
                }
                if (botonVacio == null || botonVacio.fontSize != s.fontSize) botonVacio = new GUIStyle { font = Cinzel, fontSize = s.fontSize };
                botonVacio.alignment = TextAnchor.MiddleLeft;
                botonVacio.padding = new RectOffset(Mathf.RoundToInt(r.height * 0.45f), 6, 2, 2);
                botonVacio.clipping = TextClipping.Overflow;
                botonVacio.normal.textColor = luz ? (Actual == Estilo.Pergamino ? ColAcento : OroClaro) : GUI.enabled ? ColTexto : ColApagado;
                botonVacio.fontStyle = luz ? FontStyle.Bold : FontStyle.Normal;
                return GUI.Button(zona, texto, botonVacio);
            }
            if (Actual == Estilo.Piedra && uPiedraBoton != null)
            {
                var t = apretado ? uPiedraPulsado : (foco || encima) && GUI.enabled ? uPiedraFoco : uPiedraBoton;
                float lado = Mathf.Min(r.height * 0.5f, r.width * 0.3f);
                if (Event.current.type == EventType.Repaint)
                    NueveTrozos(r, t, 64f / 512f, 0f, lado, 0f, GUI.enabled ? Color.white : new Color(1, 1, 1, 0.5f));
                if (botonVacio == null || botonVacio.fontSize != s.fontSize) botonVacio = new GUIStyle { font = Cinzel, fontSize = s.fontSize };
                botonVacio.alignment = TextAnchor.MiddleCenter;
                botonVacio.padding = new RectOffset(10, 10, 2, 2);
                botonVacio.normal.textColor = (foco || encima) ? OroClaro : ColTexto;
                botonVacio.fontStyle = (foco || encima) ? FontStyle.Bold : FontStyle.Normal;
                return GUI.Button(r, texto, botonVacio);
            }
            if (uBoton != null)
            {
                // botón con puntas de flecha (3 trozos: las puntas no se estiran)
                var t = apretado ? uBotonPulsado : (foco || encima) ? uBotonFoco : uBoton;
                float lado = Mathf.Min(r.height * 0.5f, r.width * 0.3f);
                if (Event.current.type == EventType.Repaint)
                    NueveTrozos(r, t, 64f / 512f, 0f, lado, 0f, GUI.enabled ? Color.white : new Color(1, 1, 1, 0.5f));
                if (botonVacio == null || botonVacio.fontSize != s.fontSize)
                {
                    // estilo vacío (sin fondos: copiar el de la piel arrastra los scaledBackgrounds grises de Unity)
                    botonVacio = new GUIStyle { font = Cinzel, fontSize = s.fontSize, alignment = TextAnchor.MiddleCenter, padding = new RectOffset(10, 10, 2, 2) };
                }
                botonVacio.normal.textColor = (foco || encima) ? OroClaro : Tinta;
                botonVacio.fontStyle = (foco || encima) ? FontStyle.Bold : FontStyle.Normal;
                return GUI.Button(r, texto, botonVacio);
            }
            bool pulsado = GUI.Button(r, texto, s);
            if (foco && GUI.enabled)
            {
                float t = Mathf.Max(8f, r.height * 0.22f);
                Dibujar(new Rect(r.x + t * 0.8f, r.center.y - t / 2, t, t), tRombo, OroClaro);
                Dibujar(new Rect(r.xMax - t * 1.8f, r.center.y - t / 2, t, t), tRombo, OroClaro);
            }
            return pulsado;
        }

        /// <summary>Círculo alquímico teñido de oro (fondo del título del menú); gira despacio con el ángulo dado.</summary>
        public static void Circulo(Rect r, float angulo, float alfa)
        {
            Texturas();
            if (uCirculo == null) return;
            var m = GUI.matrix;
            GUIUtility.RotateAroundPivot(angulo, r.center);
            Dibujar(r, uCirculo, new Color(ColTitulo.r, ColTitulo.g, ColTitulo.b, alfa));
            GUI.matrix = m;
        }

        /// <summary>Tamaño de letra según el alto de la pantalla, nunca menor de 14.</summary>
        private static int Tam(float k) => Mathf.Max(14, Mathf.RoundToInt(Screen.height * k));

        /// <summary>Devuelve el estilo guardado o lo crea la primera vez.</summary>
        private static GUIStyle Guardado(int tipo, float k, TextAnchor a, System.Func<GUIStyle> crear)
        {
            long clave = ((long)Actual << 48) | ((long)tipo << 40) | ((long)Tam(k) << 8) | (long)a;
            if (!cache.TryGetValue(clave, out var s)) cache[clave] = s = crear();
            return s;
        }

        /// <summary>Estilo de un botón sin seleccionar.</summary>
        private static GUIStyle BotonNormal(float k) => Guardado(1, k, TextAnchor.MiddleCenter, () =>
            new GUIStyle(skin != null ? skin.button : GUI.skin.button) { fontSize = Tam(k), font = Cinzel });

        /// <summary>Estilo del botón seleccionado.</summary>
        private static GUIStyle BotonFoco(float k) => Guardado(2, k, TextAnchor.MiddleCenter, () =>
        {
            var s = new GUIStyle(BotonNormal(k)) { fontStyle = FontStyle.Bold };
            s.normal.background = tBotonFoco; s.normal.textColor = OroClaro;
            return s;
        });

        /// <summary>
        /// Quita el cambio de color al pasar el ratón: los estilos copiados de GUI.skin.label traen un color de "ratón
        /// encima" propio y los textos (y sus sombras) se iluminaban. Hay que llamarlo después de fijar normal.textColor.
        /// </summary>
        public static GUIStyle SinRaton(GUIStyle s)
        {
            var c = s.normal.textColor;
            s.hover.textColor = s.active.textColor = s.focused.textColor = c;
            s.onNormal.textColor = s.onHover.textColor = s.onActive.textColor = s.onFocused.textColor = c;
            s.hover.background = s.active.background = s.focused.background = null;
            return s;
        }

        /// <summary>Título en Cinzel dorado (k = alto de letra respecto a la pantalla).</summary>
        public static GUIStyle Titulo(float k, TextAnchor a = TextAnchor.MiddleCenter) => Guardado(3, k, a, () =>
        {
            var s = new GUIStyle(GUI.skin.label) { font = Cinzel, fontSize = Tam(k), alignment = a, fontStyle = FontStyle.Bold, wordWrap = true };
            s.normal.textColor = ColTitulo;
            return SinRaton(s);
        });

        /// <summary>Texto en Open Sans color pergamino.</summary>
        public static GUIStyle Texto(float k, TextAnchor a = TextAnchor.UpperLeft) => Guardado(4, k, a, () =>
        {
            var s = new GUIStyle(GUI.skin.label) { font = OpenSans, fontSize = Tam(k), alignment = a, wordWrap = true, richText = true };
            s.normal.textColor = ColTexto;
            return SinRaton(s);
        });

        /// <summary>Etiqueta pequeña en Cinzel (nombres de campos, pestañas, pistas).</summary>
        public static GUIStyle Etiqueta(float k, TextAnchor a = TextAnchor.MiddleLeft) => Guardado(5, k, a, () =>
        {
            var s = new GUIStyle(GUI.skin.label) { font = Cinzel, fontSize = Tam(k), alignment = a, wordWrap = true, richText = true };
            s.normal.textColor = Actual == Estilo.Brasa ? Oro : ColTitulo;
            return SinRaton(s);
        });
    }
}
