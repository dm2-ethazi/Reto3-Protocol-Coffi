using System.Collections.Generic;
using Anuario.Jugador;
using UnityEngine;

namespace Anuario.Interfaz
{
    /// <summary>
    /// Dibujo del mando para Ajustes > Controles: la silueta del mando (Xbox, PlayStation o Switch) y, a cada lado, una
    /// línea desde cada botón hasta su icono y lo que hace en el juego. Las acciones se leen de Anuario.inputactions
    /// (<see cref="Entrada.AccionesDelMando"/>), así que si se cambia un botón allí, el dibujo cambia solo.
    /// Imágenes: "Input Prompts" de Kenney (CC0), preparadas por Herramientas/ui_mandos.py en Resources/UI/Mandos.
    /// </summary>
    public static class ControlesMando
    {
        // dónde está cada botón en la silueta (coordenadas del SVG de Kenney, de 0 a 64; medidas a ojo sobre una rejilla)
        private static readonly Dictionary<Entrada.TipoMando, Dictionary<string, Vector2>> Posiciones = new Dictionary<Entrada.TipoMando, Dictionary<string, Vector2>>
        {
            [Entrada.TipoMando.Xbox] = new Dictionary<string, Vector2>
            {
                ["stick_l"] = new Vector2(20.5f, 23.5f), ["l3"] = new Vector2(20.5f, 23.5f), ["cruceta"] = new Vector2(25.5f, 33f),
                ["stick_r"] = new Vector2(36f, 32.5f), ["r3"] = new Vector2(36f, 32.5f),
                ["norte"] = new Vector2(43f, 21.5f), ["oeste"] = new Vector2(39f, 25.5f), ["este"] = new Vector2(47f, 25.5f), ["sur"] = new Vector2(43f, 29.5f),
                ["select"] = new Vector2(28.5f, 24.5f), ["start"] = new Vector2(35.5f, 24.5f),
                ["lb"] = new Vector2(21f, 16f), ["rb"] = new Vector2(43f, 16f), ["lt"] = new Vector2(15f, 18f), ["rt"] = new Vector2(49f, 18f),
            },
            [Entrada.TipoMando.PlayStation] = new Dictionary<string, Vector2>
            {
                ["cruceta"] = new Vector2(18f, 26f), ["stick_l"] = new Vector2(25f, 32f), ["l3"] = new Vector2(25f, 32f),
                ["stick_r"] = new Vector2(39f, 32f), ["r3"] = new Vector2(39f, 32f),
                ["norte"] = new Vector2(46.5f, 23.4f), ["oeste"] = new Vector2(43.5f, 26.5f), ["este"] = new Vector2(49.5f, 26.5f), ["sur"] = new Vector2(46.5f, 29.5f),
                ["select"] = new Vector2(23.3f, 18.8f), ["start"] = new Vector2(40.8f, 18.8f),
                ["lb"] = new Vector2(19f, 16.5f), ["rb"] = new Vector2(45f, 16.5f), ["lt"] = new Vector2(13.5f, 18.5f), ["rt"] = new Vector2(50.5f, 18.5f),
            },
            [Entrada.TipoMando.Switch] = new Dictionary<string, Vector2>
            {
                ["stick_l"] = new Vector2(19f, 24f), ["l3"] = new Vector2(19f, 24f), ["cruceta"] = new Vector2(25f, 32f),
                ["stick_r"] = new Vector2(38f, 32f), ["r3"] = new Vector2(38f, 32f),
                ["norte"] = new Vector2(45f, 22f), ["oeste"] = new Vector2(41f, 25f), ["este"] = new Vector2(49f, 25f), ["sur"] = new Vector2(45f, 28f),
                ["select"] = new Vector2(28f, 21f), ["start"] = new Vector2(36f, 21f),   // la silueta no dibuja + y −: van en el centro
                ["lb"] = new Vector2(17f, 15.5f), ["rb"] = new Vector2(47f, 15.5f), ["lt"] = new Vector2(13f, 17f), ["rt"] = new Vector2(51f, 17f),
            },
        };

        /// <summary>Lo que hace cada acción del Input System, en castellano (los menús, entre paréntesis).</summary>
        private static string Nombre(string mapa, string accion)
        {
            string n = accion switch
            {
                "Move" => Idioma.T("Moverse", "Move"), "Look" => Idioma.T("Mirar", "Look"), "Sprint" => Idioma.T("Correr (pulsar)", "Sprint (press)"), "Jump" => Idioma.T("Saltar", "Jump"), "Interact" => Idioma.T("Usar / hablar", "Use / talk"),
                "Close" => Idioma.T("Volver", "Back"), "Pause" => Idioma.T("Pausa", "Pause"), "Cast" => Idioma.T("Lanzar hechizo", "Cast spell"), "NextSpell" => Idioma.T("Hechizo siguiente", "Next spell"),
                "PreviousSpell" => Idioma.T("Hechizo anterior", "Previous spell"), "Spell1" => Idioma.T("Rayo", "Bolt"), "Spell2" => "Lumos", "Spell3" => Idioma.T("Abrir", "Unlock"), "GraphicsPreset" => Idioma.T("Calidad gráfica", "Graphics quality"), "Navigate" => Idioma.T("navegar", "navigate"),
                "Submit" => Idioma.T("aceptar", "accept"), "NextTab" => Idioma.T("pestaña siguiente", "next tab"), "PreviousTab" => Idioma.T("pestaña anterior", "previous tab"),
                "Apply" => Idioma.T("aplicar", "apply"), "ResetDefaults" => Idioma.T("restablecer", "reset"), _ => accion
            };
            return n;
        }

        private static Dictionary<string, List<(string mapa, string accion)>> acciones;
        private static readonly Dictionary<Entrada.TipoMando, Texture2D> siluetas = new Dictionary<Entrada.TipoMando, Texture2D>();
        private static GUIStyle sTexto, sMenu, sBoton;
        private static int altoEstilos;

        /// <summary>Dibujo del mando según su familia.</summary>
        private static Texture2D Silueta(Entrada.TipoMando t)
        {
            if (!siluetas.TryGetValue(t, out var s)) siluetas[t] = s = Resources.Load<Texture2D>($"UI/Mandos/{t}/Mando");
            return s;
        }

        /// <summary>Línea recta de a a b (en píxeles de pantalla).</summary>
        private static void Linea(Vector2 a, Vector2 b, Color c, float grosor = 1.5f)
        {
            var d = b - a; float largo = d.magnitude;
            if (largo < 0.5f) return;
            var m = GUI.matrix;
            GUIUtility.RotateAroundPivot(Mathf.Atan2(d.y, d.x) * Mathf.Rad2Deg, a);
            EstiloUI.Liso(new Rect(a.x, a.y - grosor / 2f, largo, grosor), c);
            GUI.matrix = m;
        }

        /// <summary>Dibuja el mando de la familia t en z: silueta en el centro y los botones con lo que hacen a los lados.</summary>
        public static void Dibujar(Rect z, Entrada.TipoMando t)
        {
            acciones ??= Entrada.AccionesDelMando();
            int h = Screen.height;
            if (sTexto == null || altoEstilos != h)
            {
                altoEstilos = h;
                sTexto = new GUIStyle(GUI.skin.label) { font = EstiloUI.OpenSans, fontSize = Mathf.Max(11, Mathf.RoundToInt(h * 0.0165f)), wordWrap = false, clipping = TextClipping.Overflow };
                sTexto.normal.textColor = EstiloUI.Tinta;
                sTexto.wordWrap = true;
                sMenu = new GUIStyle(sTexto) { fontStyle = FontStyle.Italic, fontSize = Mathf.Max(10, Mathf.RoundToInt(h * 0.0145f)) };
                sMenu.normal.textColor = EstiloUI.Apagado;
                sBoton = new GUIStyle(sTexto) { font = EstiloUI.Cinzel, fontStyle = FontStyle.Bold, wordWrap = true };
                sBoton.normal.textColor = EstiloUI.OroClaro;
            }
            // silueta: el dibujo útil del SVG va de y = 13 a 50; se recorta a esa franja
            float ancho = Mathf.Min(z.width * 0.4f, z.height * 1.1f), lado = ancho * 64f / 50f;
            const float v0 = 13f, v1 = 50f;
            var cuerpo = new Rect(z.center.x - ancho / 2f, z.center.y - lado * (v1 - v0) / 64f / 2f, ancho, lado * (v1 - v0) / 64f);
            Vector2 Punto(Vector2 u) => new Vector2(cuerpo.x + (u.x - 7f) / 50f * ancho, cuerpo.y + (u.y - v0) / 64f * lado);
            var sil = Silueta(t);
            if (sil != null)
            {
                var antes = GUI.color;
                GUI.color = new Color(EstiloUI.Tinta.r, EstiloUI.Tinta.g, EstiloUI.Tinta.b, 0.9f * antes.a);
                GUI.DrawTextureWithTexCoords(cuerpo, sil, new Rect(7f / 64f, 1f - v1 / 64f, 50f / 64f, (v1 - v0) / 64f));
                GUI.color = antes;
            }
            // botones con alguna acción, separados por lado y ordenados de arriba abajo
            var pos = Posiciones[t];
            var izq = new List<(string clave, Vector2 p)>(); var der = new List<(string clave, Vector2 p)>();
            foreach (var kv in acciones)
                if (pos.TryGetValue(kv.Key, out var u)) (u.x < 32f ? izq : der).Add((kv.Key, Punto(u)));
            izq.Sort((a, b) => a.p.y.CompareTo(b.p.y)); der.Sort((a, b) => a.p.y.CompareTo(b.p.y));
            float icono = Mathf.Max(18f, h * 0.03f);
            var oro = new Color(EstiloUI.Oro.r, EstiloUI.Oro.g, EstiloUI.Oro.b, 0.75f);
            float col = (z.width - ancho) / 2f - icono - icono * 0.25f - 12f;   // ancho del texto de cada lado, sin pisar la silueta
            void Lado(List<(string clave, Vector2 p)> lista, bool izquierda)
            {
                if (lista.Count == 0) return;
                float paso = z.height / lista.Count;
                for (int i = 0; i < lista.Count; i++)
                {
                    var (clave, p) = lista[i];
                    float y = z.y + paso * (i + 0.5f);
                    // etiqueta: [icono] Botón / lo que hace en el juego / en los menús (más apagado)
                    var juego = new List<string>(); var menu = new List<string>();
                    foreach (var (mapa, accion) in acciones[clave])
                    {
                        var l = mapa == "Menus" ? menu : juego; string n = Nombre(mapa, accion);
                        if (!l.Contains(n)) l.Add(n);
                    }
                    string boton = Entrada.Boton(clave, t);
                    string que = juego.Count > 0 ? string.Join(" · ", juego) : "";
                    string enMenu = menu.Count > 0 ? Idioma.T("Menús: ", "Menus: ") + string.Join(", ", menu) : "";
                    float hb = sBoton.CalcHeight(new GUIContent(boton), col);
                    float hq = que == "" ? 0 : sTexto.CalcHeight(new GUIContent(que), col);
                    float hm = enMenu == "" ? 0 : sMenu.CalcHeight(new GUIContent(enMenu), col);
                    float y0 = y - (hb + hq + hm) / 2f;
                    var anclaje = izquierda ? TextAnchor.UpperLeft : TextAnchor.UpperRight;
                    sBoton.alignment = sTexto.alignment = sMenu.alignment = anclaje;
                    float xTexto = izquierda ? z.x + icono * 1.25f : z.xMax - icono * 1.25f - col;
                    var tex = Botones.IconoMando(clave, t);
                    var c = GUI.color;
                    GUI.color = new Color(EstiloUI.Tinta.r, EstiloUI.Tinta.g, EstiloUI.Tinta.b, c.a);
                    if (tex != null) GUI.DrawTexture(new Rect(izquierda ? z.x : z.xMax - icono, y0 + hb / 2f - icono / 2f, icono, icono), tex, ScaleMode.ScaleToFit);
                    GUI.color = c;
                    GUI.Label(new Rect(xTexto, y0, col, hb), boton, sBoton);
                    if (hq > 0) GUI.Label(new Rect(xTexto, y0 + hb, col, hq), que, sTexto);
                    if (hm > 0) GUI.Label(new Rect(xTexto, y0 + hb + hq, col, hm), enMenu, sMenu);
                    // línea desde el lado de la etiqueta hasta el botón, con un codo y un punto en el botón
                    float wNombre = Mathf.Min(col, sBoton.CalcSize(new GUIContent(boton)).x);
                    float xEt = izquierda ? xTexto + wNombre + 6 : xTexto + col - wNombre - 6;   // la línea sale justo tras el nombre del botón
                    float yEt = y0 + hb / 2f;
                    float xCodo = izquierda ? cuerpo.x - 6 : cuerpo.xMax + 6;
                    Linea(new Vector2(xEt, yEt), new Vector2(xCodo, yEt), oro);
                    Linea(new Vector2(xCodo, yEt), p, oro);
                    EstiloUI.Liso(new Rect(p.x - 3, p.y - 3, 6, 6), EstiloUI.OroClaro);
                }
            }
            Lado(izq, true); Lado(der, false);
        }
    }
}
