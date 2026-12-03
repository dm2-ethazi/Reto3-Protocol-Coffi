using System.Collections.Generic;
using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// Subtítulos de lo que se oye (retratos, elfo): abajo y centrados, con el nombre de quien habla en su color y, si se
    /// quiere, una franja oscura detrás. Respetan los ajustes de accesibilidad (activarlos, fondo y tamaño del texto).
    /// Uso: Subtitulos.Decir("Retrato de Ana", "¡Eh, tú!", 3f, color).
    /// </summary>
    public class Subtitulos : MonoBehaviour
    {
        private struct Linea { public string quien, texto; public float hasta; public Color color; }
        private static readonly Queue<Linea> cola = new Queue<Linea>();
        private static Subtitulos instancia;
        private Linea actual; private bool hay;
        private GUIStyle estilo; private int tam;

        /// <summary>Pone una frase en cola. duracion en segundos (si es 0, según lo larga que sea).</summary>
        public static void Decir(string quien, string texto, float duracion = 0f, Color? color = null)
        {
            if (instancia == null) { var go = new GameObject("Subtitulos"); instancia = go.AddComponent<Subtitulos>(); }
            if (duracion <= 0f) duracion = Mathf.Clamp(1.2f + texto.Length * 0.055f, 2f, 7f);
            cola.Enqueue(new Linea { quien = quien, texto = texto, hasta = duracion, color = color ?? new Color(0.95f, 0.82f, 0.5f) });
        }

        private void Update()
        {
            if (hay && Time.unscaledTime > actual.hasta) hay = false;
            if (!hay && cola.Count > 0) { actual = cola.Dequeue(); actual.hasta += Time.unscaledTime; hay = true; }
        }

        private void OnGUI()
        {
            if (!hay || !AjustesJuego.Actual.subtitulos) return;
            int f = Mathf.RoundToInt(Screen.height * 0.027f * AjustesJuego.EscalaTexto);
            if (estilo == null || tam != f) { tam = f; estilo = new GUIStyle(GUI.skin.label) { fontSize = f, alignment = TextAnchor.MiddleCenter, wordWrap = true, richText = true }; }
            string t = $"<color=#{ColorUtility.ToHtmlStringRGB(actual.color)}><b>{actual.quien}:</b></color> {actual.texto}";
            float w = Screen.width * 0.5f, h = estilo.CalcHeight(new GUIContent(t), w);
            var r = new Rect((Screen.width - w) / 2f, Screen.height * 0.955f - h, w, h);   // por debajo de los avisos; entre los hechizos (izquierda) y "Volver" (derecha)
            var col = GUI.color;
            if (AjustesJuego.Actual.fondoSubtitulos) { GUI.color = new Color(0, 0, 0, 0.6f); GUI.DrawTexture(new Rect(r.x - 14, r.y - 6, r.width + 28, r.height + 12), Texture2D.whiteTexture); }
            GUI.color = col;
            estilo.normal.textColor = Color.white;
            GUI.Label(r, t, estilo);
        }
    }
}
