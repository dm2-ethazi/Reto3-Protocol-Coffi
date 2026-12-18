using System;
using System.Collections.Generic;
using UnityEngine;
using Anuario.Interfaz;

namespace Anuario.Juego
{
    /// <summary>Casas de Hogwarts, en el orden de las pruebas.</summary>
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
        private static bool introVista, notaLeida, anuarioEncontrado, escapado, cargado, ultimaPagina, elfoLiberado;
        // llaves aladas: cuántas hay en cada casa y cuántas se han derribado; las derribadas se guardan por nombre
        // (Llave_Gryffindor_2...) en otra clave, así al volver a entrar no revolotean otra vez
        private static readonly int[] llavesTotal = new int[4], llavesCaidas = new int[4];
        private const string ClaveLlaves = "Anuario.Llaves.v1";
        private static HashSet<string> llavesGuardadas;
        // tiempo jugado en segundos (sin menús ni pausa), para la pantalla final; se guarda con la partida
        private static float segundos;

        /// <summary>Se lanza cada vez que cambia algo (para el HUD, las rejas, etc.).</summary>
        public static event Action Cambio;
        /// <summary>Avisos cortos en pantalla ("La reja de Hufflepuff se ha abierto").</summary>
        public static event Action<string> Aviso;

        public static readonly Casa[] Orden = { Casa.Gryffindor, Casa.Hufflepuff, Casa.Ravenclaw, Casa.Slytherin };

        /// <summary>Lee la partida guardada la primera vez.</summary>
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
            if (p.Length >= 10) elfoLiberado = p[9] == "1";
            if (p.Length >= 11) float.TryParse(p[10], System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out segundos);
        }

        /// <summary>Guarda la partida.</summary>
        public static void Guardar()
        {
            Cargar();
            PlayerPrefs.SetString(Clave, $"{encontrados};{colocados};{(introVista ? 1 : 0)};{(notaLeida ? 1 : 0)};{(anuarioEncontrado ? 1 : 0)};{jaulas};{(escapado ? 1 : 0)};{paginas};{(ultimaPagina ? 1 : 0)};{(elfoLiberado ? 1 : 0)};{segundos.ToString("0", System.Globalization.CultureInfo.InvariantCulture)}");
            PlayerPrefs.Save();
        }

        /// <summary>Borra la partida.</summary>
        public static void Borrar()
        {
            PlayerPrefs.DeleteKey(Clave); PlayerPrefs.DeleteKey(ClaveLlaves);
            llavesGuardadas = new HashSet<string>(); segundos = 0f;
            encontrados = colocados = jaulas = paginas = 0; introVista = notaLeida = anuarioEncontrado = escapado = ultimaPagina = elfoLiberado = false; cargado = true;
            System.Array.Clear(llavesCaidas, 0, 4);
            VisionHasta = 0f;
            Anuario.Interaccion.FichaPersonaje.ReiniciarContador();   // los cuadros vuelven a estar tapados
            Cambio?.Invoke();
        }

        /// <summary>Bit que representa a la casa.</summary>
        private static int Bit(Casa c) => 1 << (int)c;
        /// <summary>Indica si ya se encontró el emblema.</summary>
        public static bool Encontrado(Casa c) { Cargar(); return (encontrados & Bit(c)) != 0; }
        /// <summary>Indica si el emblema ya está en su sitio.</summary>
        public static bool Colocado(Casa c) { Cargar(); return (colocados & Bit(c)) != 0; }
        /// <summary>Indica si se lleva el emblema sin colocar.</summary>
        public static bool EnMano(Casa c) => Encontrado(c) && !Colocado(c);
        public static int NumColocados { get { Cargar(); int n = 0; foreach (var c in Orden) if (Colocado(c)) n++; return n; } }
        public static bool Completo => NumColocados == 4;
        public static bool IntroVista { get { Cargar(); return introVista; } set { Cargar(); introVista = value; Guardar(); } }
        public static bool NotaLeida { get { Cargar(); return notaLeida; } set { Cargar(); notaLeida = value; Cambio?.Invoke(); } }
        /// <summary>El anuario se ha cogido del atril (con los cuatro emblemas puestos).</summary>
        public static bool AnuarioEncontrado { get { Cargar(); return anuarioEncontrado; } }
        /// <summary>La última página del anuario (la de las firmas de la promoción), en el cofre de las criptas.</summary>
        public static bool UltimaPagina { get { Cargar(); return ultimaPagina; } }

        /// <summary>Anota que se encontró la última página.</summary>
        public static void EncontrarUltimaPagina()
        {
            Cargar();
            if (ultimaPagina) return;
            ultimaPagina = true; Guardar();
            Avisar(Idioma.T("La última página vuelve a su sitio: el anuario está completo", "The last page returns to its place: the yearbook is complete"));
            Cambio?.Invoke();
        }

        /// <summary>Envía un aviso a la pantalla.</summary>
        public static void Avisar(string texto) => Aviso?.Invoke(texto);

        // ------------------------------------------------------------------ llaves aladas y jaulas
        public static bool JaulaAbierta(Casa c) { Cargar(); return (jaulas & Bit(c)) != 0; }
        /// <summary>Llaves que hay que conseguir en la casa.</summary>
        public static int LlavesTotal(Casa c) => llavesTotal[(int)c];
        /// <summary>Llaves ya conseguidas en la casa.</summary>
        public static int LlavesCaidas(Casa c) => llavesCaidas[(int)c];

        /// <summary>Cada llave se apunta al arrancar (así cada casa puede tener las que quiera).</summary>
        public static void RegistrarLlave(Casa c) => llavesTotal[(int)c]++;
        /// <summary>Descuenta una llave que no se pudo colocar.</summary>
        public static void OlvidarLlave(Casa c) => llavesTotal[(int)c] = Mathf.Max(0, llavesTotal[(int)c] - 1);
        /// <summary>Antes de recargar la sala: las llaves se vuelven a apuntar al arrancar y si no se contarían dos veces.</summary>
        public static void OlvidarLlaves()
        {
            System.Array.Clear(llavesTotal, 0, llavesTotal.Length);
            System.Array.Clear(llavesCaidas, 0, llavesCaidas.Length);   // las guardadas se vuelven a contar al arrancar cada llave
        }

        /// <summary>Llaves conseguidas en la partida guardada.</summary>
        private static HashSet<string> Guardadas()
        {
            if (llavesGuardadas != null) return llavesGuardadas;
            llavesGuardadas = new HashSet<string>();
            foreach (var n in PlayerPrefs.GetString(ClaveLlaves, "").Split('|')) if (n.Length > 0) llavesGuardadas.Add(n);
            return llavesGuardadas;
        }

        /// <summary>Esta llave ya se derribó en la partida guardada.</summary>
        public static bool LlaveYaCaida(string nombre) => Guardadas().Contains(nombre);

        /// <summary>Al arrancar, una llave guardada como derribada cuenta sin avisos (y no vuela).</summary>
        public static void ContarLlaveGuardada(Casa c) { RegistrarLlave(c); llavesCaidas[(int)c]++; }

        /// <summary>Tiempo jugado (lo suma el HUD cada fotograma fuera de menús y pausa).</summary>
        public static float TiempoJugado { get { Cargar(); return segundos; } }
        /// <summary>Suma tiempo de juego hasta la salida.</summary>
        public static void SumarTiempo(float dt) { Cargar(); if (!escapado) segundos += dt; }

        /// <summary>Anota una llave derribada y guarda la partida.</summary>
        public static void LlaveDerribada(Casa c, string nombre = null)
        {
            Cargar();
            if (nombre != null && Guardadas().Add(nombre)) { PlayerPrefs.SetString(ClaveLlaves, string.Join("|", llavesGuardadas)); Guardar(); }
            int i = (int)c; llavesCaidas[i]++;
            int quedan = llavesTotal[i] - llavesCaidas[i];
            if (JaulaAbierta(c)) return;
            if (quedan > 0) { Avisar(quedan == 1 ? Idioma.T($"Queda una llave de {c}", $"One {c} key left") : Idioma.T($"Quedan {quedan} llaves de {c}", $"{quedan} {c} keys left")); Cambio?.Invoke(); return; }
            jaulas |= Bit(c); Guardar();
            Avisar(Idioma.T($"Las llaves de {c} abren su jaula: el emblema es tuyo", $"The {c} keys open its cage: the emblem is yours"));
            Cambio?.Invoke();
        }

        // ------------------------------------------------------------------ prueba de cada ala
        /// <summary>Cada ala tiene su prueba para conseguir las llaves de su jaula (ya no es todo disparar):
        /// Gryffindor (valor) las derriba con el Rayo; Hufflepuff (paciencia) las busca dormidas por la sala y las coge con E;
        /// Ravenclaw (ingenio) solo las ve con la visión de la bola de cristal y las atrae con Abrir; Slytherin (astucia)
        /// las deslumbra con Lumos y las coge del suelo antes de que despierten.</summary>
        public static string NombrePrueba(Casa c) =>
            c == Casa.Gryffindor ? Idioma.T("Prueba del valor", "Trial of courage") : c == Casa.Hufflepuff ? Idioma.T("Prueba de la paciencia", "Trial of patience") :
            c == Casa.Ravenclaw ? Idioma.T("Prueba del ingenio", "Trial of wit") : Idioma.T("Prueba de la astucia", "Trial of cunning");

        /// <summary>Pista de la prueba de la casa.</summary>
        public static string PistaPrueba(Casa c) =>
            c == Casa.Gryffindor ? Idioma.T($"las llaves de Gryffindor vuelan y huyen: derríbalas con el Rayo ({Anuario.Jugador.Entrada.TeclaHechizo(0)}). Una está en el cofre tapado por escombros",
                                            $"the Gryffindor keys fly away: shoot them down with the Bolt ({Anuario.Jugador.Entrada.TeclaHechizo(0)}). One is in the chest buried under rubble") :
            c == Casa.Hufflepuff ? Idioma.T($"las llaves de Hufflepuff duermen escondidas sobre los muebles de la cocina: búscalas y cógelas con {Anuario.Jugador.Entrada.TeclaUsar}. Una está en el cofre sellado (hechizo Abrir)",
                                            $"the Hufflepuff keys sleep hidden on the kitchen furniture: find them and grab them with {Anuario.Jugador.Entrada.TeclaUsar}. One is in the sealed chest (Unlock spell)") :
            c == Casa.Ravenclaw ? Idioma.T($"las llaves de Ravenclaw son invisibles: mira en la bola de cristal para verlas y atráelas con el hechizo Abrir ({Anuario.Jugador.Entrada.TeclaHechizo(2)})",
                                           $"the Ravenclaw keys are invisible: look into the crystal ball to see them and pull them in with the Unlock spell ({Anuario.Jugador.Entrada.TeclaHechizo(2)})") :
            Idioma.T($"las llaves de Slytherin solo se ven con Lumos ({Anuario.Jugador.Entrada.TeclaHechizo(1)}): mantén la luz sobre una hasta que caiga deslumbrada y cógela con {Anuario.Jugador.Entrada.TeclaUsar} antes de que despierte. Otra duerme bajo el sello del sarcófago",
                     $"the Slytherin keys can only be seen with Lumos ({Anuario.Jugador.Entrada.TeclaHechizo(1)}): hold the light on one until it drops dazzled, and grab it with {Anuario.Jugador.Entrada.TeclaUsar} before it wakes. Another sleeps under the sarcophagus seal");

        // ------------------------------------------------------------------ visión de la bola de cristal
        /// <summary>Hasta cuándo dura la visión de la bola: lo escondido (llaves, páginas en cofres) brilla en azul,
        /// las llaves de Ravenclaw se dejan ver y el mapa de la galería las marca.</summary>
        public static float VisionHasta;
        public static bool Vision => Time.time < VisionHasta;
        public static float VisionQueda => Mathf.Max(0f, VisionHasta - Time.time);

        /// <summary>Activa la visión durante los segundos indicados.</summary>
        public static void EmpezarVision(float segundos)
        {
            bool nueva = !Vision;
            VisionHasta = Time.time + segundos;
            if (nueva) Avisar(Idioma.T($"La visión de la bola dura {Mathf.RoundToInt(segundos)} s: lo escondido brilla en azul", $"The crystal ball vision lasts {Mathf.RoundToInt(segundos)} s: hidden things glow blue"));
            Cambio?.Invoke();
        }

        // ------------------------------------------------------------------ páginas sueltas del anuario (coleccionables)
        public static void RegistrarPagina(int n) => totalPaginas = Mathf.Max(totalPaginas, n + 1);
        // las páginas ya cogidas se desactivan y algunas zonas arrancan apagadas: además de las que se apuntan, se cuentan
        // las de la escena (también inactivas), para que el anuario no se pueda coger antes de tiempo
        private static int enEscena = -1; private static float recontarEn;
        public static int TotalPaginas
        {
            get
            {
                if (enEscena < 0 || Time.unscaledTime > recontarEn)
                {
                    enEscena = 0; recontarEn = Time.unscaledTime + 2f;
                    foreach (var p in UnityEngine.Object.FindObjectsByType<Anuario.Interaccion.PaginaAnuario>(FindObjectsInactive.Include, FindObjectsSortMode.None))
                        if (int.TryParse(p.name.Substring(p.name.LastIndexOf('_') + 1), out int n)) enEscena = Mathf.Max(enEscena, n + 1);
                }
                return Mathf.Max(totalPaginas, enEscena);
            }
        }
        /// <summary>Indica si ya se encontró la página.</summary>
        public static bool PaginaEncontrada(int n) { Cargar(); return (paginas & (1 << n)) != 0; }
        public static int NumPaginas { get { Cargar(); int c = 0; for (int i = 0; i < 31; i++) if ((paginas & (1 << i)) != 0) c++; return c; } }

        /// <summary>Anota una página encontrada.</summary>
        public static void EncontrarPagina(int n)
        {
            Cargar();
            if (PaginaEncontrada(n)) return;
            paginas |= 1 << n; Guardar();
            Avisar(Idioma.T($"Página suelta del anuario ({NumPaginas}/{Mathf.Max(TotalPaginas, NumPaginas)}): ábrela en el atril", $"Loose yearbook page ({NumPaginas}/{Mathf.Max(TotalPaginas, NumPaginas)}): open it at the lectern"));
            Cambio?.Invoke();
        }

        /// <summary>Todas las páginas sueltas encontradas: sin ellas el anuario no se puede coger del atril.</summary>
        public static bool PaginasCompletas => NumPaginas >= TotalPaginas;
        public static int PaginasQueFaltan => Mathf.Max(0, TotalPaginas - NumPaginas);

        /// <summary>Cadenas del elfo que quedan (una por emblema que falta en el atril).</summary>
        public static int CadenasElfo => 4 - NumColocados;
        /// <summary>Sin cadenas (los cuatro emblemas en el atril). Aún hay que ir a verle para que quede liberado.</summary>
        public static bool ElfoLibre => Completo;
        /// <summary>El jugador ha ido a la sala común y ha visto la liberación de Dobby: sin esto no se abre la salida.</summary>
        public static bool ElfoLiberado { get { Cargar(); return elfoLiberado; } }

        /// <summary>Anota que el elfo está libre.</summary>
        public static void LiberarElfo()
        {
            Cargar();
            if (elfoLiberado) return;
            elfoLiberado = true; Guardar();
            Cambio?.Invoke();
        }
        public static bool Escapado { get { Cargar(); return escapado; } }

        /// <summary>Anota la salida y cierra el tiempo.</summary>
        public static void Escapar()
        {
            Cargar();
            if (escapado) return;
            escapado = true; Guardar(); Cambio?.Invoke();
        }

        /// <summary>Anota que se encontró el emblema.</summary>
        public static void Encontrar(Casa c)
        {
            Cargar();
            if (Encontrado(c)) return;
            encontrados |= Bit(c);
            Avisar(Idioma.T($"Emblema de {c}. Llévalo al atril del vestíbulo.", $"{c} emblem. Take it to the lectern in the entrance hall."));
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
                Avisar(abre.HasValue ? Idioma.T($"El emblema de {c} brilla en el atril: la reja de {abre} se ha abierto y una cadena de Dobby se rompe",
                                                $"The {c} emblem glows on the lectern: the {abre} portcullis has opened and one of Dobby's chains breaks")
                                     : Idioma.T($"El emblema de {c} brilla en el atril y se rompe la última cadena de Dobby",
                                                $"The {c} emblem glows on the lectern and Dobby's last chain breaks"));
            }
            if (n > 0)
            {
                if (Completo) Avisar(PaginasCompletas
                    ? Idioma.T("Dobby ya no tiene cadenas y el anuario está entero: ve a ver a Dobby y coge el anuario. Abajo, en las criptas, se oye un portón",
                               "Dobby is free of his chains and the yearbook is whole: go see Dobby and take the yearbook. Below, in the crypts, a gate rumbles")
                    : Idioma.T($"Dobby ya no tiene cadenas: ve a verle. Al anuario aún le faltan {PaginasQueFaltan} páginas sueltas. Abajo, en las criptas, se oye un portón",
                               $"Dobby is free of his chains: go see him. The yearbook is still missing {PaginasQueFaltan} loose pages. Below, in the crypts, a gate rumbles"));
                Guardar();
                Cambio?.Invoke();
            }
            return n;
        }

        /// <summary>Anota que se encontró el anuario.</summary>
        public static void EncontrarAnuario()
        {
            Cargar();
            if (anuarioEncontrado) return;
            anuarioEncontrado = true; Guardar();
            Avisar(Idioma.T("¡Tienes el anuario! Le falta una página: la última, en el cofre de las criptas", "You have the yearbook! One page is missing: the last one, in the chest in the crypts"));
            Cambio?.Invoke();
        }

        /// <summary>El siguiente paso de la partida, para el objetivo en pantalla (como en cualquier juego).</summary>
        public static string Objetivo()
        {
            Cargar();
            foreach (var c in Orden)
            {
                if (Colocado(c)) continue;
                if (EnMano(c)) return Idioma.T($"Lleva el emblema de {c} al atril del vestíbulo", $"Take the {c} emblem to the lectern in the entrance hall");
                if (JaulaAbierta(c)) return Idioma.T($"Coge el emblema de {c} de su jaula", $"Take the {c} emblem from its cage");
                int total = LlavesTotal(c), caidas = LlavesCaidas(c);
                return total > 0 ? $"{NombrePrueba(c)} ({caidas}/{total} " + Idioma.T("llaves", "keys") + $"): {PistaPrueba(c)}"
                                 : Idioma.T($"Ve a la sala de {c} y busca su jaula", $"Go to the {c} hall and find its cage");
            }
            if (!ElfoLiberado) return Idioma.T("Ve a la sala común: Dobby ya no tiene cadenas y te espera para despedirse", "Go to the common room: Dobby is free of his chains and waits to say goodbye");
            if (!AnuarioEncontrado && !PaginasCompletas)
                return Idioma.T($"Encuentra las páginas sueltas que faltan ({NumPaginas}/{TotalPaginas}): sin ellas el anuario no está completo. La bola de cristal las hace brillar", $"Find the missing loose pages ({NumPaginas}/{TotalPaginas}): without them the yearbook is not complete. The crystal ball makes them glow");
            if (!AnuarioEncontrado) return Idioma.T("Coge el anuario del atril del vestíbulo: ya está completo", "Take the yearbook from the lectern in the entrance hall: it is complete now");
            if (!UltimaPagina) return Idioma.T("Baja a las criptas: la última página del anuario está en el cofre del fondo", "Go down to the crypts: the last page of the yearbook is in the chest at the back");
            return Escapado ? "" : Idioma.T("Escapa de la cripta por la escalera que sube a la luz", "Escape the crypt by the stairs leading up to the light");
        }

        /// <summary>Casa siguiente, o ninguna tras la última.</summary>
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

        /// <summary>Convierte un texto en casa; false si no la reconoce.</summary>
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

        /// <summary>Crea el panel de avisos al arrancar.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void Crear()
        {
            if (FindAnyObjectByType<Anuario.Interaccion.Atril>() == null) return;   // solo en la sala
            var go = new GameObject("HudProgreso");
            go.AddComponent<HudProgreso>();
        }

        /// <summary>Se activa y empieza a escuchar eventos.</summary>
        private void OnEnable() => Progreso.Aviso += Encolar;
        /// <summary>Se detiene y deja de escuchar eventos.</summary>
        private void OnDisable() => Progreso.Aviso -= Encolar;
        /// <summary>Guarda la partida al cerrar el juego.</summary>
        private void OnApplicationQuit() => Progreso.Guardar();
        /// <summary>Pone un aviso en la cola.</summary>
        private void Encolar(string t) => cola.Enqueue(t);

        private float guardarEn;

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            // reloj de la partida (sin menú ni pausa); cada 30 s se guarda por si se cierra a lo bruto
            if (!MenuPrincipal.Activo && !Anuario.Jugador.MenuPausa.EnPausa) Progreso.SumarTiempo(Time.deltaTime);
            if (Time.unscaledTime > guardarEn) { guardarEn = Time.unscaledTime + 30f; if (!MenuPrincipal.Activo) Progreso.Guardar(); }
            if (Time.time > hasta && cola.Count > 0) { actual = cola.Dequeue(); hasta = Time.time + 4f; }
            else if (Time.time > hasta) actual = null;
        }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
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
                float alto = objetivo.CalcHeight(new GUIContent(Idioma.T("Objetivo: ", "Objective: ") + obj), ro.width);
                Anuario.Interfaz.EstiloUI.Panel(new Rect(ro.x - 12, ro.y - 8, ro.width + 24, alto + 16));
                GUI.color = Color.white; GUI.Label(new Rect(ro.x, ro.y, ro.width, alto), "<color=#FFB561><b>" + Idioma.T("Objetivo:", "Objective:") + "</b></color> " + obj, objetivo);
            }
            // páginas sueltas debajo de los emblemas: hacen falta todas para coger el anuario
            float yv = y0 + s + 8;
            if (hud && Progreso.TotalPaginas > 0 && !Progreso.AnuarioEncontrado)
            {
                var rp = new Rect(Screen.width - 4 * (s + 6) - 16, yv, 4 * (s + 6) - 6, h * 0.035f);
                Anuario.Interfaz.EstiloUI.Panel(rp);
                var ep = new GUIStyle(estilo) { fontSize = Mathf.RoundToInt(h * 0.019f * esc) };
                if (Progreso.PaginasCompletas) ep.normal.textColor = new Color(1f, 0.85f, 0.45f);
                GUI.color = Color.white; GUI.Label(rp, Idioma.T($"Páginas  {Progreso.NumPaginas}/{Progreso.TotalPaginas}", $"Pages  {Progreso.NumPaginas}/{Progreso.TotalPaginas}"), ep);
                yv += rp.height + 6;
            }
            if (hud && Progreso.Vision)
            {
                var rv = new Rect(Screen.width - 4 * (s + 6) - 16, yv, 4 * (s + 6) - 6, h * 0.035f);
                Anuario.Interfaz.EstiloUI.Panel(rv);
                var ev = new GUIStyle(estilo) { fontSize = Mathf.RoundToInt(h * 0.019f * esc) };
                ev.normal.textColor = new Color(0.6f, 0.8f, 1f);
                GUI.color = Color.white; GUI.Label(rv, Idioma.T($"Visión  {Mathf.CeilToInt(Progreso.VisionQueda)} s", $"Vision  {Mathf.CeilToInt(Progreso.VisionQueda)} s"), ev);
            }
            if (hud && !Anuario.Jugador.MenuPausa.EnPausa && !Progreso.Escapado) Leyenda(h, esc);
            if (!string.IsNullOrEmpty(actual))
            {
                // por debajo del recuadro del objetivo (arriba a la izquierda), que antes quedaba tapado
                var r = new Rect(Screen.width * 0.2f, h * 0.2f, Screen.width * 0.6f, h * 0.07f);
                GUI.color = Color.white; Anuario.Interfaz.EstiloUI.Panel(r);
                GUI.Label(new Rect(r.x + 12, r.y, r.width - 24, r.height), actual, estilo);
            }
            GUI.color = col;
        }

        private GUIStyle sTecla, sAccion;

        /// <summary>
        /// Controles siempre a la vista, abajo a la derecha: con teclado y ratón las teclas, con mando sus botones
        /// (Xbox, PlayStation o Switch, según el último mando usado). Cambia sola al tocar uno u otro.
        /// </summary>
        private void Leyenda(float h, float esc)
        {
            bool m = Anuario.Jugador.Entrada.UsandoMando;
            string B(string clave) => Anuario.Jugador.Entrada.Boton(clave);
            var filas = m
                ? new[] { (Idioma.T("Stick izq.", "Left stick"), Idioma.T("Moverse", "Move")), (Idioma.T("Stick dcho.", "Right stick"), Idioma.T("Mirar", "Look")),
                          (B("sur"), Idioma.T("Saltar", "Jump")), (B("oeste"), Idioma.T("Usar / hablar", "Use / talk")),
                          (B("rt"), Idioma.T("Rayo", "Bolt")), (B("norte"), "Lumos"), (B("lt"), Idioma.T("Abrir", "Unlock")), (B("start"), Idioma.T("Pausa", "Pause")) }
                : new[] { ("WASD", Idioma.T("Moverse", "Move")), (Idioma.T("Mayús", "Shift"), Idioma.T("Correr", "Run")),
                          (Idioma.T("Espacio", "Space"), Idioma.T("Saltar", "Jump")), ("E", Idioma.T("Usar / hablar", "Use / talk")),
                          ("1 2 3", Idioma.T("Elegir hechizo", "Choose spell")), (Idioma.T("Clic", "Click"), Idioma.T("Lanzar", "Cast")),
                          ("Esc", Idioma.T("Pausa", "Pause")) };
            int fs = Mathf.Max(13, Mathf.RoundToInt(h * 0.017f * esc));
            if (sTecla == null || sTecla.fontSize != fs)
            {
                sTecla = new GUIStyle { fontSize = fs, alignment = TextAnchor.MiddleRight, font = Anuario.Interfaz.EstiloUI.Cinzel, fontStyle = FontStyle.Bold };
                sTecla.normal.textColor = new Color(1f, 0.71f, 0.38f);   // antorcha
                sAccion = new GUIStyle { fontSize = fs, alignment = TextAnchor.MiddleLeft };
                sAccion.normal.textColor = Anuario.Interfaz.EstiloUI.Tinta;
            }
            float fila = fs * 1.55f, ancho = fs * 13f, alto = filas.Length * fila + fs;
            var panel = new Rect(Screen.width - ancho - 16, h - alto - 16, ancho, alto);
            Anuario.Interfaz.EstiloUI.Panel(panel);
            GUI.color = Color.white;
            float y = panel.y + fs * 0.5f, corte = panel.x + ancho * 0.42f;
            foreach (var (tecla, accion) in filas)
            {
                GUI.Label(new Rect(panel.x + 6, y, corte - panel.x - 6, fila), tecla, sTecla);
                GUI.Label(new Rect(corte + fs * 0.7f, y, panel.xMax - corte - fs, fila), accion, sAccion);
                y += fila;
            }
        }
    }
}
