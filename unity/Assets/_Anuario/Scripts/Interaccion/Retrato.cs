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
        [SerializeField] private Transform velo;
        [SerializeField] private Transform punto;
        [Tooltip("Foto o cuadro de este retrato. Vacío: se ve el óleo de relleno")]
        [SerializeField] private Texture imagen;
        [Tooltip("Distancia de la cámara al cuadro, en metros")]
        [SerializeField] private float distanciaFoco = 1.25f;
        [Tooltip("Media anchura de la cortina en su espacio local")]
        [SerializeField] private float medioAncho = 0.72f;
        [Tooltip("Parte de la cortina que queda recogida en el lateral")]
        [SerializeField] private float recogida = 0.13f;
        [SerializeField] private Color colorLuz = new Color(1f, 0.82f, 0.6f);
        [SerializeField] private float intensidadLuz = 3.5f;
        [Header("Retrato vivo")]
        [Tooltip("Shaders/LienzoVivo: el cuadro respira, se balancea y mueve la boca al hablar")]
        [SerializeField] private Shader shaderLienzo;
        [SerializeField] private float distanciaHablar = 3.5f;

        private Vector3 veloEscala, veloPos;
        private Anuario.Ambiente.CortinaTerciopelo cortina;
        private Light luz;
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
            if (imagen != null) PonerImagen(imagen);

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
        }

        /// <summary>Cambia la imagen del lienzo (hijo "Lienzo") sin tocar el material compartido.</summary>
        public void PonerImagen(Texture tex)
        {
            imagen = tex;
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
            var a = Alumno();
            string quien = a != null ? $"Retrato de {a.nombre}" : "Retrato";
            Hablar(quien, a != null ? $"Soy {a.nombre}, de {a.casa}. «{a.frase}»" : "Hace tanto que nadie me mira...");
            var obj = Anuario.Juego.Progreso.Objetivo();
            if (!string.IsNullOrEmpty(obj)) Hablar(quien, "Un consejo: " + char.ToLower(obj[0]) + obj.Substring(1) + ".");
        }
        protected override void AlTerminar() => luz.enabled = false;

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
            var todos = FindObjectsByType<Retrato>(FindObjectsSortMode.None);
            System.Array.Sort(todos, (x, y) => string.CompareOrdinal(x.name, y.name));
            int i = System.Array.IndexOf(todos, this);
            alumno = f.Alumnos[Mathf.Max(0, i) % f.Alumnos.Count];
            if (alumno.foto != null && imagen == null) PonerImagen(alumno.foto);
            return alumno;
        }

        /// <summary>Cambia el material del lienzo por el que se mueve (con la misma imagen).</summary>
        private void HacerVivo()
        {
            if (shaderLienzo == null || !shaderLienzo.isSupported) return;
            var lienzo = transform.Find("Lienzo"); var r = lienzo != null ? lienzo.GetComponentInChildren<Renderer>() : null;
            if (r == null) return;
            lienzoVivo = new Material(shaderLienzo);
            var tex = r.sharedMaterial != null && r.sharedMaterial.HasProperty("_BaseMap") ? r.sharedMaterial.GetTexture("_BaseMap") : null;
            if (tex != null) lienzoVivo.SetTexture("_BaseMap", tex);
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
            if (lienzoVivo != null) lienzoVivo.SetFloat("_Habla", Mathf.MoveTowards(lienzoVivo.GetFloat("_Habla"), Time.time < hablaHasta ? 1f : 0f, Time.deltaTime * 4f));
            // al acercarse con la cortina corrida, llama la atención desde dentro (cada 25-40 s como mucho)
            var cam = Camera.main;
            if (cam == null || Abierto || Time.time < proximaFrase || Anuario.Juego.MenuPrincipal.Activo) return;
            if (Vector3.Distance(cam.transform.position, punto.position) > distanciaHablar * Escala) return;
            proximaFrase = Time.time + Random.Range(25f, 40f);
            var a = Alumno();
            Hablar(a != null ? $"Retrato de {a.nombre}" : "Retrato", TrasLaCortina[Random.Range(0, TrasLaCortina.Length)]);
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
