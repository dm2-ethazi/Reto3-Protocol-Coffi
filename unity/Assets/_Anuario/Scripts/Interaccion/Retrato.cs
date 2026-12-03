using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Retrato tapado por una cortina de terciopelo de dos paños (hijo "Cortina", <see cref="Anuario.Ambiente.CortinaTerciopelo"/>;
    /// si no la hay, el "Velo" viejo de un solo paño). Con E la cortina se recoge a los lados,
    /// un foco ilumina el cuadro y la cámara se acerca a "Punto_Retrato". Con E o Esc se vuelve:
    /// la cámara regresa al jugador y la cortina se cierra.
    /// El prefab mira hacia -Z (el muro está en z = 0 y la sala delante).
    /// </summary>
    public class Retrato : InteractuableConFoco
    {
        [Header("Personaje")]
        [Tooltip("Slug del personaje en la API (p. ej. harry-potter). Vacío: el de Resources/Expositores.json según el orden de los retratos")]
        [SerializeField] private string slug;
        [SerializeField] private Transform velo;
        [SerializeField] private Transform punto;
        // la imagen del cuadro solo llega de la API (GET /characters/{slug}/media/retrato); sin ella, lienzo en blanco
        private Texture imagen;
        private static Texture2D lienzoVacio;
        [Tooltip("Distancia de la cámara al cuadro, en metros")]
        [SerializeField] private float distanciaFoco = 1.25f;
        [Tooltip("Media anchura de la cortina en su espacio local")]
        [SerializeField] private float medioAncho = 0.72f;
        [Tooltip("Parte de la cortina que queda recogida en el lateral")]
        [SerializeField] private float recogida = 0.13f;
        [SerializeField] private Color colorLuz = new Color(1f, 0.82f, 0.6f);
        [SerializeField] private float intensidadLuz = 3.5f;
        [Header("Aviso al apuntarle")]
        [Tooltip("Luz dorada que enciende el marco mientras el jugador lo apunta")]
        [SerializeField] private Color colorBrillo = new Color(1f, 0.76f, 0.32f);
        [SerializeField] private float intensidadBrillo = 1.6f;
        [Header("Retrato vivo")]
        [Tooltip("Shaders/LienzoVivo: el cuadro respira, se balancea y mueve la boca al hablar")]
        [SerializeField] private Shader shaderLienzo;
        [SerializeField] private float distanciaHablar = 3.5f;

        private Vector3 veloEscala, veloPos;
        private Anuario.Ambiente.CortinaTerciopelo cortina;
        private Light luz, brillo;
        private AudioSource campanilla;
        private bool enfocado;
        private float ultimaCampanilla = -10f;
        private static AudioClip sonidoCampanilla;
        private Material lienzoVivo;
        private AudioSource voz;
        private float hablaHasta, proximaFrase, fase;
        private Anuario.Juego.Alumno alumno;
        private static readonly string[] TrasLaCortina = {
            "¡Eh, tú! Corre la cortina, que aquí dentro no se ve nada.", "¿Hay alguien ahí? Hace años que nadie me visita.",
            "Psst... Ábreme y te cuento cómo salir de aquí.", "¡Por fin unos pasos! Aparta este trapo, anda." };

        public override string Aviso => "E - Ver retrato";

        /// <summary>Hacia dónde mira el cuadro (hacia la sala).</summary>
        private Vector3 Salida => -transform.forward;
        protected override Vector3 PuntoFoco => punto.position;
        protected override Vector3 PosicionCamara => punto.position + Salida * distanciaFoco * Escala;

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
            if (sonidoCampanilla == null) sonidoCampanilla = Campanilla();
            campanilla.clip = sonidoCampanilla;
        }

        /// <summary>Al apuntarle: el marco brilla en dorado y suena una campanilla (como mucho una vez por segundo).</summary>
        public override void Enfocado(bool si)
        {
            enfocado = si;
            if (si && !Abierto && Time.time - ultimaCampanilla > 1f && campanilla != null)
            {
                ultimaCampanilla = Time.time;
                campanilla.Play();
            }
        }

        private void Start()
        {
            // el slug se decide en Start: en Awake aún no están todos los retratos para saber el orden
            if (string.IsNullOrWhiteSpace(slug)) slug = Anuario.Interaccion.FichaPersonaje.SlugDeExpositor(Indice());
            if (string.IsNullOrWhiteSpace(slug)) { Debug.LogWarning($"Retrato '{name}': sin slug; abrirá una ficha vacía.", this); return; }
            FichaPersonaje.Registrar(slug);
            // carga previa: nombre para lo que dice el cuadro y retrato de la API en el lienzo (si lo hay)
            Anuario.Api.ClienteApi.PedirFicha(slug, null, null);
            Anuario.Api.ClienteApi.PedirRetrato(slug, tex => { PonerImagen(tex); FichaPersonaje.RetratoRecibido(slug, tex); });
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
            var bloque = new MaterialPropertyBlock();
            r.GetPropertyBlock(bloque);
            bloque.SetTexture("_BaseMap", tex);
            r.SetPropertyBlock(bloque);
        }

        protected override void AlEmpezar()
        {
            luz.enabled = true;
            FichaPersonaje.Abrir(slug, imagen);
            var p = Anuario.Api.ClienteApi.EnMemoria(slug);
            var a = Alumno();
            string quien = Quien();
            if (p != null) Hablar(quien, $"Soy {Anuario.Api.TextoFicha.Campo(p.nombre)}, de {Anuario.Api.TextoFicha.Casa(p.casa)}. Mira mi ficha del anuario.");
            else Hablar(quien, a != null ? $"Soy {a.nombre}, de {a.casa}. «{a.frase}»" : "Hace tanto que nadie me mira...");
            var obj = Anuario.Juego.Progreso.Objetivo();
            if (!string.IsNullOrEmpty(obj)) Hablar(quien, "Un consejo: " + char.ToLower(obj[0]) + obj.Substring(1) + ".");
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
            if (p != null && !string.IsNullOrWhiteSpace(p.nombre)) return "Retrato de " + Anuario.Api.TextoFicha.Limpiar(p.nombre);
            var a = Alumno();
            return a != null ? $"Retrato de {a.nombre}" : "Retrato";
        }

        protected override void AlAvanzar(float k)
        {
            if (cortina != null) cortina.Apertura = k;
            if (velo != null)
            {
                // se recoge hacia el lado izquierdo con una leve ondulación, como una tela al correrse
                float s = Mathf.Lerp(1f, recogida, k);
                float onda = Mathf.Sin(k * Mathf.PI) * 0.04f;
                velo.localScale = new Vector3(veloEscala.x * s, veloEscala.y * (1f - onda * 0.5f), veloEscala.z * (1f + onda * 6f));
                velo.localPosition = veloPos + new Vector3(-medioAncho * (1f - s) * veloEscala.x, 0f, 0f);
            }
            luz.intensity = intensidadLuz * k;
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

        /// <summary>Cambia el material del lienzo por el que se mueve (con la misma imagen).</summary>
        private void HacerVivo()
        {
            if (shaderLienzo == null || !shaderLienzo.isSupported) return;
            var lienzo = transform.Find("Lienzo"); var r = lienzo != null ? lienzo.GetComponentInChildren<Renderer>() : null;
            if (r == null) return;
            lienzoVivo = new Material(shaderLienzo);
            lienzoVivo.SetTexture("_BaseMap", LienzoVacio());   // el óleo de relleno ya no se usa: la imagen es la de la API
            lienzoVivo.SetFloat("_Fase", fase);
            r.sharedMaterial = lienzoVivo;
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
            if (voz != null) { voz.clip = Murmullo(texto.Length); voz.Play(); }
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
            if (lienzoVivo != null) lienzoVivo.SetFloat("_Habla", Mathf.MoveTowards(lienzoVivo.GetFloat("_Habla"), Time.time < hablaHasta ? 1f : 0f, Time.deltaTime * 4f));
            // al acercarse con la cortina corrida, llama la atención desde dentro (cada 25-40 s como mucho)
            var cam = Camera.main;
            if (cam == null || Abierto || Time.time < proximaFrase || Anuario.Juego.MenuPrincipal.Activo) return;
            if (Vector3.Distance(cam.transform.position, punto.position) > distanciaHablar * Escala) return;
            proximaFrase = Time.time + Random.Range(25f, 40f);
            Hablar(Quien(), TrasLaCortina[Random.Range(0, TrasLaCortina.Length)]);
        }

        /// <summary>Campanilla corta sintetizada (dos parciales que se apagan), sin archivos de audio.</summary>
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

        /// <summary>Murmullo de voz sintetizado (sílabas con tono y vibrato), sin archivos de audio.</summary>
        private static AudioClip Murmullo(int letras)
        {
            const int fr = 22050; int silabas = Mathf.Clamp(letras / 4, 4, 24);
            var datos = new System.Collections.Generic.List<float>();
            var r = new System.Random(letras * 7919);
            for (int s = 0; s < silabas; s++)
            {
                float dur = 0.09f + (float)r.NextDouble() * 0.11f, f0 = 150f + (float)r.NextDouble() * 90f, f1 = 500f + (float)r.NextDouble() * 900f;
                int n = (int)(dur * fr);
                for (int k = 0; k < n; k++)
                {
                    float tt = (float)k / fr, env = Mathf.Sin(Mathf.PI * k / n);
                    float f = f0 * (1f + 0.03f * Mathf.Sin(tt * 30f));
                    float v = Mathf.Sin(2 * Mathf.PI * f * tt) * 0.5f + Mathf.Sin(2 * Mathf.PI * f * 2 * tt) * 0.25f + Mathf.Sin(2 * Mathf.PI * f1 * tt) * 0.08f;
                    datos.Add(v * env * env * 0.35f);
                }
                int pausa = (int)((0.02f + (float)r.NextDouble() * 0.06f) * fr); for (int k = 0; k < pausa; k++) datos.Add(0f);
            }
            var clip = AudioClip.Create("Murmullo", datos.Count, 1, fr, false); clip.SetData(datos.ToArray(), 0);
            return clip;
        }
    }
}
