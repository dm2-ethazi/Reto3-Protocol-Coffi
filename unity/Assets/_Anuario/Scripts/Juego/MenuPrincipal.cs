using Anuario.Jugador;
using Anuario.Interfaz;
using UnityEngine;
using UnityEngine.SceneManagement;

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
        private GUIStyle titulo, subtitulo, pie;
        private int altoEstilos;

        private bool HayPartida => PlayerPrefs.HasKey("Anuario.Progreso.v1") && Progreso.IntroVista;
        private string[] Opciones => new[] { Idioma.T("Continuar", "Continue"), Idioma.T("Nueva partida", "New game"), Idioma.T("Ajustes", "Settings"), Idioma.T("Salir", "Quit") };

        /// <summary>Crea el menú al arrancar.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void Crear()
        {
            Activo = false;
            var c = FindAnyObjectByType<ControladorPrimeraPersona>();
            if (c == null || FindAnyObjectByType<Anuario.Interaccion.Atril>() == null) return;
            if (SaltarLaProximaVez)
            {
                // partida nueva tras recargar la sala: directamente a la caída, sin menú
                SaltarLaProximaVez = false;
                if (!Progreso.IntroVista && c.GetComponent<IntroCaida>() == null) c.gameObject.AddComponent<IntroCaida>();
                return;
            }
            if (c.GetComponent<MenuPrincipal>() != null) return;
            Activo = true;
            c.gameObject.AddComponent<MenuPrincipal>();
        }

        // AfterSceneLoad solo se llama al arrancar el juego: al recargar la sala (Nueva partida, Jugar otra vez) se
        // vuelve a montar el menú o la intro desde aquí
        /// <summary>Escucha la carga de escenas desde el arranque del juego.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.SubsystemRegistration)]
        private static void EscucharCargas()
        {
            SceneManager.sceneLoaded -= AlCargarEscena;
            SceneManager.sceneLoaded += AlCargarEscena;
        }

        /// <summary>Prepara la escena recién cargada.</summary>
        private static void AlCargarEscena(Scene escena, LoadSceneMode modo)
        {
            if (modo == LoadSceneMode.Single && Time.frameCount > 1) Crear();
        }

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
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

        /// <summary>Actualiza el estado en cada fotograma.</summary>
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

        /// <summary>Ejecuta la opción elegida.</summary>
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

        /// <summary>Empieza una partida nueva o continúa la guardada.</summary>
        private void Empezar(bool nueva)
        {
            Activo = false;
            if (camJugador != null) camJugador.enabled = true;
            Destroy(camMenu.gameObject);
            if (nueva) Anuario.Interaccion.FichaPersonaje.ReiniciarContador();
            if (nueva && HayPartida)
            {
                // la sala ya tiene aplicada la partida guardada (jaulas abiertas, emblemas...): se recarga limpia
                Progreso.Borrar();
                Progreso.OlvidarLlaves();
                SaltarLaProximaVez = true;
                Destroy(this);
                SceneManager.LoadScene(SceneManager.GetActiveScene().buildIndex);
                return;
            }
            control.BloquearCursor(true);   // sin esto el ratón no gira hasta el primer clic
            if (nueva) { Progreso.Borrar(); gameObject.AddComponent<IntroCaida>(); }
            else control.Bloqueado = false;
            Destroy(this);
        }

        /// <summary>Texto con una sombra negra difusa (varias copias desplazadas) para leerse sobre la sala sin panel.</summary>
        private static void ConSombra(Rect r, string t, GUIStyle e)
        {
            var c = e.normal.textColor;
            e.normal.textColor = new Color(0, 0, 0, 0.35f); EstiloUI.SinRaton(e);
            float d = Mathf.Max(1f, Screen.height / 540f);
            for (int i = -1; i <= 1; i++)
                for (int j = -1; j <= 1; j++)
                    GUI.Label(new Rect(r.x + i * d + d, r.y + j * d + d, r.width, r.height), t, e);
            e.normal.textColor = c; EstiloUI.SinRaton(e);
            GUI.Label(r, t, e);
        }

        /// <summary>Prepara los estilos de texto del menú.</summary>
        private void Estilos()
        {
            int h = Screen.height;
            if (titulo != null && altoEstilos == h) return;
            altoEstilos = h;
            titulo = new GUIStyle(GUI.skin.label) { font = EstiloUI.Cinzel, fontSize = Mathf.RoundToInt(h * 0.06f), fontStyle = FontStyle.Bold, alignment = TextAnchor.MiddleLeft, wordWrap = false };   // en una línea: el recuadro mide justo el texto
            titulo.normal.textColor = EstiloUI.ColTitulo;
            subtitulo = new GUIStyle(GUI.skin.label) { fontSize = Mathf.RoundToInt(h * 0.026f), fontStyle = FontStyle.Italic, alignment = TextAnchor.MiddleLeft, wordWrap = true };
            subtitulo.normal.textColor = EstiloUI.ColTexto;
            pie = new GUIStyle(GUI.skin.label) { fontSize = Mathf.RoundToInt(h * 0.022f), alignment = TextAnchor.MiddleLeft };
            pie.normal.textColor = EstiloUI.ColApagado;
            EstiloUI.SinRaton(titulo); EstiloUI.SinRaton(subtitulo); EstiloUI.SinRaton(pie);   // que no se iluminen con el ratón
        }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            if (!Activo || ajustes.Abierto) return;
            EstiloUI.Empezar();   // menú principal con el mismo estilo que los ajustes (Brasa): la cripta se ve detrás
            Estilos();
            float W = Screen.width, H = Screen.height;
            var col = GUI.color;
            // sin velo: la sala se ve entera; solo el fundido negro entre salas
            GUI.color = new Color(0, 0, 0, fundido); GUI.DrawTexture(new Rect(0, 0, W, H), Texture2D.whiteTexture);
            GUI.color = col;
            var ops = Opciones;
            string nombreJuego = Idioma.T("El Anuario Perdido", "The Lost Yearbook");
            // sin recuadro: solo el texto sobre la sala, con una sombra suave para que se lea (Ivan no quiere panel)
            float x = W * 0.07f, y = H * 0.18f, pad = H * 0.045f;
            float ancho = Mathf.Max(W * 0.3f, titulo.CalcSize(new GUIContent(nombreJuego)).x + 2 * pad);
            float alto = H * 0.06f, altoBotones = ops.Length * alto * 1.12f;
            var marco = new Rect(x, y, ancho, pad + H * 0.2f + altoBotones + H * 0.07f + pad * 0.5f);
            float cx = marco.x + pad, cw = marco.width - 2 * pad, cy = marco.y + pad;
            ConSombra(new Rect(cx, cy, cw, H * 0.09f), nombreJuego, titulo);
            ConSombra(new Rect(cx, cy + H * 0.09f, cw, H * 0.06f), Idioma.T("Escapa de la cripta con el anuario de la promoción", "Escape the crypt with the class yearbook"), subtitulo);
            EstiloUI.Separador(cx, cy + H * 0.165f, cw);
            cy += H * 0.2f;
            // con la confirmación abierta no se dibujan los botones del menú: quedaban debajo y se pulsaban a la vez
            for (int i = 0; i < ops.Length && !confirmarNueva; i++)
            {
                bool activa = i != 0 || HayPartida;
                var r = new Rect(cx, cy + i * alto * 1.12f, cw, alto);
                if (EstiloUI.ZonaBoton(r, ops[i], 0.028f).Contains(Event.current.mousePosition) && activa) foco = i;   // ratón sobre el texto: pasa a ser la elegida
                GUI.enabled = activa;
                // la opción elegida (ratón, flechas o mando) brilla como una brasa, igual que en pausa y ajustes
                if (EstiloUI.Boton(r, ops[i], foco == i && activa, 0.028f)) Elegir(i);
                GUI.enabled = true;
            }
            ConSombra(new Rect(cx, marco.yMax - pad * 0.5f - H * 0.05f, cw, H * 0.04f), Entrada.UsandoMando ? Idioma.T($"Cruceta: elegir   ·   {Entrada.Boton("sur")}: aceptar", $"D-pad: choose   ·   {Entrada.Boton("sur")}: accept") : Idioma.T("Ratón o flechas: elegir   ·   Intro: aceptar", "Mouse or arrows: choose   ·   Enter: accept"), pie);
            if (confirmarNueva)
            {
                EstiloUI.Velo(0.8f);
                var panel = new Rect(W * 0.3f, H * 0.34f, W * 0.4f, H * 0.3f);
                EstiloUI.Panel(panel);
                GUI.Label(new Rect(panel.x, panel.y + H * 0.03f, panel.width, H * 0.05f), Idioma.T("¿Empezar de nuevo?", "Start over?"), EstiloUI.Titulo(0.034f));
                EstiloUI.Separador(panel.x + panel.width * 0.2f, panel.y + H * 0.09f, panel.width * 0.6f);
                GUI.Label(new Rect(panel.x + 20, panel.y + H * 0.105f, panel.width - 40, H * 0.05f), Idioma.T("Se perderá la partida guardada.", "Your saved game will be lost."), EstiloUI.Texto(0.026f, TextAnchor.MiddleCenter));
                float bw = panel.width * 0.4f, bh = H * 0.062f, by = panel.yMax - bh - H * 0.03f;
                if (EstiloUI.Boton(new Rect(panel.x + panel.width * 0.07f, by, bw, bh), Entrada.UsandoMando ? $"({Entrada.Boton("sur")}) {Idioma.T("Sí, empezar", "Yes, start")}" : Idioma.T("Sí, empezar", "Yes, start"), Entrada.UsandoMando, 0.022f)) Empezar(true);   // marcado fijo solo con mando; con ratón, al pasar por encima
                if (EstiloUI.Boton(new Rect(panel.xMax - panel.width * 0.07f - bw, by, bw, bh), Entrada.UsandoMando ? $"({Entrada.Boton("este")}) No" : "No", false, 0.022f)) confirmarNueva = false;
            }
        }
    }
}
