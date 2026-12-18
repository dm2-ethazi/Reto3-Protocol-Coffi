using Anuario.Interfaz;
using UnityEngine;

namespace Anuario.Jugador
{
    /// <summary>
    /// Iconos de botones en los avisos, como en los juegos: una tecla (E, Esc, Clic...) si se juega con teclado y ratón, o el
    /// icono del botón del mando que se está usando (Xbox, PlayStation o Switch: iconos CC0 de Kenney en Resources/UI/Mandos,
    /// ver Herramientas/ui_mandos.py). Cambia solo según lo último que se ha tocado (<see cref="Entrada.UsandoMando"/>).
    /// </summary>
    public static class Botones
    {
        /// <summary>Acciones que tienen un botón dibujado.</summary>
        public enum Accion { Usar, Volver, Lanzar, Siguiente, Anterior, Saltar, Pausa, Aceptar, Mapa }

        private static Texture2D circulo, tecla;
        private static GUIStyle letra;
        private static int altoLetra;

        /// <summary>Tecla asignada a la acción.</summary>
        private static string Tecla(Accion a) => a switch
        {
            Accion.Usar => "E", Accion.Volver => "Esc", Accion.Lanzar => Idioma.T("Clic", "Click"), Accion.Siguiente => Idioma.T("Rueda", "Wheel"),
            Accion.Anterior => Idioma.T("Rueda", "Wheel"), Accion.Saltar => Idioma.T("Espacio", "Space"), Accion.Pausa => "Esc", Accion.Aceptar => Idioma.T("Intro", "Enter"), _ => "M"
        };

        /// <summary>Botón del mando por su posición (sur = el de abajo de los cuatro de la derecha...).</summary>
        private static string Clave(Accion a) => a switch
        {
            Accion.Usar => "oeste", Accion.Volver => "este", Accion.Lanzar => "rt", Accion.Siguiente => "rb",
            Accion.Anterior => "lb", Accion.Saltar => "sur", Accion.Pausa => "start", Accion.Aceptar => "sur", _ => "select"
        };

        private static readonly System.Collections.Generic.Dictionary<string, Texture2D> iconos = new System.Collections.Generic.Dictionary<string, Texture2D>();

        /// <summary>Icono del botón (clave de posición) en la familia de mando dada; null si falta.</summary>
        public static Texture2D IconoMando(string clave, Entrada.TipoMando t)
        {
            string ruta = $"UI/Mandos/{t}/{clave}";
            if (!iconos.TryGetValue(ruta, out var tex)) iconos[ruta] = tex = Resources.Load<Texture2D>(ruta);
            return tex;
        }

        /// <summary>Prepara los estilos para el alto indicado.</summary>
        private static void Preparar(float alto)
        {
            if (circulo == null)
            {
                const int n = 64; circulo = new Texture2D(n, n); tecla = new Texture2D(n, n);
                for (int y = 0; y < n; y++)
                    for (int x = 0; x < n; x++)
                    {
                        float d = Vector2.Distance(new Vector2(x + 0.5f, y + 0.5f), new Vector2(n / 2f, n / 2f)) / (n / 2f);
                        circulo.SetPixel(x, y, new Color(1, 1, 1, Mathf.Clamp01((1f - d) * 20f)));
                        // tecla: rectángulo de esquinas redondeadas con un borde inferior más oscuro (relieve)
                        float r = 12f, cx = Mathf.Clamp(x + 0.5f, r, n - r), cy = Mathf.Clamp(y + 0.5f, r, n - r);
                        float dd = Vector2.Distance(new Vector2(x + 0.5f, y + 0.5f), new Vector2(cx, cy));
                        float a = Mathf.Clamp01((r - dd) * 0.8f);
                        float v = y < 8 ? 0.55f : 0.92f;
                        tecla.SetPixel(x, y, new Color(v, v, v * 0.97f, a));
                    }
                circulo.Apply(); tecla.Apply();
            }
            int f = Mathf.RoundToInt(alto * 0.55f);
            if (letra == null || altoLetra != f)
            {
                altoLetra = f;
                letra = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.MiddleCenter, fontStyle = FontStyle.Bold, fontSize = f, clipping = TextClipping.Overflow };
            }
        }

        /// <summary>Ancho que ocupa el icono de la acción con esa altura.</summary>
        public static float Ancho(Accion a, float alto)
        {
            Preparar(alto);
            string t = Entrada.UsandoMando ? "" : Tecla(a);
            if (Entrada.UsandoMando) return alto;
            return Mathf.Max(alto, letra.CalcSize(new GUIContent(t)).x + alto * 0.6f);
        }

        /// <summary>Dibuja el icono de la acción en r (alto = r.height) y devuelve su ancho.</summary>
        public static float Icono(Rect r, Accion a)
        {
            float w = Ancho(a, r.height); r.width = w;
            var col = GUI.color;
            if (Entrada.UsandoMando)
            {
                var icono = IconoMando(Clave(a), Entrada.Familia);
                GUI.color = new Color(EstiloUI.Tinta.r, EstiloUI.Tinta.g, EstiloUI.Tinta.b, col.a);
                if (icono != null) GUI.DrawTexture(r, icono, ScaleMode.ScaleToFit);
                else { letra.normal.textColor = Color.white; GUI.Label(r, Entrada.Boton(Clave(a)), letra); }
            }
            else
            {
                GUI.color = new Color(1, 1, 1, col.a); GUI.DrawTexture(r, tecla);
                letra.normal.textColor = new Color(0.12f, 0.1f, 0.08f);
                GUI.color = col; GUI.Label(new Rect(r.x, r.y - r.height * 0.05f, r.width, r.height), Tecla(a), letra);
            }
            GUI.color = col;
            return w;
        }

        /// <summary>Un aviso centrado en la zona: [icono] texto, sobre un panel opaco con filete dorado (contrato: texto del HUD sobre panel opaco).</summary>
        public static void Aviso(Rect zona, Accion a, string texto, GUIStyle estilo)
        {
            float alto = estilo.fontSize * 1.5f;
            float wt = estilo.CalcSize(new GUIContent(texto)).x, wi = Ancho(a, alto), sep = alto * 0.35f;
            float x = zona.center.x - (wi + sep + wt) / 2f, y = zona.center.y - alto / 2f;
            float px = alto * 0.5f, py = alto * 0.22f;
            EstiloUI.Panel(new Rect(x - px, y - py, wi + sep + wt + 2 * px, alto + 2 * py));
            Icono(new Rect(x, y, wi, alto), a);
            var s = new GUIStyle(estilo) { alignment = TextAnchor.MiddleLeft };
            GUI.Label(new Rect(x + wi + sep, y, wt + 10, alto), texto, s);
        }
    }
}
