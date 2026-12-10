using System;
using System.Collections.Generic;
using UnityEngine;

namespace Anuario.Juego
{
    public enum Casa { Gryffindor, Hufflepuff, Ravenclaw, Slytherin }

    /// <summary>
    /// Progreso de la partida (de momento sin la API). En cada casa revolotean llaves aladas (<see cref="LlaveAlada"/>):
    /// derribarlas todas con el Rayo abre la jaula (<see cref="JaulaEmblema"/>) donde está su emblema. Cada emblema
    /// colocado en el atril abre la reja de la casa siguiente (Gryffindor → Hufflepuff → Ravenclaw → Slytherin) y rompe una
    /// cadena de Dobby, el elfo encerrado en la sala común (<see cref="ElfoEncadenado"/>). Con los cuatro el elfo queda libre y
    /// abre la cámara de las criptas: se coge el anuario perdido y se escapa por la salida (<see cref="SalidaCripta"/>).
    /// Se guarda en PlayerPrefs al colocar un emblema, al abrir una jaula y al cerrar el juego.
    /// </summary>
    public static class Progreso
    {
        private const string Clave = "Anuario.Progreso.v1";
        private static int encontrados, colocados, jaulas, paginas, totalPaginas;
        private static bool introVista, notaLeida, anuarioEncontrado, escapado, cargado, ultimaPagina;
        // llaves aladas: cuántas hay en cada casa y cuántas se han derribado (no se guarda: al volver a entrar revolotean otra vez)
        private static readonly int[] llavesTotal = new int[4], llavesCaidas = new int[4];

        /// <summary>Se lanza cada vez que cambia algo (para el HUD, las rejas, etc.).</summary>
        public static event Action Cambio;
        /// <summary>Avisos cortos en pantalla ("La reja de Hufflepuff se ha abierto").</summary>
        public static event Action<string> Aviso;

        public static readonly Casa[] Orden = { Casa.Gryffindor, Casa.Hufflepuff, Casa.Ravenclaw, Casa.Slytherin };

        private static void Cargar()
        {
            if (cargado) return;
            cargado = true;
            var s = PlayerPrefs.GetString(Clave, "");
            var p = s.Split(';');
            if (p.Length >= 5)
            {
                int.TryParse(p[0], out encontrados); int.TryParse(p[1], out colocados);
                introVista = p[2] == "1"; notaLeida = p[3] == "1"; anuarioEncontrado = p[4] == "1";
            }
            if (p.Length >= 7) { int.TryParse(p[5], out jaulas); escapado = p[6] == "1"; }
            if (p.Length >= 8) int.TryParse(p[7], out paginas);
            if (p.Length >= 9) ultimaPagina = p[8] == "1";
        }

        public static void Guardar()
        {
            Cargar();
            PlayerPrefs.SetString(Clave, $"{encontrados};{colocados};{(introVista ? 1 : 0)};{(notaLeida ? 1 : 0)};{(anuarioEncontrado ? 1 : 0)};{jaulas};{(escapado ? 1 : 0)};{paginas};{(ultimaPagina ? 1 : 0)}");
            PlayerPrefs.Save();
        }

        public static void Borrar()
        {
            PlayerPrefs.DeleteKey(Clave);
            encontrados = colocados = jaulas = paginas = 0; introVista = notaLeida = anuarioEncontrado = escapado = ultimaPagina = false; cargado = true;
            System.Array.Clear(llavesCaidas, 0, 4);
            VisionHasta = 0f;
            Anuario.Interaccion.FichaPersonaje.ReiniciarContador();   // los cuadros vuelven a estar tapados
            Cambio?.Invoke();
        }

        private static int Bit(Casa c) => 1 << (int)c;
        public static bool Encontrado(Casa c) { Cargar(); return (encontrados & Bit(c)) != 0; }
        public static bool Colocado(Casa c) { Cargar(); return (colocados & Bit(c)) != 0; }
        public static bool EnMano(Casa c) => Encontrado(c) && !Colocado(c);
        public static int NumColocados { get { Cargar(); int n = 0; foreach (var c in Orden) if (Colocado(c)) n++; return n; } }
        public static bool Completo => NumColocados == 4;
        public static bool IntroVista { get { Cargar(); return introVista; } set { Cargar(); introVista = value; Guardar(); } }
        public static bool NotaLeida { get { Cargar(); return notaLeida; } set { Cargar(); notaLeida = value; Cambio?.Invoke(); } }
        /// <summary>El anuario se ha cogido del atril (con los cuatro emblemas puestos).</summary>
        public static bool AnuarioEncontrado { get { Cargar(); return anuarioEncontrado; } }
        /// <summary>La última página del anuario (la de las firmas de la promoción), en el cofre de las criptas.</summary>
        public static bool UltimaPagina { get { Cargar(); return ultimaPagina; } }

        public static void EncontrarUltimaPagina()
        {
            Cargar();
            if (ultimaPagina) return;
            ultimaPagina = true; Guardar();
            Avisar("La última página vuelve a su sitio: el anuario está completo");
            Cambio?.Invoke();
        }

        public static void Avisar(string texto) => Aviso?.Invoke(texto);

        // ------------------------------------------------------------------ llaves aladas y jaulas
        public static bool JaulaAbierta(Casa c) { Cargar(); return (jaulas & Bit(c)) != 0; }
        public static int LlavesTotal(Casa c) => llavesTotal[(int)c];
        public static int LlavesCaidas(Casa c) => llavesCaidas[(int)c];

        /// <summary>Cada llave se apunta al arrancar (así cada casa puede tener las que quiera).</summary>
        public static void RegistrarLlave(Casa c) => llavesTotal[(int)c]++;
        public static void OlvidarLlave(Casa c) => llavesTotal[(int)c] = Mathf.Max(0, llavesTotal[(int)c] - 1);
        /// <summary>Antes de recargar la sala: las llaves se vuelven a apuntar al arrancar y si no se contarían dos veces.</summary>
        public static void OlvidarLlaves() => System.Array.Clear(llavesTotal, 0, llavesTotal.Length);

        public static void LlaveDerribada(Casa c)
        {
            Cargar();
            int i = (int)c; llavesCaidas[i]++;
            int quedan = llavesTotal[i] - llavesCaidas[i];
            if (JaulaAbierta(c)) return;
            if (quedan > 0) { Avisar(quedan == 1 ? $"Queda una llave de {c}" : $"Quedan {quedan} llaves de {c}"); Cambio?.Invoke(); return; }
            jaulas |= Bit(c); Guardar();
            Avisar($"Las llaves de {c} abren su jaula: el emblema es tuyo");
            Cambio?.Invoke();
        }

        // ------------------------------------------------------------------ prueba de cada ala
        /// <summary>Cada ala tiene su prueba para conseguir las llaves de su jaula (ya no es todo disparar):
        /// Gryffindor (valor) las derriba con el Rayo; Hufflepuff (paciencia) las busca dormidas por la sala y las coge con E;
        /// Ravenclaw (ingenio) solo las ve con la visión de la bola de cristal y las atrae con Abrir; Slytherin (astucia)
        /// las deslumbra con Lumos y las coge del suelo antes de que despierten.</summary>
        public static string NombrePrueba(Casa c) =>
            c == Casa.Gryffindor ? "Prueba del valor" : c == Casa.Hufflepuff ? "Prueba de la paciencia" :
            c == Casa.Ravenclaw ? "Prueba del ingenio" : "Prueba de la astucia";

        public static string PistaPrueba(Casa c) =>
            c == Casa.Gryffindor ? "las llaves de Gryffindor vuelan y huyen: derríbalas con el Rayo (tecla 1). Una está en el cofre tapado por escombros" :
            c == Casa.Hufflepuff ? "las llaves de Hufflepuff duermen escondidas sobre los muebles de la cocina: búscalas y cógelas con E. Una está en el cofre sellado (hechizo Abrir)" :
            c == Casa.Ravenclaw ? "las llaves de Ravenclaw son invisibles: mira en la bola de cristal para verlas y atráelas con el hechizo Abrir (tecla 3)" :
            "las llaves de Slytherin solo se ven con Lumos (tecla 2): mantén la luz sobre una hasta que caiga deslumbrada y cógela con E antes de que despierte. Otra duerme bajo el sello del sarcófago";

        // ------------------------------------------------------------------ visión de la bola de cristal
        /// <summary>Hasta cuándo dura la visión de la bola: lo escondido (llaves, páginas en cofres) brilla en azul,
        /// las llaves de Ravenclaw se dejan ver y el mapa de la galería las marca.</summary>
        public static float VisionHasta;
        public static bool Vision => Time.time < VisionHasta;
        public static float VisionQueda => Mathf.Max(0f, VisionHasta - Time.time);

        public static void EmpezarVision(float segundos)
        {
            bool nueva = !Vision;
            VisionHasta = Time.time + segundos;
            if (nueva) Avisar($"La visión de la bola dura {Mathf.RoundToInt(segundos)} s: lo escondido brilla en azul");
            Cambio?.Invoke();
        }

        // ------------------------------------------------------------------ páginas sueltas del anuario (coleccionables)
        public static void RegistrarPagina(int n) => totalPaginas = Mathf.Max(totalPaginas, n + 1);
        public static int TotalPaginas => totalPaginas;
        public static bool PaginaEncontrada(int n) { Cargar(); return (paginas & (1 << n)) != 0; }
        public static int NumPaginas { get { Cargar(); int c = 0; for (int i = 0; i < 31; i++) if ((paginas & (1 << i)) != 0) c++; return c; } }

        public static void EncontrarPagina(int n)
        {
            Cargar();
            if (PaginaEncontrada(n)) return;
            paginas |= 1 << n; Guardar();
            Avisar($"Página suelta del anuario ({NumPaginas}/{Mathf.Max(totalPaginas, NumPaginas)}): ábrela en el atril");
            Cambio?.Invoke();
        }

        /// <summary>Cadenas del elfo que quedan (una por emblema que falta en el atril).</summary>
        public static int CadenasElfo => 4 - NumColocados;
        public static bool ElfoLibre => Completo;
        public static bool Escapado { get { Cargar(); return escapado; } }

        public static void Escapar()
        {
            Cargar();
            if (escapado) return;
            escapado = true; Guardar(); Cambio?.Invoke();
        }

        public static void Encontrar(Casa c)
        {
            Cargar();
            if (Encontrado(c)) return;
            encontrados |= Bit(c);
            Avisar($"Emblema de {c}. Llévalo al atril del vestíbulo.");
            Cambio?.Invoke();
        }

        /// <summary>Coloca en el atril los emblemas que se llevan encima. Devuelve cuántos se han colocado.</summary>
        public static int ColocarEnAtril()
        {
            Cargar();
            int n = 0;
            foreach (var c in Orden)
            {
                if (!EnMano(c)) continue;
                colocados |= Bit(c); n++;
                var abre = Siguiente(c);
                Avisar(abre.HasValue ? $"El emblema de {c} brilla en el atril: la reja de {abre} se ha abierto y una cadena de Dobby se rompe"
                                     : $"El emblema de {c} brilla en el atril y se rompe la última cadena de Dobby");
            }
            if (n > 0)
            {
                if (Completo) Avisar("Dobby es libre y el anuario está entero: cógelo del atril. Abajo, en las criptas, se oye un portón");
                Guardar();
                Cambio?.Invoke();
            }
            return n;
        }

        public static void EncontrarAnuario()
        {
            Cargar();
            if (anuarioEncontrado) return;
            anuarioEncontrado = true; Guardar();
            Avisar("¡Tienes el anuario! Le falta una página: la última, en el cofre de las criptas");
            Cambio?.Invoke();
        }

        /// <summary>El siguiente paso de la partida, para el objetivo en pantalla (como en cualquier juego).</summary>
        public static string Objetivo()
        {
            Cargar();
            foreach (var c in Orden)
            {
                if (Colocado(c)) continue;
                if (EnMano(c)) return $"Lleva el emblema de {c} al atril del vestíbulo";
                if (JaulaAbierta(c)) return $"Coge el emblema de {c} de su jaula";
                int total = LlavesTotal(c), caidas = LlavesCaidas(c);
                return total > 0 ? $"{NombrePrueba(c)} ({caidas}/{total} llaves): {PistaPrueba(c)}"
                                 : $"Ve a la sala de {c} y busca su jaula";
            }
            if (!AnuarioEncontrado) return "Coge el anuario del atril del vestíbulo: ya tiene los cuatro emblemas";
            if (!UltimaPagina) return "Ve a ver a Dobby a la sala común y baja a las criptas: la última página del anuario está en el cofre del fondo";
            return Escapado ? "" : "Escapa de la cripta por la escalera que sube a la luz";
        }

        private static Casa? Siguiente(Casa c) => (int)c < 3 ? Orden[(int)c + 1] : (Casa?)null;

        /// <summary>
        /// ¿Se puede abrir la reja? El nombre es el del objeto sin "Reja_": Hufflepuff y Hufflepuff_Claustro necesitan
        /// el emblema de Gryffindor; Ravenclaw el de Hufflepuff; Slytherin y Slytherin_Galeria el de Ravenclaw;
        /// Final los cuatro. Las demás no tienen candado.
        /// </summary>
        public static bool RejaAbierta(string nombre)
        {
            if (nombre.StartsWith("Final")) return Completo;
            if (nombre.StartsWith("Hufflepuff")) return Colocado(Casa.Gryffindor);
            if (nombre.StartsWith("Ravenclaw")) return Colocado(Casa.Hufflepuff);
            if (nombre.StartsWith("Slytherin")) return Colocado(Casa.Ravenclaw);
            return true;
        }

        public static bool TryCasa(string texto, out Casa casa)
        {
            foreach (var c in Orden)
                if (texto.Contains(c.ToString())) { casa = c; return true; }
            casa = Casa.Gryffindor; return false;
        }
    }

    /// <summary>Indicador de los cuatro emblemas (arriba a la derecha) y avisos cortos. Se crea solo al arrancar.</summary>
    public class HudProgreso : MonoBehaviour
    {
        private static readonly Color[] Colores = {
            new Color(0.62f, 0.12f, 0.1f), new Color(0.85f, 0.68f, 0.2f), new Color(0.15f, 0.28f, 0.6f), new Color(0.12f, 0.45f, 0.25f) };
        private readonly Queue<string> cola = new Queue<string>();
        private string actual; private float hasta;
        private GUIStyle estilo, letra, objetivo;

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void Crear()
        {
            if (FindAnyObjectByType<Anuario.Interaccion.Atril>() == null) return;   // solo en la sala
            var go = new GameObject("HudProgreso");
            go.AddComponent<HudProgreso>();
        }

        private void OnEnable() => Progreso.Aviso += Encolar;
        private void OnDisable() => Progreso.Aviso -= Encolar;
        private void OnApplicationQuit() => Progreso.Guardar();
        private void Encolar(string t) => cola.Enqueue(t);

        private void Update()
        {
            if (Time.time > hasta && cola.Count > 0) { actual = cola.Dequeue(); hasta = Time.time + 4f; }
            else if (Time.time > hasta) actual = null;
        }

        private void OnGUI()
        {
            if (MenuPrincipal.Activo || (!Progreso.NotaLeida && !Progreso.IntroVista)) return;
            Anuario.Interfaz.EstiloUI.Empezar();
            int h = Screen.height;
            float esc = AjustesJuego.EscalaTexto;   // tamaño del texto (accesibilidad)
            if (estilo != null && estilo.fontSize != Mathf.RoundToInt(h * 0.026f * esc)) { estilo = null; objetivo = null; }
            if (estilo == null)
            {
                estilo = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.MiddleCenter, fontSize = Mathf.RoundToInt(h * 0.026f * esc), wordWrap = true };
                estilo.normal.textColor = Anuario.Interfaz.EstiloUI.Tinta;
                letra = new GUIStyle(GUI.skin.label) { font = Anuario.Interfaz.EstiloUI.Cinzel, alignment = TextAnchor.MiddleCenter, fontSize = Mathf.Max(18, Mathf.RoundToInt(h * 0.022f)), fontStyle = FontStyle.Bold };
                letra.normal.textColor = new Color(1f, 0.95f, 0.85f);
            }
            float s = h * 0.045f, x0 = Screen.width - 4 * (s + 6) - 16, y0 = 16;
            var col = GUI.color;
            // mirando un objeto de cerca (libro, nota, retrato) solo quedan los avisos: casas y objetivo taparían la página
            bool hud = !Anuario.Interaccion.InteraccionJugador.MirandoObjeto;
            for (int i = 0; i < 4 && hud; i++)
            {
                var c = Progreso.Orden[i];
                var r = new Rect(x0 + i * (s + 6), y0, s, s);
                Anuario.Interfaz.EstiloUI.Liso(r, Anuario.Interfaz.EstiloUI.FondoPanel);
                Anuario.Interfaz.EstiloUI.Marco(r, 1f, Anuario.Interfaz.EstiloUI.Oro);
                if (Progreso.Encontrado(c))
                {
                    GUI.color = Progreso.Colocado(c) ? Colores[i] : Colores[i] * new Color(1, 1, 1, 0.55f);
                    GUI.DrawTexture(new Rect(r.x + 3, r.y + 3, r.width - 6, r.height - 6), Texture2D.whiteTexture);
                }
                GUI.color = Color.white;
                GUI.Label(r, c.ToString().Substring(0, 1), letra);
            }
            // objetivo actual, arriba a la izquierda (debajo del contador de FPS si está)
            var obj = hud ? Progreso.Objetivo() : null;
            if (!string.IsNullOrEmpty(obj))
            {
                objetivo ??= new GUIStyle(GUI.skin.label) { alignment = TextAnchor.UpperLeft, fontSize = Mathf.RoundToInt(h * 0.021f * esc), wordWrap = true, richText = true };
                objetivo.normal.textColor = Anuario.Interfaz.EstiloUI.Tinta;
                var ro = new Rect(16, h * 0.06f, Screen.width * 0.32f, h * 0.1f);
                float alto = objetivo.CalcHeight(new GUIContent("Objetivo: " + obj), ro.width);
                Anuario.Interfaz.EstiloUI.Panel(new Rect(ro.x - 12, ro.y - 8, ro.width + 24, alto + 16));
                GUI.color = Color.white; GUI.Label(new Rect(ro.x, ro.y, ro.width, alto), "<color=#FFB561><b>Objetivo:</b></color> " + obj, objetivo);
            }
            if (hud && Progreso.Vision)
            {
                var rv = new Rect(Screen.width - 4 * (s + 6) - 16, y0 + s + 8, 4 * (s + 6) - 6, h * 0.035f);
                Anuario.Interfaz.EstiloUI.Panel(rv);
                var ev = new GUIStyle(estilo) { fontSize = Mathf.RoundToInt(h * 0.019f * esc) };
                ev.normal.textColor = new Color(0.6f, 0.8f, 1f);
                GUI.color = Color.white; GUI.Label(rv, $"Visión  {Mathf.CeilToInt(Progreso.VisionQueda)} s", ev);
            }
            if (!string.IsNullOrEmpty(actual))
            {
                // por debajo del recuadro del objetivo (arriba a la izquierda), que antes quedaba tapado
                var r = new Rect(Screen.width * 0.2f, h * 0.2f, Screen.width * 0.6f, h * 0.07f);
                GUI.color = Color.white; Anuario.Interfaz.EstiloUI.Panel(r);
                GUI.Label(new Rect(r.x + 12, r.y, r.width - 24, r.height), actual, estilo);
            }
            GUI.color = col;
        }
    }
}
