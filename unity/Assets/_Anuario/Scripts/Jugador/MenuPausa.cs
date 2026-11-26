using UnityEngine;
using UnityEngine.InputSystem;

namespace Anuario.Jugador
{
    /// <summary>
    /// Menú de pausa (Esc) con el selector de calidad gráfica, y F1 para cambiarla en cualquier momento.
    /// Niveles (Project Settings > Quality): "Alta" para PCs con gráfica y "Clase" para los equipos
    /// del aula (render al 85 %, sin SSAO, sombras más pequeñas, texturas a 1K y menos partículas).
    /// La elección se guarda en PlayerPrefs y se recupera al arrancar.
    /// </summary>
    [DefaultExecutionOrder(50)]
    [RequireComponent(typeof(ControladorPrimeraPersona))]
    public class MenuPausa : MonoBehaviour
    {
        public const string NivelAlto = "Alta";
        public const string NivelClase = "Clase";
        private const string Clave = "Anuario.Calidad";

        private ControladorPrimeraPersona control;
        private bool abierto;
        private float avisoHasta;
        private GUIStyle titulo, texto, boton;

        private void Awake()
        {
            control = GetComponent<ControladorPrimeraPersona>();
            string guardado = PlayerPrefs.GetString(Clave, "");
            if (guardado != "") Aplicar(guardado, false);
        }

        public static string NivelActual => QualitySettings.names[QualitySettings.GetQualityLevel()];

        /// <summary>Cambia de nivel por nombre (si existe) y lo recuerda.</summary>
        public void Aplicar(string nombre, bool avisar = true)
        {
            int i = System.Array.IndexOf(QualitySettings.names, nombre);
            if (i < 0) return;
            QualitySettings.SetQualityLevel(i, true);
            PlayerPrefs.SetString(Clave, nombre);
            PlayerPrefs.Save();
            if (avisar) avisoHasta = Time.unscaledTime + 2f;
        }

        private void Alternar() => Aplicar(NivelActual == NivelClase ? NivelAlto : NivelClase);

        private void Update()
        {
            var teclado = Keyboard.current;
            if (teclado == null) return;

            if (teclado.f1Key.wasPressedThisFrame) Alternar();

            if (teclado.escapeKey.wasPressedThisFrame)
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
            if (titulo != null) return;
            int h = Screen.height;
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
            if (!abierto)
            {
                if (Time.unscaledTime < avisoHasta)
                    GUI.Label(new Rect(0, h * 0.06f, w, h * 0.05f), "Calidad: " + NivelActual + "   (F1 para cambiar)", texto);
                return;
            }

            GUI.color = new Color(0, 0, 0, 0.72f);
            GUI.DrawTexture(new Rect(0, 0, w, h), Texture2D.whiteTexture);
            GUI.color = Color.white;

            float bw = w * 0.3f, bh = h * 0.07f, x = (w - bw) / 2f, y = h * 0.3f;
            GUI.Label(new Rect(0, y - h * 0.1f, w, h * 0.08f), "Pausa", titulo);
            if (GUI.Button(new Rect(x, y, bw, bh), "Continuar", boton)) Cerrar();
            y += bh * 1.3f;
            if (GUI.Button(new Rect(x, y, bw, bh), "Calidad: " + NivelActual, boton)) Alternar();
            y += bh * 1.05f;
            GUI.Label(new Rect(0, y, w, bh * 0.8f), NivelActual == NivelClase
                ? "Clase: para ordenadores sin tarjeta gráfica (60 FPS)" : "Alta: sombras, oclusión ambiental y texturas a tope", texto);
            y += bh * 1.1f;
            if (GUI.Button(new Rect(x, y, bw, bh), "Salir", boton))
            {
#if UNITY_EDITOR
                UnityEditor.EditorApplication.isPlaying = false;
#else
                Application.Quit();
#endif
            }
            GUI.Label(new Rect(0, h * 0.86f, w, h * 0.05f), "Esc: volver   ·   F1: cambiar calidad   ·   E: usar", texto);
        }
    }
}
