using Anuario.Juego;
using UnityEngine;
using UnityEngine.InputSystem;

namespace Anuario.Jugador
{
    /// <summary>
    /// Menú de pausa (Esc): Continuar, Ajustes (<see cref="MenuAjustes"/>: pantalla, gráficos, controles y sonido)
    /// y Salir. F1 cambia el preajuste de gráficos en cualquier momento (Baja, Media, Alta, Ultra).
    /// Los ajustes los guarda y aplica <see cref="AjustesJuego"/>.
    /// </summary>
    [DefaultExecutionOrder(50)]
    [RequireComponent(typeof(ControladorPrimeraPersona))]
    public class MenuPausa : MonoBehaviour
    {
        private ControladorPrimeraPersona control;
        private MenuAjustes ajustes;
        private bool abierto;
        private float avisoHasta;
        private GUIStyle titulo, texto, boton;
        private int altoEstilos;

        private void Awake()
        {
            control = GetComponent<ControladorPrimeraPersona>();
            ajustes = GetComponent<MenuAjustes>();
            if (ajustes == null) ajustes = gameObject.AddComponent<MenuAjustes>();
        }

        /// <summary>F1: siguiente preajuste (Personalizada pasa a Baja).</summary>
        private void SiguientePreajuste()
        {
            var p = AjustesJuego.Actual.preajuste;
            AjustesJuego.AplicarPreajuste(p >= AjustesJuego.Preajuste.Ultra ? AjustesJuego.Preajuste.Baja : p + 1);
            avisoHasta = Time.unscaledTime + 2f;
        }

        private void Update()
        {
            var teclado = Keyboard.current;
            if (teclado == null) return;

            if (teclado.f1Key.wasPressedThisFrame && !ajustes.Abierto) SiguientePreajuste();

            // con los ajustes abiertos, Esc es suyo (vuelve a la pausa)
            if (teclado.escapeKey.wasPressedThisFrame && !ajustes.Abierto && ajustes.FrameCierre != Time.frameCount)
            {
                if (abierto) Cerrar();
                else if (!control.Bloqueado) Abrir();   // si está mirando un retrato, Esc es para salir de él
            }
        }

        private void Abrir()
        {
            abierto = true;
            control.Bloqueado = true;
            control.BloquearCursor(false);
        }

        private void Cerrar()
        {
            abierto = false;
            control.Bloqueado = false;
            control.BloquearCursor(true);
        }

        private void Estilos()
        {
            int h = Screen.height;
            if (titulo != null && altoEstilos == h) return;
            altoEstilos = h;
            titulo = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.MiddleCenter, fontSize = Mathf.RoundToInt(h * 0.05f), fontStyle = FontStyle.Bold };
            titulo.normal.textColor = new Color(0.93f, 0.86f, 0.7f);
            texto = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.MiddleCenter, fontSize = Mathf.RoundToInt(h * 0.022f) };
            texto.normal.textColor = new Color(0.8f, 0.78f, 0.72f);
            boton = new GUIStyle(GUI.skin.button) { fontSize = Mathf.RoundToInt(h * 0.028f) };
        }

        private void OnGUI()
        {
            Estilos();
            float w = Screen.width, h = Screen.height;
            string preajuste = AjustesJuego.NombresPreajuste[(int)AjustesJuego.Actual.preajuste];
            if (!abierto)
            {
                if (Time.unscaledTime < avisoHasta)
                    GUI.Label(new Rect(0, h * 0.06f, w, h * 0.05f), "Gráficos: " + preajuste + "   (F1 para cambiar)", texto);
                return;
            }
            if (ajustes.Abierto) return;

            GUI.color = new Color(0, 0, 0, 0.72f);
            GUI.DrawTexture(new Rect(0, 0, w, h), Texture2D.whiteTexture);
            GUI.color = Color.white;

            float bw = w * 0.3f, bh = h * 0.07f, x = (w - bw) / 2f, y = h * 0.3f;
            GUI.Label(new Rect(0, y - h * 0.1f, w, h * 0.08f), "Pausa", titulo);
            if (GUI.Button(new Rect(x, y, bw, bh), "Continuar", boton)) Cerrar();
            y += bh * 1.3f;
            if (GUI.Button(new Rect(x, y, bw, bh), "Ajustes", boton)) ajustes.Abrir(null);
            y += bh * 1.05f;
            GUI.Label(new Rect(0, y, w, bh * 0.8f), "Gráficos: " + preajuste, texto);
            y += bh * 1.1f;
            if (GUI.Button(new Rect(x, y, bw, bh), "Salir", boton))
            {
#if UNITY_EDITOR
                UnityEditor.EditorApplication.isPlaying = false;
#else
                Application.Quit();
#endif
            }
            GUI.Label(new Rect(0, h * 0.86f, w, h * 0.05f), "Esc: volver   ·   F1: cambiar gráficos   ·   E: usar", texto);
        }
    }
}
