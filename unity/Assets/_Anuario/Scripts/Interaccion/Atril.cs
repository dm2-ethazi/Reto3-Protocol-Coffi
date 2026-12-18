using UnityEngine;
using UnityEngine.InputSystem;
using Anuario.Interfaz;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Atril con el libro del anuario. Con E la cámara se acerca al libro y se abre en pantalla
    /// el libro: portada, crónica de la partida, galería de retratos descubiertos, una página por casa (con su prueba;
    /// datos en un IndiceAnuario) y las páginas sueltas recuperadas de los cofres (<see cref="Anuario.Juego.Recuerdos"/>).
    /// A/D o flechas pasan página; E o Esc cierran.
    /// </summary>
    public class Atril : InteractuableConFoco
    {
        [Header("Libro")]
        [Tooltip("Datos del anuario que enseña el libro")]
        [SerializeField] private IndiceAnuario indice;
        [Tooltip("Altura del libro sobre la base del atril, en metros")]
        [SerializeField] private float alturaLibro = 1.15f;
        [Tooltip("Distancia de la cámara al libro al mirarlo de cerca, en metros")]
        [SerializeField] private float distanciaFoco = 0.9f;
        // la tapa del atril (medida en la malla atril.fbx): sube hacia -Z unos 15° y su centro queda a 1,2 m del suelo.
        // Antes el libro se ponía a la altura del foco de la cámara (1,15 m) y quedaba metido dentro de la tapa.
        [Header("Tapa")]
        [Tooltip("Inclinación de la tapa del atril (grados; el borde bajo hacia el lector, +Z)")]
        [SerializeField] private float inclinacionTapa = 15f;
        [Tooltip("Centro de la cara de arriba de la tapa, en metros locales del atril")]
        [SerializeField] private Vector3 centroTapa = new Vector3(0f, 1.222f, 0.025f);

        private int pagina;            // 0 = portada, 1.. = casas
        private float aparicion;       // 0..1 para el fundido del libro en pantalla
        private float giroPagina;      // animación al pasar página
        private GUIStyle titulo, cuerpo, pie;


        private Vector3 Libro => transform.position + Vector3.up * alturaLibro * Escala;
        protected override Vector3 PuntoFoco => Libro;
        // el lector se pone delante de la tapa inclinada, en el lado del borde bajo (+Z del prefab: la tapa sube hacia -Z),
        // y un poco por encima, mirando el libro como cuando se lee de pie
        protected override Vector3 PosicionCamara => Libro + transform.forward * distanciaFoco * Escala + Vector3.up * 0.55f * Escala;

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            CrearVolumen(new Vector3(0f, 0.7f, 0f), new Vector3(1f, 1.4f, 1f));
            Anuario.Juego.DatosAnuario.UsarLocalSiFalta(indice);   // la API, cuando esté, pone su fuente antes
        }

        // portada + una página por casa + las páginas sueltas (coleccionables de los cofres)
        // portada + crónica + galería de retratos + una por casa + las páginas sueltas
        private const int Extra = 2;
        private int TotalPaginasLibro => (indice != null ? indice.casas.Count : 0) + 1 + Extra + Anuario.Juego.Progreso.TotalPaginas;

        // el anuario de verdad, abierto sobre el atril: con los cuatro emblemas se coge (final del juego)
        private Anuario.Juego.LibroAnuario libro;

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            if (Anuario.Juego.Progreso.AnuarioEncontrado) return;
            var giro = transform.rotation * Quaternion.Euler(inclinacionTapa, 0f, 0f);
            // apoyado en la tapa: el lomo baja por la pendiente y las tapas del libro (1 cm) quedan encima
            libro = Anuario.Juego.LibroAnuario.Crear(transform, transform.TransformPoint(centroTapa) + giro * Vector3.up * 0.011f * Escala, giro, Escala * 0.95f);
        }

        private bool EmblemaEnMano
        {
            get { foreach (var c in Anuario.Juego.Progreso.Orden) if (Anuario.Juego.Progreso.EnMano(c)) return true; return false; }
        }

        // solo entero: los cuatro emblemas y todas las páginas sueltas (la última, la de las criptas, se pone después)
        private bool PuedeCoger => libro != null && Anuario.Juego.Progreso.Completo && Anuario.Juego.Progreso.PaginasCompletas
                                   && !Anuario.Juego.Progreso.AnuarioEncontrado && !EmblemaEnMano;

        public override bool Disponible => base.Disponible && !Anuario.Juego.AnuarioPerdido.EnCurso;

        public override void Interactuar(InteraccionJugador j)
        {
            if (PuedeCoger) { Anuario.Juego.AnuarioPerdido.DesdeAtril(libro); libro = null; return; }
            base.Interactuar(j);
        }

        protected override void AlEmpezar() { pagina = 0; Anuario.Juego.Progreso.ColocarEnAtril(); }
        public override string Aviso
        {
            get
            {
                if (EmblemaEnMano) return Idioma.T("E - Colocar el emblema en el anuario", "E - Place the emblem in the yearbook");
                if (PuedeCoger) return Idioma.T("E - Coger el anuario", "E - Take the yearbook");
                if (libro != null && Anuario.Juego.Progreso.Completo && !Anuario.Juego.Progreso.AnuarioEncontrado)
                    return Idioma.T($"E - Leer el anuario (le faltan {Anuario.Juego.Progreso.PaginasQueFaltan} páginas sueltas para cogerlo)", $"E - Read the yearbook ({Anuario.Juego.Progreso.PaginasQueFaltan} loose pages still missing before you can take it)");
                return Idioma.T("E - Leer el anuario", "E - Read the yearbook");
            }
        }
        protected override void AlAvanzar(float k) => aparicion = k;

        protected override void Update()
        {
            base.Update();
            if (!Mirando || indice == null) return;
            int paginas = TotalPaginasLibro;
            var t = Keyboard.current;
            var nav = Anuario.Jugador.Entrada.Navegar();   // cruceta o stick del mando, flechas
            if ((t != null && t.dKey.wasPressedThisFrame) || nav.x > 0) Pasar(+1, paginas);
            if ((t != null && t.aKey.wasPressedThisFrame) || nav.x < 0) Pasar(-1, paginas);
            giroPagina = Mathf.MoveTowards(giroPagina, 0f, Time.deltaTime * 4f);
        }

        /// <summary>Pasa de página sin salir de los límites.</summary>
        private void Pasar(int d, int paginas)
        {
            int nueva = Mathf.Clamp(pagina + d, 0, paginas - 1);
            if (nueva != pagina) { pagina = nueva; giroPagina = 1f; }
        }

        /// <summary>Prepara los estilos de texto del libro.</summary>
        private void Estilos()
        {
            if (titulo != null) return;
            int h = Screen.height;
            titulo = new GUIStyle(GUI.skin.label) { font = Anuario.Interfaz.EstiloUI.Cinzel, alignment = TextAnchor.UpperCenter, fontSize = Mathf.RoundToInt(h * 0.04f), fontStyle = FontStyle.Bold, wordWrap = true };
            cuerpo = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.UpperLeft, fontSize = Mathf.RoundToInt(h * 0.024f), wordWrap = true, richText = true };
            pie = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.LowerCenter, fontSize = Mathf.Max(18, Mathf.RoundToInt(h * 0.02f)), richText = true, wordWrap = true };
            titulo.normal.textColor = new Color(0.25f, 0.13f, 0.06f);
            cuerpo.normal.textColor = new Color(0.18f, 0.11f, 0.06f);
            pie.normal.textColor = new Color(0.35f, 0.25f, 0.15f);
        }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            if (!Abierto || aparicion <= 0.01f || indice == null) return;
            Anuario.Interfaz.EstiloUI.Empezar(Anuario.Interfaz.EstiloUI.Estilo.Pergamino);   // el libro: pergamino quemado
            Estilos();
            float w = Screen.width, h = Screen.height;
            float pw = Mathf.Min(w * 0.38f, h * 0.62f), ph = h * 0.78f;
            var izq = new Rect(w / 2 - pw, h * 0.1f, pw, ph);
            var der = new Rect(w / 2, h * 0.1f, pw, ph);
            var col = GUI.color;
            GUI.color = new Color(1, 1, 1, aparicion);
            Anuario.Interfaz.EstiloUI.Panel(new Rect(izq.x, izq.y, pw * 2f, ph));   // las dos páginas en una hoja
            GUI.color = new Color(0.2f, 0.12f, 0.05f, 0.6f * aparicion);
            GUI.DrawTexture(new Rect(w / 2 - 2, h * 0.1f, 4, ph), Texture2D.whiteTexture);   // lomo
            GUI.color = new Color(1, 1, 1, aparicion * (1f - giroPagina * 0.8f));

            float m = pw * 0.1f;
            var ai = new Rect(izq.x + m, izq.y + m, izq.width - 2 * m, izq.height - 2 * m);
            var ad = new Rect(der.x + m, der.y + m, der.width - 2 * m, der.height - 2 * m);
            if (pagina == 0)
            {
                // portada: título, presentación y el progreso de la partida; a la derecha, el índice
                GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.04f, ai.width, ai.height * 0.2f), indice.Titulo, titulo);
                var centro = new GUIStyle(cuerpo) { alignment = TextAnchor.UpperCenter };
                GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.2f, ai.width, ai.height * 0.08f), $"<i>{indice.Subtitulo}</i>", centro);
                GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.32f, ai.width, ai.height * 0.68f),
                    Idioma.T("Este libro guarda a los alumnos y maestros cuyos retratos cuelgan en la mazmorra. " +
                             "Cada casa selló su página con un emblema: encuéntralo en su ala, tráelo al atril y la página volverá a escribirse.\n\n",
                             "This book keeps the students and teachers whose portraits hang in the dungeon. " +
                             "Each house sealed its page with an emblem: find it in its wing, bring it to the lectern and the page will be written again.\n\n") +
                    Idioma.T($"<b>Emblemas colocados:</b> {Anuario.Juego.Progreso.NumColocados} de {Anuario.Juego.Progreso.Orden.Length}\n", $"<b>Emblems placed:</b> {Anuario.Juego.Progreso.NumColocados} of {Anuario.Juego.Progreso.Orden.Length}\n") +
                    Idioma.T($"<b>Retratos descubiertos:</b> {FichaPersonaje.Descubiertos} de {FichaPersonaje.Total}\n", $"<b>Portraits discovered:</b> {FichaPersonaje.Descubiertos} of {FichaPersonaje.Total}\n") +
                    Idioma.T($"<b>Páginas sueltas:</b> {Anuario.Juego.Progreso.NumPaginas} de {Anuario.Juego.Progreso.TotalPaginas}", $"<b>Loose pages:</b> {Anuario.Juego.Progreso.NumPaginas} of {Anuario.Juego.Progreso.TotalPaginas}"), cuerpo);
                string lista = Idioma.T("<b>Índice</b>\n\n2.  Crónica de la partida\n3.  Galería de retratos\n", "<b>Contents</b>\n\n2.  Chronicle of the game\n3.  Portrait gallery\n");
                for (int i = 0; i < indice.casas.Count; i++) lista += $"{i + 2 + Extra}.  {indice.casas[i].nombre}  ·  {indice.casas[i].Ala}\n";
                if (Anuario.Juego.Progreso.TotalPaginas > 0) lista += Idioma.T($"{indice.casas.Count + 2 + Extra}.  Páginas sueltas\n", $"{indice.casas.Count + 2 + Extra}.  Loose pages\n");
                GUI.Label(ad, lista, cuerpo);
            }
            else if (pagina == 1) Cronica(ai, ad);
            else if (pagina == 2) Galeria(ai, ad);
            else if (pagina > indice.casas.Count + Extra)
            {
                PaginaSuelta(pagina - indice.casas.Count - 1 - Extra, ai, ad);
            }
            else
            {
                var c = indice.casas[pagina - 1 - Extra];
                if (Anuario.Juego.Progreso.TryCasa(c.nombre, out var casa) && !Anuario.Juego.Progreso.Colocado(casa))
                {
                    GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.3f, ai.width, ai.height * 0.4f), c.nombre, titulo);
                    GUI.Label(ad, Idioma.T($"<i>La página está en blanco.</i>\n\nFalta el emblema de {c.nombre}: búscalo en su ala y tráelo al atril.\n\n",
                                           $"<i>The page is blank.</i>\n\nThe {c.nombre} emblem is missing: find it in its wing and bring it to the lectern.\n\n") +
                                  $"<b>{Anuario.Juego.Progreso.NombrePrueba(casa)}</b>\n{Mayuscula(Anuario.Juego.Progreso.PistaPrueba(casa))}.", cuerpo);
                    GUI.color = new Color(1, 1, 1, aparicion);
                    GUI.Label(new Rect(izq.x, izq.yMax - h * 0.05f, pw * 2, h * 0.04f),
                        Idioma.T($"Página {pagina + 1} de {TotalPaginasLibro}   ·   A / D pasar página   ·   E / Esc cerrar", $"Page {pagina + 1} of {TotalPaginasLibro}   ·   A / D turn page   ·   E / Esc close"), pie);
                    GUI.color = col;
                    return;
                }
                var tc = titulo.normal.textColor;
                titulo.normal.textColor = Color.Lerp(c.color, new Color(0.2f, 0.1f, 0.05f), 0.45f);
                GUI.Label(new Rect(ai.x, ai.y, ai.width, ai.height * 0.25f), c.nombre, titulo);
                titulo.normal.textColor = tc;
                string prueba = Anuario.Juego.Progreso.TryCasa(c.nombre, out var cs) ? Idioma.T($"\n\n<b>{Anuario.Juego.Progreso.NombrePrueba(cs)}:</b> superada. El emblema vuelve a brillar en esta página.", $"\n\n<b>{Anuario.Juego.Progreso.NombrePrueba(cs)}:</b> completed. The emblem shines again on this page.") : "";
                GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.22f, ai.width, ai.height * 0.75f), Idioma.T($"<i>«{c.Lema}»</i>\n\nSus retratos están en {c.Ala}.{prueba}", $"<i>«{c.Lema}»</i>\n\nTheir portraits are in {c.Ala}.{prueba}"), cuerpo);
                string lista = Idioma.T("<b>Retratos</b>\n\n", "<b>Portraits</b>\n\n");
                foreach (var r in RetratosDe(c.nombre)) lista += "·  " + r + "\n";
                GUI.Label(ad, lista, cuerpo);
            }
            GUI.color = new Color(1, 1, 1, aparicion);
            GUI.Label(new Rect(izq.x, izq.yMax - h * 0.05f, pw * 2, h * 0.04f),
                Idioma.T($"Página {pagina + 1} de {TotalPaginasLibro}   ·   A / D pasar página   ·   E / Esc cerrar", $"Page {pagina + 1} of {TotalPaginasLibro}   ·   A / D turn page   ·   E / Esc close"), pie);
            GUI.color = col;
        }

        /// <summary>
        /// Los personajes de los cuadros de esa casa (retratos de la sala cuyo nombre lleva la casa), con el nombre que da
        /// la API; si aún no ha llegado su ficha, el del slug.
        /// </summary>
        private System.Collections.Generic.List<string> RetratosDe(string casa)
        {
            var lista = new System.Collections.Generic.List<string>();
            var todos = FindObjectsByType<Retrato>(FindObjectsSortMode.None);
            System.Array.Sort(todos, (x, y) => string.CompareOrdinal(x.name, y.name));
            foreach (var r in todos)
            {
                if (!r.name.Contains(casa) || string.IsNullOrWhiteSpace(r.Slug)) continue;
                var p = Anuario.Api.ClienteApi.EnMemoria(r.Slug);
                string nombre = p != null && !string.IsNullOrWhiteSpace(p.nombre) ? Anuario.Api.TextoFicha.Limpiar(p.nombre) : LienzoRepuesto.NombreDeSlug(r.Slug);
                if (!lista.Contains(nombre)) lista.Add(nombre);
            }
            if (lista.Count == 0) lista.Add(Idioma.T("<i>sin retratos en su ala</i>", "<i>no portraits in its wing</i>"));
            return lista;
        }

        /// <summary>Pone en mayúscula la primera letra.</summary>
        private static string Mayuscula(string s) => string.IsNullOrEmpty(s) ? s : char.ToUpper(s[0]) + s.Substring(1);

        /// <summary>Una página suelta: si se ha encontrado, el recuerdo que cuenta y su pista; si no, dónde buscarla.</summary>
        private void PaginaSuelta(int n, Rect ai, Rect ad)
        {
            int total = Anuario.Juego.Progreso.TotalPaginas;
            if (!Anuario.Juego.Progreso.PaginaEncontrada(n))
            {
                GUI.Label(new Rect(ai.x, ai.y, ai.width, ai.height * 0.2f), Idioma.T($"Página suelta {n + 1}", $"Loose page {n + 1}"), titulo);
                GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.25f, ai.width, ai.height * 0.6f),
                    Idioma.T($"<i>Arrancada.</i>\n\nLas páginas sueltas están guardadas en los cofres de la mazmorra. Mira la bola de cristal: " +
                             $"mientras dura la visión, los cofres que guardan una brillan en azul.\n\nEncontradas: {Anuario.Juego.Progreso.NumPaginas} de {total}.",
                             $"<i>Torn out.</i>\n\nThe loose pages are kept in the dungeon's chests. Look into the crystal ball: " +
                             $"while the vision lasts, the chests that hold one glow blue.\n\nFound: {Anuario.Juego.Progreso.NumPaginas} of {total}."), cuerpo);
                return;
            }
            var r = Anuario.Juego.Recuerdos.De(n);
            GUI.Label(new Rect(ai.x, ai.y, ai.width, ai.height * 0.22f), r.titulo, titulo);
            GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.24f, ai.width, ai.height * 0.76f), r.texto, cuerpo);
            GUI.Label(ad, Idioma.T($"<i>Anotado al margen:</i>\n\n{r.pista}\n\n\n<i>Página {n + 1} · encontradas {Anuario.Juego.Progreso.NumPaginas} de {total}.</i>",
                                   $"<i>Noted in the margin:</i>\n\n{r.pista}\n\n\n<i>Page {n + 1} · found {Anuario.Juego.Progreso.NumPaginas} of {total}.</i>"), cuerpo);
        }

        /// <summary>Crónica: cómo va la partida, casa por casa, y lo que se ha encontrado.</summary>
        private void Cronica(Rect ai, Rect ad)
        {
            GUI.Label(new Rect(ai.x, ai.y, ai.width, ai.height * 0.2f), Idioma.T("Crónica", "Chronicle"), titulo);
            string t = "";
            foreach (var c in Anuario.Juego.Progreso.Orden)
            {
                string estado = Anuario.Juego.Progreso.Colocado(c) ? Idioma.T("emblema en el anuario", "emblem in the yearbook") :
                                Anuario.Juego.Progreso.EnMano(c) ? Idioma.T("emblema en tu bolsillo", "emblem in your pocket") :
                                Anuario.Juego.Progreso.JaulaAbierta(c) ? Idioma.T("jaula abierta", "cage open") :
                                !Anuario.Juego.Progreso.RejaAbierta(c.ToString()) ? Idioma.T("ala cerrada", "wing closed") :
                                Anuario.Juego.Progreso.LlavesTotal(c) > 0 ? Idioma.T($"llaves {Anuario.Juego.Progreso.LlavesCaidas(c)} de {Anuario.Juego.Progreso.LlavesTotal(c)}", $"keys {Anuario.Juego.Progreso.LlavesCaidas(c)} of {Anuario.Juego.Progreso.LlavesTotal(c)}") : Idioma.T("por empezar", "not started");
                t += $"<b>{c}</b> · {Anuario.Juego.Progreso.NombrePrueba(c).Replace("Prueba ", "").Replace("Trial of ", "")}\n    {estado}\n";
            }
            GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.2f, ai.width, ai.height * 0.8f), t, cuerpo);
            int cad = Anuario.Juego.Progreso.CadenasElfo;
            string d = Idioma.T($"<b>Retratos descubiertos:</b> {FichaPersonaje.Descubiertos} de {FichaPersonaje.Total}\n", $"<b>Portraits discovered:</b> {FichaPersonaje.Descubiertos} of {FichaPersonaje.Total}\n") +
                       Idioma.T($"<b>Páginas sueltas:</b> {Anuario.Juego.Progreso.NumPaginas} de {Anuario.Juego.Progreso.TotalPaginas}\n\n", $"<b>Loose pages:</b> {Anuario.Juego.Progreso.NumPaginas} of {Anuario.Juego.Progreso.TotalPaginas}\n\n") +
                       $"<b>Dobby:</b> {(Anuario.Juego.Progreso.ElfoLiberado ? Idioma.T("libre", "free") : cad == 0 ? Idioma.T("sin cadenas, te espera en la sala común", "no chains, waiting for you in the common room") : Idioma.T($"atado con {cad} cadena{(cad == 1 ? "" : "s")}", $"bound by {cad} chain{(cad == 1 ? "" : "s")}"))}\n" +
                       Idioma.T("<b>El anuario:</b> ", "<b>The yearbook:</b> ") + (Anuario.Juego.Progreso.AnuarioEncontrado ? Idioma.T("en tus manos", "in your hands") : cad > 0 ? Idioma.T("sobre el atril, a falta de emblemas", "on the lectern, still missing emblems") : !Anuario.Juego.Progreso.PaginasCompletas ? Idioma.T($"sobre el atril, a falta de {Anuario.Juego.Progreso.PaginasQueFaltan} páginas sueltas", $"on the lectern, still missing {Anuario.Juego.Progreso.PaginasQueFaltan} loose pages") : Idioma.T("listo para cogerlo del atril", "ready to take from the lectern")) + "\n" +
                       Idioma.T("<b>La última página:</b> ", "<b>The last page:</b> ") + (Anuario.Juego.Progreso.UltimaPagina ? Idioma.T("recuperada", "recovered") : Idioma.T("en el cofre de las criptas", "in the chest in the crypts")) + "\n\n" +
                       (Anuario.Juego.Progreso.Vision ? Idioma.T($"<i>La visión de la bola dura aún {Mathf.CeilToInt(Anuario.Juego.Progreso.VisionQueda)} s.</i>\n\n", $"<i>The ball's vision lasts another {Mathf.CeilToInt(Anuario.Juego.Progreso.VisionQueda)} s.</i>\n\n") : "") +
                       Idioma.T("<b>Ahora:</b> ", "<b>Now:</b> ") + Anuario.Juego.Progreso.Objetivo();
            GUI.Label(ad, d, cuerpo);
        }

        /// <summary>Galería: los retratos de la sala; los descubiertos con su lienzo y su nombre, los demás tapados.
        /// Las dos páginas usan el mismo tamaño de cuadro y la rejilla va centrada (la última fila suelta, también).</summary>
        private void Galeria(Rect ai, Rect ad)
        {
            var todos = FindObjectsByType<Retrato>(FindObjectsSortMode.None);
            System.Array.Sort(todos, (x, y) => string.CompareOrdinal(x.name, y.name));
            GUI.Label(new Rect(ai.x, ai.y, ai.width, ai.height * 0.12f), Idioma.T("Retratos", "Portraits"), titulo);
            int mitad = (todos.Length + 1) / 2;
            float arriba = ai.height * 0.14f;
            var zi = new Rect(ai.x, ai.y + arriba, ai.width, ai.height - arriba);
            var zd = new Rect(ad.x, ad.y + arriba, ad.width, ad.height - arriba);
            // mismo tamaño en las dos páginas: el que cabe en la que tiene más filas
            const int cols = 2; const float hueco = 14f, rotulo = 26f;
            int filas = Mathf.Max(1, Mathf.CeilToInt(mitad / (float)cols));
            float fw = Mathf.Min((zi.width - hueco) / cols, ((zi.height - (filas - 1) * hueco) / filas - rotulo) / 1.25f);
            Rejilla(todos, 0, mitad, zi, fw, filas);
            Rejilla(todos, mitad, todos.Length, zd, fw, filas);
        }

        private GUIStyle nombreRetrato;

        /// <summary>Dibuja una página de retratos en columnas.</summary>
        private void Rejilla(Retrato[] todos, int desde, int hasta, Rect zona, float fw, int filasMax)
        {
            int n = hasta - desde; if (n <= 0) return;
            const int cols = 2; const float hueco = 14f, rotulo = 26f;
            float fh = fw * 1.25f;
            int filas = Mathf.CeilToInt(n / (float)cols);
            float altoTotal = filas * (fh + rotulo) + (filas - 1) * hueco;
            float y0 = zona.y + Mathf.Max(0f, (zona.height - altoTotal) / 2f);
            if (nombreRetrato == null)
            {
                nombreRetrato = new GUIStyle(pie) { alignment = TextAnchor.UpperCenter, wordWrap = false, clipping = TextClipping.Clip, fontSize = Mathf.Max(14, Mathf.RoundToInt(Screen.height * 0.017f)) };
            }
            for (int i = 0; i < n; i++)
            {
                var ret = todos[desde + i];
                int fila = i / cols, col = i % cols;
                int enFila = Mathf.Min(cols, n - fila * cols);
                float anchoFila = enFila * fw + (enFila - 1) * hueco;
                float x0 = zona.x + (zona.width - anchoFila) / 2f;
                var r = new Rect(x0 + col * (fw + hueco), y0 + fila * (fh + rotulo + hueco), fw, fh);
                var c = GUI.color;
                GUI.color = new Color(0.3f, 0.2f, 0.1f, c.a); GUI.DrawTexture(r, Texture2D.whiteTexture);
                var foto = new Rect(r.x + 3, r.y + 3, r.width - 6, r.height - 6);
                string nombre;
                if (ret.Descubierto && ret.Lienzo != null)
                {
                    GUI.color = c; GUI.DrawTexture(foto, ret.Lienzo, ScaleMode.ScaleAndCrop);
                    var p = Anuario.Api.ClienteApi.EnMemoria(ret.Slug);
                    nombre = NombreCorto(p != null && !string.IsNullOrWhiteSpace(p.nombre) ? Anuario.Api.TextoFicha.Limpiar(p.nombre) : LienzoRepuesto.NombreDeSlug(ret.Slug));
                }
                else
                {
                    GUI.color = new Color(0.35f, 0.06f, 0.07f, c.a); GUI.DrawTexture(foto, Texture2D.whiteTexture);   // terciopelo
                    GUI.color = c; nombre = Idioma.T("<i>tras la cortina</i>", "<i>behind the curtain</i>");
                }
                GUI.color = c;
                GUI.Label(new Rect(r.x - hueco / 2f, r.yMax + 2, r.width + hueco, rotulo), nombre, nombreRetrato);
            }
        }

        /// <summary>Nombre y apellido: sin lo que va entre paréntesis ni los segundos nombres ("Hermione Jean Granger" → "Hermione Granger").</summary>
        private static string NombreCorto(string n)
        {
            if (string.IsNullOrWhiteSpace(n)) return "";
            n = System.Text.RegularExpressions.Regex.Replace(n, @"\s*[\(\[].*?([\)\]]|$)", "").Trim();
            var p = n.Split(new[] { ' ' }, System.StringSplitOptions.RemoveEmptyEntries);
            return p.Length <= 2 ? string.Join(" ", p) : p[0] + " " + p[p.Length - 1];
        }

    }
}
