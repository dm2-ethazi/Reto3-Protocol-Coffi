using UnityEngine;

namespace Anuario.Jugador
{
    /// <summary>
    /// Iconos de botones en los avisos, como en los juegos: una tecla (E, Esc, Clic...) si se juega con teclado y ratón, o el
    /// botón del mando con su color (A verde, B rojo, X azul, Y amarillo; LB, RB, RT oscuros) si se juega con mando.
    /// Cambia solo según lo último que se ha tocado (<see cref="Entrada.UsandoMando"/>). Todo dibujado con IMGUI.
    /// </summary>
    public static class Botones
    {
        public enum Accion { Usar, Volver, Lanzar, Siguiente, Anterior, Saltar, Pausa, Aceptar, Mapa }

        private static Texture2D circulo, tecla;
        private static GUIStyle letra;
        private static int altoLetra;

        private static string Tecla(Accion a) => a switch
        {
            Accion.Usar => "E", Accion.Volver => "Esc", Accion.Lanzar => "Clic", Accion.Siguiente => "Rueda",
            Accion.Anterior => "Rueda", Accion.Saltar => "Espacio", Accion.Pausa => "Esc", Accion.Aceptar => "Intro", _ => "M"
        };

        private static string Mando(Accion a) => a switch
        {
            Accion.Usar => "X", Accion.Volver => "B", Accion.Lanzar => "RT", Accion.Siguiente => "RB",
            Accion.Anterior => "LB", Accion.Saltar => "A", Accion.Pausa => "☰", Accion.Aceptar => "A", _ => "⧉"
        };

        private static Color ColorMando(string b) => b switch
        {
            "A" => new Color(0.25f, 0.65f, 0.25f), "B" => new Color(0.75f, 0.2f, 0.18f),
            "X" => new Color(0.2f, 0.42f, 0.8f), "Y" => new Color(0.85f, 0.7f, 0.15f), _ => new Color(0.22f, 0.22f, 0.24f)
        };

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
            string t = Entrada.UsandoMando ? Mando(a) : Tecla(a);
            if (Entrada.UsandoMando && t.Length <= 1) return alto;
            return Mathf.Max(alto, letra.CalcSize(new GUIContent(t)).x + alto * 0.6f);
        }

        /// <summary>Dibuja el icono de la acción en r (alto = r.height) y devuelve su ancho.</summary>
        public static float Icono(Rect r, Accion a)
        {
            float w = Ancho(a, r.height); r.width = w;
            var col = GUI.color;
            if (Entrada.UsandoMando)
            {
                string b = Mando(a); bool redondo = b.Length <= 1;
                GUI.color = ColorMando(b) * new Color(1, 1, 1, col.a);
                GUI.DrawTexture(r, redondo ? circulo : tecla);
                letra.normal.textColor = Color.white;
                GUI.color = col; GUI.Label(r, b, letra);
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

        /// <summary>Un aviso centrado en la zona: [icono] texto. Con sombra para leerse sobre cualquier fondo.</summary>
        public static void Aviso(Rect zona, Accion a, string texto, GUIStyle estilo)
        {
            float alto = estilo.fontSize * 1.5f;
            float wt = estilo.CalcSize(new GUIContent(texto)).x, wi = Ancho(a, alto), sep = alto * 0.35f;
            float x = zona.center.x - (wi + sep + wt) / 2f, y = zona.center.y - alto / 2f;
            Icono(new Rect(x, y, wi, alto), a);
            var s = new GUIStyle(estilo) { alignment = TextAnchor.MiddleLeft };
            var c = s.normal.textColor; s.normal.textColor = new Color(0, 0, 0, 0.8f);
            GUI.Label(new Rect(x + wi + sep + 2, y + 2, wt + 10, alto), texto, s);
            s.normal.textColor = c;
            GUI.Label(new Rect(x + wi + sep, y, wt + 10, alto), texto, s);
        }
    }
}
