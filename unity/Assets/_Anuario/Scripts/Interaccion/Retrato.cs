using UnityEngine;
using Anuario.Interfaz;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Retrato tapado por una cortina de terciopelo de dos paños (hijo "Cortina", <see cref="Anuario.Ambiente.CortinaTerciopelo"/>;
    /// si no la hay, el "Velo" viejo de un solo paño). Con E la cortina se recoge a los lados,
    /// un foco ilumina el cuadro y la cámara se acerca a "Punto_Retrato". Con E o Esc se vuelve:
    /// la cámara regresa al jugador. La primera vez la cortina se cierra al volver; una vez descubierto, el cuadro se queda
    /// abierto (se guarda con la partida) y lo que dice cambia según la partida: saluda distinto si ya le conoces, habla
    /// de la prueba de su ala, agradece el emblema de su casa y comenta cuando el elfo es libre o el anuario aparece.
    /// El prefab mira hacia -Z (el muro está en z = 0 y la sala delante).
    /// </summary>
    public class Retrato : InteractuableConFoco
    {
        [Header("Personaje")]
        [Tooltip("Slug del personaje en la API (p. ej. harry-potter). Vacío: el de Resources/Expositores.json según el orden de los retratos")]
        [SerializeField] private string slug;
        [Tooltip("Barra del velo que tapa el cuadro. Vacío: el hijo \"Velo\"")]
        [SerializeField] private Transform velo;
        [Tooltip("Punto del retrato al que mira la cámara. Vacío: el hijo \"Punto_Retrato\" o el propio objeto")]
        [SerializeField] private Transform punto;
        // la imagen del cuadro solo llega de la API (GET /characters/{slug}/media/retrato) o de su copia en disco;
        // sin ella, el lienzo de repuesto con el escudo de la casa y el nombre (LienzoRepuesto)
        private Texture imagen;
        private static Texture2D lienzoVacio;
        [Header("Cortina y luz")]
        [Tooltip("Distancia de la cámara al cuadro, en metros")]
        [SerializeField] private float distanciaFoco = 1.25f;
        [Tooltip("Media anchura de la cortina en su espacio local")]
        [SerializeField] private float medioAncho = 0.72f;
        [Tooltip("Parte de la cortina que queda recogida en el lateral")]
        [SerializeField] private float recogida = 0.13f;
        [Tooltip("Color de la luz que sale de detrás de la cortina")]
        [SerializeField] private Color colorLuz = new Color(1f, 0.82f, 0.6f);
        [Tooltip("Intensidad de esa luz al abrirse la cortina")]
        [SerializeField] private float intensidadLuz = 3.5f;
        [Header("Aviso al apuntarle")]
        [Tooltip("Luz dorada que enciende el marco mientras el jugador lo apunta")]
        [SerializeField] private Color colorBrillo = new Color(1f, 0.76f, 0.32f);
        [Tooltip("Intensidad de la luz dorada del marco")]
        [SerializeField] private float intensidadBrillo = 1.6f;
        [Header("Voz")]
        [Tooltip("Sin uso: el cuadro ya no se mueve. Se deja para no romper los prefabs que lo tienen asignado")]
        [SerializeField] private Shader shaderLienzo;
        [Tooltip("Distancia a la que el personaje empieza a hablar, en metros")]
        [SerializeField] private float distanciaHablar = 3.5f;

        private Vector3 veloEscala, veloPos;
        private Anuario.Ambiente.CortinaTerciopelo cortina;
        private Light luz, brillo;
        private AudioSource campanilla;
        private bool enfocado;
        private float ultimaCampanilla = -10f;
        private static AudioClip sonidoCampanilla;
        private AudioSource voz;
        private float hablaHasta, proximaFrase, fase;
        private Anuario.Juego.Alumno alumno;
        private bool descubierto;          // ya mirado en esta partida: la cortina se queda recogida
        private int visitas;
        private Anuario.Juego.Casa? casaAla;  // la casa del ala donde cuelga (por el nombre del objeto)
        private Texture pintado;
        private int ultimoComentario = -1;
        // propiedades (no campos): así la frase sale en el idioma elegido en cada momento
        private static string[] FrasesAmbiente => new[] {
            Idioma.T("Las paredes crujen más que antes... date prisa.", "The walls creak more than before... hurry."),
            Idioma.T("Desde aquí oigo a Dobby llorar en la sala común.", "From here I can hear Dobby crying in the common room."),
            Idioma.T("Cuando la mazmorra se hundió, el anuario cayó a las criptas. Nadie ha vuelto a verlo.", "When the dungeon collapsed, the yearbook fell into the crypts. No one has seen it since."),
            Idioma.T("No te fíes de la oscuridad: algo se mueve entre los escombros.", "Don't trust the darkness: something is moving among the rubble."),
            Idioma.T("Hace siglos que no veía la luz de una varita.", "It has been ages since I saw the light of a wand.") };
        private static string[] TrasLaCortina => new[] {
            Idioma.T("¡Eh, tú! Corre la cortina, que aquí dentro no se ve nada.", "Hey, you! Draw the curtain, I can't see a thing in here."),
            Idioma.T("¿Hay alguien ahí? Hace años que nadie me visita.", "Is anyone there? No one has visited me in years."),
            Idioma.T("Psst... Ábreme y te cuento cómo salir de aquí.", "Psst... Open me up and I'll tell you how to get out of here."),
            Idioma.T("¡Por fin unos pasos! Aparta este trapo, anda.", "Footsteps at last! Pull this rag aside, will you?") };

        public override string Aviso => Idioma.T("E - Ver retrato", "E - View portrait");
        /// <summary>Slug del personaje de este cuadro (vacío hasta Start si se reparte por orden).</summary>
        public string Slug => slug;
        /// <summary>Lo que se ve ahora en el lienzo (la foto de la API o el óleo de repuesto), para el anuario.</summary>
        public Texture Lienzo => pintado;
        /// <summary>¿Ya lo ha descubierto el jugador?</summary>
        public bool Descubierto => descubierto;

        /// <summary>Hacia dónde mira el cuadro (hacia la sala).</summary>
        private Vector3 Salida => -transform.forward;
        protected override Vector3 PuntoFoco => punto.position;
        protected override Vector3 PosicionCamara => punto.position + Salida * distanciaFoco * Escala;

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            if (velo == null) velo = transform.Find("Velo");
            if (punto == null) punto = transform.Find("Punto_Retrato");
            if (punto == null) punto = transform;
            if (velo != null) { veloEscala = velo.localScale; veloPos = velo.localPosition; }
            cortina = GetComponentInChildren<Anuario.Ambiente.CortinaTerciopelo>(true);
            if (cortina != null) velo = null;   // la barra (Velo) se queda quieta: lo que se mueve es la tela
            fase = Random.value * 20f;
            HacerVivo();
            PintarLienzo(LienzoVacio());

            CrearVolumen(new Vector3(0f, 0f, -0.25f), new Vector3(1.9f, 1.9f, 0.5f));

            // foco que ilumina el cuadro mientras se mira; apagado el resto del tiempo
            var go = new GameObject("Luz_Retrato");
            go.transform.SetParent(transform, false);
            go.transform.position = punto.position + Salida * 1.4f * Escala + Vector3.up * 0.9f * Escala;
            go.transform.rotation = Quaternion.LookRotation(punto.position - go.transform.position);
            luz = go.AddComponent<Light>();
            luz.type = LightType.Spot;
            luz.color = colorLuz;
            luz.range = 4f * Escala;
            luz.spotAngle = 55f;
            luz.innerSpotAngle = 30f;
            luz.shadows = LightShadows.None;
            luz.intensity = 0f;
            luz.enabled = false;

            // brillo dorado del marco al apuntarle (una luz pequeña delante: no depende del material del marco)
            var gb = new GameObject("Brillo_Marco");
            gb.transform.SetParent(transform, false);
            gb.transform.position = punto.position + Salida * 0.45f * Escala;
            brillo = gb.AddComponent<Light>();
            brillo.type = LightType.Point;
            brillo.color = colorBrillo;
            brillo.range = 1.8f * Escala;
            brillo.shadows = LightShadows.None;
            brillo.intensity = 0f;
            brillo.enabled = false;

            campanilla = gameObject.AddComponent<AudioSource>();
            campanilla.playOnAwake = false; campanilla.spatialBlend = 0.6f; campanilla.volume = 0.35f;
            // campanilla grabada (CC0, Resources/Sonidos); si faltara, la sintetizada de siempre
            if (sonidoCampanilla == null) sonidoCampanilla = Resources.Load<AudioClip>("Sonidos/Retrato_Campanilla");
            if (sonidoCampanilla == null) sonidoCampanilla = Campanilla();
            campanilla.clip = sonidoCampanilla;
        }

        /// <summary>Al apuntarle: el marco brilla en dorado y suena una campanilla (como mucho una vez por segundo).</summary>
        public override void Enfocado(bool si)
        {
            enfocado = si;
            if (si && !Abierto && !descubierto && Time.time - ultimaCampanilla > 1f && campanilla != null)
            {
                ultimaCampanilla = Time.time;
                campanilla.Play();
            }
        }

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            // el slug se decide en Start: en Awake aún no están todos los retratos para saber el orden
            if (string.IsNullOrWhiteSpace(slug)) slug = Anuario.Interaccion.FichaPersonaje.SlugDeExpositor(Indice());
            if (string.IsNullOrWhiteSpace(slug)) { Debug.LogWarning($"Retrato '{name}': sin slug; abrirá una ficha vacía.", this); return; }
            FichaPersonaje.Registrar(slug);
            if (Anuario.Juego.Progreso.TryCasa(name, out var ca)) casaAla = ca;
            descubierto = FichaPersonaje.EstaDescubierto(slug);
            if (descubierto) { if (cortina != null) cortina.Apertura = 1f; else AlAvanzarVelo(1f); }
            PintarLienzo(Anuario.Interaccion.LienzoRepuesto.Para(slug, null));
            Cargar();
        }

        /// <summary>Carga previa: ficha (nombre y casa para el lienzo de repuesto y lo que dice el cuadro) y retrato.</summary>
        private void Cargar()
        {
            if (this == null || string.IsNullOrWhiteSpace(slug)) return;
            Anuario.Api.ClienteApi.PedirFicha(slug, p => { if (this != null && imagen == null) PonerRepuesto(); }, null);
            Anuario.Api.ClienteApi.PedirRetrato(slug, tex =>
            {
                if (this == null) return;
                if (tex != null) PonerImagen(tex); else PonerRepuesto();
                FichaPersonaje.RetratoRecibido(slug, tex);
            });
        }

        /// <summary>Sin retrato (o la API lo ha quitado): óleo con el escudo de la casa y el nombre en la placa.</summary>
        private void PonerRepuesto()
        {
            imagen = null;
            PintarLienzo(Anuario.Interaccion.LienzoRepuesto.Para(slug, Anuario.Api.ClienteApi.EnMemoria(slug)));
        }

        /// <summary>Posición de este retrato entre todos los de la sala, por orden de nombre en la jerarquía.</summary>
        private int Indice()
        {
            var todos = FindObjectsByType<Retrato>(FindObjectsSortMode.None);
            System.Array.Sort(todos, (x, y) => string.CompareOrdinal(x.name, y.name));
            return System.Array.IndexOf(todos, this);
        }

        /// <summary>Pone la foto de la API en el lienzo.</summary>
        public void PonerImagen(Texture tex)
        {
            if (tex == null) return;
            imagen = tex;
            PintarLienzo(tex);
        }

        /// <summary>Lienzo sin pintar (color de tela preparada) para los personajes que no tienen retrato en la API.</summary>
        private static Texture2D LienzoVacio()
        {
            if (lienzoVacio != null) return lienzoVacio;
            lienzoVacio = new Texture2D(2, 2, TextureFormat.RGBA32, false) { name = "Lienzo_Vacio" };
            var c = new Color(0.20f, 0.17f, 0.13f);
            lienzoVacio.SetPixels(new[] { c, c, c, c });
            lienzoVacio.Apply();
            return lienzoVacio;
        }

        /// <summary>Cambia la textura del lienzo (hijo "Lienzo") sin tocar el material compartido.</summary>
        private void PintarLienzo(Texture tex)
        {
            var lienzo = transform.Find("Lienzo");
            var r = lienzo != null ? lienzo.GetComponentInChildren<Renderer>() : null;
            if (r == null) return;
            pintado = tex;
            var bloque = new MaterialPropertyBlock();
            r.GetPropertyBlock(bloque);
            bloque.SetTexture("_BaseMap", tex);
            r.SetPropertyBlock(bloque);
        }

        protected override void AlEmpezar()
        {
            luz.enabled = true;
            bool primera = !descubierto;
            descubierto = true; visitas++;
            FichaPersonaje.Abrir(slug, imagen);
            string quien = Quien();
            Hablar(quien, primera ? Presentacion() : Saludo());
            var consejo = Consejo();
            if (!string.IsNullOrEmpty(consejo)) Hablar(quien, consejo);
        }

        // ------------------------------------------------------------------ lo que dice (cambia con la partida)
        /// <summary>Devuelve el nombre recibido de la API o, si falta, el de repuesto.</summary>
        private string Nombre()
        {
            var p = Anuario.Api.ClienteApi.EnMemoria(slug);
            if (p != null && !string.IsNullOrWhiteSpace(p.nombre)) return Anuario.Api.TextoFicha.Campo(p.nombre);
            var a = Alumno();
            return a != null ? a.nombre : LienzoRepuesto.NombreDeSlug(slug);
        }

        /// <summary>Casa del personaje, para elegir los colores.</summary>
        private string CasaPersonaje()
        {
            var p = Anuario.Api.ClienteApi.EnMemoria(slug);
            if (p != null && !string.IsNullOrWhiteSpace(p.casa)) return Anuario.Api.TextoFicha.Casa(p.casa);
            return casaAla.HasValue ? casaAla.Value.ToString() : null;
        }

        /// <summary>La primera vez que se corre la cortina.</summary>
        private string Presentacion()
        {
            string casa = CasaPersonaje();
            return Idioma.T($"¡Luz, por fin! Soy {Nombre()}{(string.IsNullOrEmpty(casa) ? "" : ", de " + casa)}. Dejaré la cortina abierta: ya no quiero volver a la oscuridad.",
                            $"Light, at last! I am {Nombre()}{(string.IsNullOrEmpty(casa) ? "" : ", of " + casa)}. I'll leave the curtain open: I never want to go back into the dark.");
        }

        /// <summary>Las veces siguientes: según cómo va la partida.</summary>
        private string Saludo()
        {
            if (Anuario.Juego.Progreso.AnuarioEncontrado) return Anuario.Juego.Progreso.UltimaPagina
                ? Idioma.T("¡El anuario está completo! Sal antes de que la mazmorra termine de hundirse.", "The yearbook is complete! Get out before the dungeon finishes collapsing.")
                : Idioma.T("¡Llevas el anuario! Le falta la última página: está en el cofre de las criptas.", "You have the yearbook! It is missing the last page: it is in the chest in the crypts.");
            if (Anuario.Juego.Progreso.ElfoLiberado) return Idioma.T("Dicen que Dobby por fin es libre. Hacía años que no oía reír a nadie aquí abajo.", "They say Dobby is finally free. I haven't heard anyone laugh down here in years.");
            if (casaAla.HasValue && Anuario.Juego.Progreso.Colocado(casaAla.Value))
                return Idioma.T($"Has devuelto el emblema de {casaAla.Value} al anuario. Mi casa no lo olvidará.", $"You have returned the {casaAla.Value} emblem to the yearbook. My house will not forget it.");
            if (casaAla.HasValue && Anuario.Juego.Progreso.JaulaAbierta(casaAla.Value))
                return Idioma.T($"¡La jaula de {casaAla.Value} está abierta! Coge el emblema y llévalo al atril.", $"The {casaAla.Value} cage is open! Take the emblem to the lectern.");
            if (visitas == 2) return Idioma.T("¿Otra vez tú? Me alegra; las visitas escasean desde el derrumbe.", "You again? I'm glad; visitors are scarce since the collapse.");
            return Idioma.T($"Hola de nuevo. Sigo aquí, {(Anuario.Juego.Progreso.NumColocados == 0 ? "esperando a que alguien devuelva un emblema" : $"contando emblemas: ya van {Anuario.Juego.Progreso.NumColocados}")}.",
                            $"Hello again. I'm still here, {(Anuario.Juego.Progreso.NumColocados == 0 ? "waiting for someone to return an emblem" : $"counting emblems: {Anuario.Juego.Progreso.NumColocados} so far")}.");
        }

        /// <summary>Lo que aconseja: la prueba de su ala si aún no está superada; si no, el siguiente paso de la partida.</summary>
        private string Consejo()
        {
            if (casaAla.HasValue && !Anuario.Juego.Progreso.Colocado(casaAla.Value) && !Anuario.Juego.Progreso.JaulaAbierta(casaAla.Value)
                && Anuario.Juego.Progreso.RejaAbierta(casaAla.Value.ToString()))
            {
                var pista = Anuario.Juego.Progreso.PistaPrueba(casaAla.Value);
                return $"{Anuario.Juego.Progreso.NombrePrueba(casaAla.Value)}: " + pista + ".";   // NombrePrueba y PistaPrueba ya salen en el idioma elegido
            }
            var obj = Anuario.Juego.Progreso.Objetivo();
            return string.IsNullOrEmpty(obj) ? null : Idioma.T("Un consejo: ", "A tip: ") + char.ToLower(obj[0]) + obj.Substring(1) + ".";
        }

        /// <summary>Cuando el jugador pasa cerca de un cuadro ya descubierto: un comentario, sin repetir el último.</summary>
        private string Comentario()
        {
            var opciones = new System.Collections.Generic.List<string>(FrasesAmbiente);
            if (casaAla.HasValue && !Anuario.Juego.Progreso.Colocado(casaAla.Value) && Anuario.Juego.Progreso.RejaAbierta(casaAla.Value.ToString()))
                opciones.Add(Idioma.T("Recuerda: ", "Remember: ") + Anuario.Juego.Progreso.PistaPrueba(casaAla.Value) + ".");
            if (casaAla.HasValue && Anuario.Juego.Progreso.Colocado(casaAla.Value)) opciones.Add(Idioma.T($"El emblema de {casaAla.Value} vuelve a brillar en el anuario. Gracias.", $"The {casaAla.Value} emblem shines again in the yearbook. Thank you."));
            if (Anuario.Juego.Progreso.ElfoLiberado) opciones.Add(Idioma.T("Dobby pasó por aquí dando saltos. Nunca lo había visto sonreír.", "Dobby came through here leaping about. I had never seen him smile."));
            if (Anuario.Juego.Progreso.Vision) opciones.Add(Idioma.T("Tus ojos brillan en azul... has mirado en la bola de la torre, ¿verdad?", "Your eyes glow blue... you have looked into the ball in the tower, haven't you?"));
            var a = Alumno(); if (a != null && !string.IsNullOrWhiteSpace(a.frase)) opciones.Add($"«{a.frase}»");
            int i = Random.Range(0, opciones.Count);
            if (i == ultimoComentario && opciones.Count > 1) i = (i + 1) % opciones.Count;
            ultimoComentario = i;
            return opciones[i];
        }
        protected override void AlTerminar()
        {
            luz.enabled = false;
            FichaPersonaje.Cerrar();
        }

        /// <summary>Quién habla en los subtítulos: el nombre de la API si ya ha llegado; si no, el del anuario local.</summary>
        private string Quien()
        {
            var p = Anuario.Api.ClienteApi.EnMemoria(slug);
            if (p != null && !string.IsNullOrWhiteSpace(p.nombre)) return Idioma.T("Retrato de ", "Portrait of ") + Anuario.Api.TextoFicha.Limpiar(p.nombre);
            var a = Alumno();
            return a != null ? Idioma.T($"Retrato de {a.nombre}", $"Portrait of {a.nombre}") : Idioma.T("Retrato", "Portrait");
        }

        protected override void AlAvanzar(float k)
        {
            // descubierto: al volver la cortina no se cierra
            float kc = descubierto ? Mathf.Max(k, cortina != null ? cortina.Apertura : velo != null ? aperturaVelo : 0f) : k;
            if (cortina != null) cortina.Apertura = kc;
            AlAvanzarVelo(kc);
            luz.intensity = intensidadLuz * k;
        }

        private float aperturaVelo;
        /// <summary>Aplica el avance del velo, de 0 a 1.</summary>
        private void AlAvanzarVelo(float k)
        {
            aperturaVelo = k;
            if (velo != null)
            {
                // se recoge hacia el lado izquierdo con una leve ondulación, como una tela al correrse
                float s = Mathf.Lerp(1f, recogida, k);
                float onda = Mathf.Sin(k * Mathf.PI) * 0.04f;
                velo.localScale = new Vector3(veloEscala.x * s, veloEscala.y * (1f - onda * 0.5f), veloEscala.z * (1f + onda * 6f));
                velo.localPosition = veloPos + new Vector3(-medioAncho * (1f - s) * veloEscala.x, 0f, 0f);
            }
        }
        // ------------------------------------------------------------------ retrato vivo
        /// <summary>El alumno de este retrato (de DatosAnuario: hoy local, luego la API), repartidos por orden de nombre.</summary>
        private Anuario.Juego.Alumno Alumno()
        {
            if (alumno != null) return alumno;
            var f = Anuario.Juego.DatosAnuario.Fuente;
            if (f == null || !f.Lista || f.Alumnos.Count == 0) return null;
            alumno = f.Alumnos[Mathf.Max(0, Indice()) % f.Alumnos.Count];
            return alumno;
        }

        /// <summary>Prepara la voz del cuadro. El lienzo se queda quieto con su material de siempre.</summary>
        private void HacerVivo()
        {
            // el cuadro ya no se mueve (sin LienzoVivo: ni respira, ni se balancea, ni mueve la boca); solo conserva la voz
            voz = gameObject.AddComponent<AudioSource>();
            voz.spatialBlend = 1f; voz.minDistance = 1f; voz.maxDistance = 9f; voz.playOnAwake = false; voz.volume = 0.55f;
            voz.pitch = 0.85f + (fase % 1f) * 0.4f;
        }

        /// <summary>Dice algo: subtítulo, murmullo de voz y la boca del cuadro moviéndose mientras dura.</summary>
        private void Hablar(string quien, string texto)
        {
            float dura = Mathf.Clamp(1.2f + texto.Length * 0.055f, 2f, 7f);
            Anuario.Juego.Subtitulos.Decir(quien, texto, dura);
            hablaHasta = Mathf.Max(hablaHasta, Time.time) + dura;
            if (voz != null && (voz.clip = Murmullo(texto.Length)) != null) voz.Play();
        }

        protected override void Update()
        {
            base.Update();
            if (brillo != null)
            {
                float objetivo = enfocado && !Abierto ? intensidadBrillo * (0.85f + 0.15f * Mathf.Sin(Time.time * 4f)) : 0f;
                brillo.intensity = Mathf.MoveTowards(brillo.intensity, objetivo, Time.deltaTime * intensidadBrillo * 5f);
                brillo.enabled = brillo.intensity > 0.01f;
            }
            // al acercarse: con la cortina corrida llama la atención desde dentro; ya descubierto, comenta algo de la partida
            var cam = Camera.main;
            if (cam == null || Abierto || Time.time < proximaFrase || Anuario.Juego.MenuPrincipal.Activo) return;
            if (Vector3.Distance(cam.transform.position, punto.position) > distanciaHablar * Escala) return;
            proximaFrase = Time.time + (descubierto ? Random.Range(35f, 60f) : Random.Range(25f, 40f));
            Hablar(Quien(), descubierto ? Comentario() : TrasLaCortina[Random.Range(0, TrasLaCortina.Length)]);
        }

        /// <summary>Campanilla de reserva sintetizada (dos parciales que se apagan), por si falta la grabada.</summary>
        private static AudioClip Campanilla()
        {
            const int fr = 22050; int n = (int)(0.45f * fr);
            var datos = new float[n];
            for (int k = 0; k < n; k++)
            {
                float t = (float)k / fr, env = Mathf.Exp(-t * 9f) * Mathf.Min(1f, t * 400f);
                datos[k] = (Mathf.Sin(2 * Mathf.PI * 1318.5f * t) * 0.6f + Mathf.Sin(2 * Mathf.PI * 1975.5f * t) * 0.3f) * env * 0.5f;
            }
            var clip = AudioClip.Create("Campanilla", n, 1, fr, false); clip.SetData(datos, 0);
            return clip;
        }

        private static AudioClip[] murmullos;

        /// <summary>
        /// Voz del cuadro: una frase grabada de Resources/Sonidos/Murmullos (CC0, montadas por Herramientas/sonidos_cc0.py,
        /// ordenadas de más corta a más larga). Se elige una al azar entre las de duración parecida al texto.
        /// </summary>
        private static AudioClip Murmullo(int letras)
        {
            if (murmullos == null)
            {
                murmullos = Resources.LoadAll<AudioClip>("Sonidos/Murmullos");
                System.Array.Sort(murmullos, (x, y) => string.CompareOrdinal(x.name, y.name));
            }
            if (murmullos.Length == 0) return null;
            int centro = Mathf.RoundToInt(Mathf.InverseLerp(20f, 140f, letras) * (murmullos.Length - 1));
            int i = Mathf.Clamp(centro + Random.Range(-2, 3), 0, murmullos.Length - 1);
            return murmullos[i];
        }
    }
}
