using Anuario.Jugador;
using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// Menú principal al arrancar: Continuar (si hay partida), Nueva partida, Ajustes y Salir, con la propia mazmorra de
    /// fondo (una cámara recorre despacio varias salas). Con teclado y ratón o con mando (Entrada). "Nueva partida" borra
    /// el progreso y empieza con la caída (IntroCaida); "Continuar" deja al jugador donde está.
    /// Se crea solo al cargar la sala. "Jugar otra vez" desde el final se lo salta (<see cref="SaltarLaProximaVez"/>).
    /// </summary>
    public class MenuPrincipal : MonoBehaviour
    {
        /// <summary>Verdadero mientras se ve el menú (la pausa, el HUD y la intro esperan).</summary>
        public static bool Activo { get; private set; }
        /// <summary>Lo pone el final antes de recargar la sala: se empieza directamente una partida nueva.</summary>
        public static bool SaltarLaProximaVez;

        private ControladorPrimeraPersona control;
        private MenuAjustes ajustes;
        private Camera camMenu, camJugador;
        private Vector3[] puntos;
        private float t, fundido = 1f;
        private int foco;
        private bool confirmarNueva;
        private GUIStyle titulo, subtitulo, boton, botonFoco, pie;
        private int altoEstilos;

        private bool HayPartida => PlayerPrefs.HasKey("Anuario.Progreso.v1") && Progreso.IntroVista;
        private string[] Opciones => new[] { "Continuar", "Nueva partida", "Ajustes", "Salir" };

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void Crear()
        {
            Activo = false;
            var c = FindAnyObjectByType<ControladorPrimeraPersona>();
            if (c == null || FindAnyObjectByType<Anuario.Interaccion.Atril>() == null) return;
            if (SaltarLaProximaVez) { SaltarLaProximaVez = false; return; }   // IntroCaida ya se crea sola (progreso borrado)
            Activo = true;
            c.gameObject.AddComponent<MenuPrincipal>();
        }

        private void Start()
        {
            control = GetComponent<ControladorPrimeraPersona>();
            ajustes = GetComponent<MenuAjustes>();
            if (ajustes == null) ajustes = gameObject.AddComponent<MenuAjustes>();
            var intro = GetComponent<IntroCaida>(); if (intro != null) Destroy(intro);   // la caída empieza al elegir Nueva partida
            control.Bloqueado = true; control.BloquearCursor(false);
            foco = HayPartida ? 0 : 1;
            // cámara de fondo: va de sala en sala (las sondas de reflejos marcan el centro de cada una)
            camJugador = Camera.main;
            var go = new GameObject("CamaraMenu"); camMenu = go.AddComponent<Camera>();
            if (camJugador != null) { camMenu.CopyFrom(camJugador); camJugador.enabled = false; }
            camMenu.depth = 10;
            var sondas = FindObjectsByType<ReflectionProbe>(FindObjectsSortMode.None);
            System.Array.Sort(sondas, (a, b) => string.CompareOrdinal(a.name + a.transform.position.x, b.name + b.transform.position.x));
            var lista = new System.Collections.Generic.List<Vector3>();
            foreach (var s in sondas) { var c = s.transform.position + s.center; lista.Add(new Vector3(c.x, c.y, c.z)); }
            puntos = lista.Count > 0 ? lista.ToArray() : new[] { transform.position + Vector3.up * 2f };
            t = Random.value * puntos.Length;
        }

        private void Update()
        {
            if (!Activo) return;
            // recorrido: 12 s por sala, girando despacio alrededor del centro y fundiendo a negro al cambiar
            t += Time.unscaledDeltaTime / 12f;
            int i = Mathf.FloorToInt(t) % puntos.Length; float f = t - Mathf.Floor(t);
            var c = puntos[i]; float a = (f * 70f + i * 47f) * Mathf.Deg2Rad;
            if (Physics.Raycast(c, Vector3.down, out var h, 20f, ~0, QueryTriggerInteraction.Ignore)) c.y = h.point.y + 1.9f;
            var pos = c + new Vector3(Mathf.Cos(a), 0f, Mathf.Sin(a)) * 2.5f;
            camMenu.transform.SetPositionAndRotation(pos, Quaternion.LookRotation(c - pos + Vector3.down * 0.4f));
            fundido = Mathf.Max(Mathf.Clamp01(1f - f * 6f), Mathf.Clamp01((f - 0.9f) * 10f));
            if (ajustes.Abierto) return;
            if (confirmarNueva)
            {
                if (Entrada.Aceptar) Empezar(true); else if (Entrada.Volver) confirmarNueva = false;
                return;
            }
            var nav = Entrada.Navegar();
            if (nav.y != 0) { do foco = (foco - nav.y + 4) % 4; while (foco == 0 && !HayPartida); }
            if (Entrada.Aceptar) Elegir(foco);
        }

        private void Elegir(int i)
        {
            if (i == 0 && HayPartida) Empezar(false);
            else if (i == 1) { if (HayPartida) confirmarNueva = true; else Empezar(true); }
            else if (i == 2) ajustes.Abrir(null);
            else if (i == 3)
            {
#if UNITY_EDITOR
                UnityEditor.EditorApplication.isPlaying = false;
#else
                Application.Quit();
#endif
            }
        }

        private void Empezar(bool nueva)
        {
            Activo = false;
            if (camJugador != null) camJugador.enabled = true;
            Destroy(camMenu.gameObject);
            if (nueva) { Progreso.Borrar(); gameObject.AddComponent<IntroCaida>(); }
            else { control.Bloqueado = false; control.BloquearCursor(true); }
            Destroy(this);
        }

        private void Estilos()
        {
            int h = Screen.height;
            if (titulo != null && altoEstilos == h) return;
            altoEstilos = h;
            titulo = new GUIStyle(GUI.skin.label) { fontSize = Mathf.RoundToInt(h * 0.075f), fontStyle = FontStyle.Bold, alignment = TextAnchor.MiddleLeft };
            titulo.normal.textColor = new Color(0.93f, 0.82f, 0.55f);
            subtitulo = new GUIStyle(GUI.skin.label) { fontSize = Mathf.RoundToInt(h * 0.024f), fontStyle = FontStyle.Italic, alignment = TextAnchor.MiddleLeft };
            subtitulo.normal.textColor = new Color(0.8f, 0.76f, 0.68f);
            boton = new GUIStyle(GUI.skin.label) { fontSize = Mathf.RoundToInt(h * 0.034f), alignment = TextAnchor.MiddleLeft };
            boton.normal.textColor = new Color(0.78f, 0.74f, 0.66f); boton.hover.textColor = Color.white;
            botonFoco = new GUIStyle(boton) { fontStyle = FontStyle.Bold }; botonFoco.normal.textColor = new Color(0.98f, 0.88f, 0.6f);
            pie = new GUIStyle(GUI.skin.label) { fontSize = Mathf.RoundToInt(h * 0.018f), alignment = TextAnchor.LowerLeft };
            pie.normal.textColor = new Color(0.6f, 0.57f, 0.5f);
        }

        private void OnGUI()
        {
            if (!Activo || ajustes.Abierto) return;
            Estilos();
            float W = Screen.width, H = Screen.height;
            var col = GUI.color;
            // degradado oscuro a la izquierda para leer el menú y fundido entre salas
            for (int k = 0; k < 24; k++) { GUI.color = new Color(0, 0, 0, 0.75f * (1f - k / 24f)); GUI.DrawTexture(new Rect(k * W * 0.025f, 0, W * 0.025f + 1, H), Texture2D.whiteTexture); }
            GUI.color = new Color(0, 0, 0, fundido); GUI.DrawTexture(new Rect(0, 0, W, H), Texture2D.whiteTexture);
            GUI.color = col;
            float x = W * 0.08f, y = H * 0.22f;
            GUI.Label(new Rect(x, y, W * 0.6f, H * 0.1f), "El Anuario Perdido", titulo);
            GUI.Label(new Rect(x, y + H * 0.09f, W * 0.6f, H * 0.05f), "Escapa de la cripta con el anuario de la promoción", subtitulo);
            y += H * 0.22f;
            var ops = Opciones;
            for (int i = 0; i < ops.Length; i++)
            {
                bool activa = i != 0 || HayPartida;
                var r = new Rect(x, y + i * H * 0.075f, W * 0.3f, H * 0.065f);
                if (r.Contains(Event.current.mousePosition) && activa) foco = i;
                GUI.enabled = activa;
                if (GUI.Button(r, (foco == i ? "›  " : "   ") + ops[i], foco == i ? botonFoco : boton)) Elegir(i);
                GUI.enabled = true;
            }
            GUI.Label(new Rect(x, H * 0.9f, W * 0.8f, H * 0.05f), Entrada.UsandoMando ? "Cruceta: elegir   ·   A: aceptar" : "Ratón o flechas: elegir   ·   Intro: aceptar", pie);
            if (confirmarNueva)
            {
                GUI.color = new Color(0, 0, 0, 0.8f); GUI.DrawTexture(new Rect(0, 0, W, H), Texture2D.whiteTexture); GUI.color = col;
                GUI.Label(new Rect(x, H * 0.4f, W * 0.8f, H * 0.08f), "¿Empezar de nuevo? Se perderá la partida guardada.", subtitulo);
                if (GUI.Button(new Rect(x, H * 0.5f, W * 0.2f, H * 0.06f), Entrada.UsandoMando ? "(A) Sí, empezar" : "Sí, empezar", botonFoco)) Empezar(true);
                if (GUI.Button(new Rect(x + W * 0.22f, H * 0.5f, W * 0.2f, H * 0.06f), Entrada.UsandoMando ? "(B) No" : "No", boton)) confirmarNueva = false;
            }
        }
    }
}
