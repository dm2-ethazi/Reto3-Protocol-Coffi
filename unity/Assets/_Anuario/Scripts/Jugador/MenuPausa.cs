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
        private int foco;            // botón elegido con el mando o las flechas (0 Continuar, 1 Ajustes, 2 Salir)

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

            if (Entrada.SiguientePreajuste && !ajustes.Abierto) SiguientePreajuste();

            // con los ajustes abiertos, Esc es suyo (vuelve a la pausa)
            // Esc o Start abren y cierran la pausa; B también la cierra
            bool pausa = Entrada.Pausa || (abierto && Entrada.Volver);
            if (pausa && !ajustes.Abierto && ajustes.FrameCierre != Time.frameCount && !Anuario.Juego.MenuPrincipal.Activo)
            {
                if (abierto) Cerrar();
                else if (!control.Bloqueado) Abrir();   // si está mirando un retrato, Esc es para salir de él
            }
            else if (abierto && !ajustes.Abierto)
            {
                var nav = Entrada.Navegar();
                if (nav.y != 0) foco = (foco + 3 - nav.y) % 3;
                if (Entrada.Aceptar) Pulsar(foco);
            }
        }

        private void Pulsar(int boton)
        {
            if (boton == 0) Cerrar();
            else if (boton == 1) ajustes.Abrir(null);
            else
            {
#if UNITY_EDITOR
                UnityEditor.EditorApplication.isPlaying = false;
#else
                Application.Quit();
#endif
            }
        }

        private void Abrir()
        {
            abierto = true; foco = 0;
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

        /// <summary>Recuadro dorado alrededor del botón elegido con el mando.</summary>
        private void Marco(Rect r, int i)
        {
            if (foco != i || !Entrada.UsandoMando) return;
            GUI.color = new Color(0.93f, 0.82f, 0.55f);
            GUI.DrawTexture(new Rect(r.x - 4, r.y - 4, r.width + 8, r.height + 8), Texture2D.whiteTexture);
            GUI.color = Color.white;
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
            Marco(new Rect(x, y, bw, bh), 0);
            if (GUI.Button(new Rect(x, y, bw, bh), "Continuar", boton)) Cerrar();
            y += bh * 1.3f;
            Marco(new Rect(x, y, bw, bh), 1);
            if (GUI.Button(new Rect(x, y, bw, bh), "Ajustes", boton)) ajustes.Abrir(null);
            y += bh * 1.05f;
            GUI.Label(new Rect(0, y, w, bh * 0.8f), "Gráficos: " + preajuste, texto);
            y += bh * 1.1f;
            Marco(new Rect(x, y, bw, bh), 2);
            if (GUI.Button(new Rect(x, y, bw, bh), "Salir", boton))
            {
#if UNITY_EDITOR
                UnityEditor.EditorApplication.isPlaying = false;
#else
                Application.Quit();
#endif
            }
            GUI.Label(new Rect(0, h * 0.86f, w, h * 0.05f), Entrada.UsandoMando ? "A: aceptar   ·   B: volver   ·   Select: cambiar gráficos"
                : "Esc: volver   ·   F1: cambiar gráficos   ·   E: usar", texto);
        }
    }
}
