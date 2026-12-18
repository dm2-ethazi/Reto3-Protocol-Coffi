using Anuario.Interfaz;
using Anuario.Jugador;
using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// Inicio de la partida: el protagonista ha caído por el boquete del techo del vestíbulo. Pantalla negra, se oye
    /// el eco, y la vista se levanta desde el suelo entre los escombros. Solo la primera vez (Progreso.IntroVista).
    /// Se crea sola al cargar la sala.
    /// </summary>
    public class IntroCaida : MonoBehaviour
    {
        [Tooltip("Posición del suelo donde aparece el jugador, en metros")]
        [SerializeField] private Vector3 dondeCae = new Vector3(-4.6f, 0.05f, 3.4f);
        [Tooltip("Giro horizontal inicial, en grados (mirando hacia la nota y el atril)")]
        [SerializeField] private float yawInicial = 140f;
        [Tooltip("Duración de la intro, en segundos")]
        [SerializeField] private float duracion = 5f;

        private ControladorPrimeraPersona control;
        private Transform camara;
        private Vector3 camPos; private float t; private GUIStyle estilo;

        /// <summary>Crea la introducción al cargar la escena.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void Crear()
        {
            if (Progreso.IntroVista) return;
            var c = FindAnyObjectByType<ControladorPrimeraPersona>();
            if (c == null || FindAnyObjectByType<Anuario.Interaccion.Atril>() == null) return;
            c.gameObject.AddComponent<IntroCaida>();
        }

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            if (MenuPrincipal.Activo) { Destroy(this); return; }   // con el menú delante: la caída empieza al elegir Nueva partida
            control = GetComponent<ControladorPrimeraPersona>();
            camara = Camera.main != null ? Camera.main.transform : GetComponentInChildren<Camera>().transform;
            var cc = GetComponent<CharacterController>();
            if (cc != null) cc.enabled = false;
            transform.SetPositionAndRotation(dondeCae, Quaternion.Euler(0f, yawInicial, 0f));
            if (cc != null) cc.enabled = true;
            control.Bloqueado = true;
            camPos = camara.localPosition;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            t += Time.deltaTime / duracion;
            // tumbado mirando al techo hundido → se incorpora y mira al frente
            float k = Mathf.SmoothStep(0f, 1f, Mathf.Clamp01((t - 0.35f) / 0.65f));
            camara.localPosition = Vector3.Lerp(camPos + Vector3.down * 1.35f, camPos, k);
            camara.localRotation = Quaternion.Euler(Mathf.Lerp(-70f, 8f, k), 0f, Mathf.Lerp(18f, 0f, k));
            if (t >= 1f)
            {
                camara.localPosition = camPos; camara.localRotation = Quaternion.Euler(8f, 0f, 0f);
                control.Bloqueado = false;
                Progreso.IntroVista = true;
                Progreso.Avisar(Idioma.T("Hay un pergamino en el suelo", "There is a scroll on the floor"));
                Destroy(this);
            }
        }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            float negro = 1f - Mathf.Clamp01((t - 0.15f) / 0.45f);
            if (negro <= 0f) return;
            var col = GUI.color;
            GUI.color = new Color(0, 0, 0, negro);
            GUI.DrawTexture(new Rect(0, 0, Screen.width, Screen.height), Texture2D.whiteTexture);
            if (t < 0.35f)
            {
                if (estilo == null) { estilo = new GUIStyle(GUI.skin.label) { font = Anuario.Interfaz.EstiloUI.Cinzel, alignment = TextAnchor.MiddleCenter, fontSize = Mathf.RoundToInt(Screen.height * 0.034f) }; estilo.normal.textColor = Anuario.Interfaz.EstiloUI.Tinta; }
                GUI.color = new Color(1, 1, 1, Mathf.Clamp01(Mathf.Sin(t / 0.35f * Mathf.PI)));
                GUI.Label(new Rect(0, 0, Screen.width, Screen.height), Idioma.T("El suelo cedió bajo tus pies...", "The floor gave way beneath your feet..."), estilo);
            }
            GUI.color = col;
        }
    }
}
