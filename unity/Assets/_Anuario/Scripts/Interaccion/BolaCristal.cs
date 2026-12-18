using Anuario.Interfaz;
﻿using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Bola de cristal de la torre. Con E la cámara se acerca, la bola se ilumina, una niebla gira alrededor y en el
    /// cristal aparece un símbolo mágico: el sello alquímico de la casa que toca (fuego, tierra, aire, agua; un ojo
    /// cuando ya están las cuatro). Se dibuja encima de la bola en pantalla, así se ve siempre (el quad 3D de antes
    /// quedaba dentro del cristal y no se veía).
    /// Además de hablar, mirar la bola empieza la "visión" (<see cref="Anuario.Juego.Progreso.EmpezarVision"/>): durante
    /// un rato lo escondido brilla en azul (llaves en cofres o dormidas, páginas sueltas), las llaves de Ravenclaw se
    /// dejan ver para atraparlas con Abrir y el mapa de la galería marca dónde están. El texto dice qué falta y dónde.
    /// E o Esc para volver. La bola está en lo alto del pedestal (altura y radio en el inspector).
    /// La niebla, la luz de la visión y los símbolos están guardados en el prefab (hijo "Efecto_Bola" y texturas en
    /// Resources/Efectos; menú Anuario > Guardar efectos en los prefabs) y se retocan en el inspector.
    /// </summary>
    public class BolaCristal : InteractuableConFoco, Anuario.Ambiente.IEfectoGuardable
    {
        [Header("Bola")]
        [Tooltip("Centro de la bola sobre la base del prefab, en metros")]
        [SerializeField] private float alturaBola = 0.99f;
        [Tooltip("Radio de la bola, en metros")]
        [SerializeField] private float radioBola = 0.25f;
        [Tooltip("Distancia de la cámara a la bola al mirarla de cerca, en metros")]
        [SerializeField] private float distanciaFoco = 0.95f;
        [Header("Visión")]
        [Tooltip("Imagen que aparece dentro de la bola (opcional)")]
        [SerializeField] private Texture imagen;
        [Tooltip("Texto de la visión cuando no hay nada especial que contar")]
        [TextArea] [SerializeField] private string texto = "La bola muestra lo que está por venir...";
        [Tooltip("Lo mismo en inglés (vacío: el de arriba)")]
        [TextArea] [SerializeField] private string textoIngles = "The ball shows what is yet to come...";
        [Header("Brillo")]
        [Tooltip("Color del resplandor de la bola")]
        [SerializeField] private Color colorBrillo = new Color(0.45f, 0.7f, 1f);
        [Tooltip("Intensidad de la luz de la bola")]
        [SerializeField] private float intensidadBrillo = 6f;

        private Light luzBola, luzExtra;
        private float luzBase;
        private ParticleSystem niebla;
        private Renderer vision;
        private MaterialPropertyBlock bloque;
        private float k;
        private GUIStyle estilo;

        [Header("Duración")]
        [Tooltip("Segundos que dura la visión al mirar la bola")]
        [SerializeField] private float duracionVision = 90f;
        private string textoActual;
        private Anuario.Juego.Casa? casaSimbolo;
        private static readonly Texture2D[] simbolos = new Texture2D[5];
        private GUIStyle estiloSimbolo;
        private const string Contenedor = "Efecto_Bola";

        public override string Aviso => Idioma.T("E - Mirar la bola de cristal", "E - Look into the crystal ball");

        private Vector3 Centro => transform.position + Vector3.up * alturaBola * Escala;
        protected override Vector3 PuntoFoco => Centro;
        protected override Vector3 PosicionCamara
        {
            get
            {
                // desde donde llega el jugador, a la altura de la bola
                var cam = Camera.main.transform.parent != null ? Camera.main.transform.parent.position : Camera.main.transform.position;
                var d = cam - Centro; d.y = 0f;
                if (d.sqrMagnitude < 0.01f) d = -transform.forward;
                return Centro + d.normalized * distanciaFoco * Escala + Vector3.up * 0.12f * Escala;
            }
        }

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            CrearVolumen(new Vector3(0f, alturaBola * 0.6f, 0f), new Vector3(1.2f, alturaBola * 1.3f, 1.2f));
            if (transform.Find(Contenedor) == null) CrearEfecto();   // sin guardar en el prefab: se monta ahora
            var cont = transform.Find(Contenedor);
            // la luz de la bola es la del prefab, no la de la visión (que cuelga del contenedor)
            foreach (var l in GetComponentsInChildren<Light>(true))
                if (!l.transform.IsChildOf(cont)) { luzBola = l; break; }
            if (luzBola != null) luzBase = luzBola.intensity;
            luzExtra = cont.Find("Luz_Vision").GetComponent<Light>();
            niebla = cont.Find("Niebla_Bola").GetComponent<ParticleSystem>();
            // la imagen del inspector ya no se pone en un quad 3D (quedaba dentro del cristal): el símbolo se dibuja en OnGUI
        }

        /// <summary>Monta la niebla y la luz de la visión en el hijo "Efecto_Bola" (menú Anuario > Guardar efectos en los prefabs).</summary>
        public void Guardar()
        {
            var viejo = transform.Find(Contenedor);
            if (viejo != null) DestroyImmediate(viejo.gameObject);
            matNiebla = null; texSuave = null;   // que se guarden como assets
            CrearEfecto();
        }

        /// <summary>Crea las texturas de los símbolos como assets (se llama al guardar los efectos).</summary>
        [Anuario.Ambiente.GuardarMateriales]
        private static void GuardarSimbolos()
        {
            for (int i = 0; i < simbolos.Length; i++) simbolos[i] = null;
            for (int i = 0; i < simbolos.Length; i++) Simbolo(i == 4 ? (Anuario.Juego.Casa?)null : (Anuario.Juego.Casa)i);
        }

        /// <summary>Crea el efecto completo de la bola.</summary>
        private void CrearEfecto()
        {
            var c = new GameObject(Contenedor).transform;
            c.SetParent(transform, false);

            var go = new GameObject("Luz_Vision");
            go.transform.SetParent(c, false);
            go.transform.position = Centro;
            var luz = go.AddComponent<Light>();
            luz.type = LightType.Point; luz.color = colorBrillo; luz.range = 5f;
            luz.shadows = LightShadows.None; luz.intensity = 0f; luz.enabled = false;

            CrearNiebla(c);
        }

        /// <summary>Crea la niebla interior.</summary>
        private void CrearNiebla(Transform padre)
        {
            var go = new GameObject("Niebla_Bola");
            go.transform.SetParent(padre, false);
            go.transform.position = Centro;
            var niebla = go.AddComponent<ParticleSystem>();
            niebla.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);
            var main = niebla.main;
            main.loop = true; main.playOnAwake = false;
            main.startLifetime = 2.5f; main.startSpeed = 0f;
            main.startSize = new ParticleSystem.MinMaxCurve(radioBola * 0.35f * Escala, radioBola * 0.7f * Escala);
            main.startRotation = new ParticleSystem.MinMaxCurve(0f, Mathf.PI * 2f);
            main.startColor = new Color(colorBrillo.r, colorBrillo.g, colorBrillo.b, 0.35f);
            main.simulationSpace = ParticleSystemSimulationSpace.Local;
            main.maxParticles = 40;
            var em = niebla.emission; em.rateOverTime = 14f;
            // el cristal es opaco: la niebla corre pegada a su superficie, por fuera
            var sh = niebla.shape; sh.shapeType = ParticleSystemShapeType.Sphere; sh.radius = radioBola * 1.02f * Escala; sh.radiusThickness = 0f;
            var vel = niebla.velocityOverLifetime; vel.enabled = true; vel.space = ParticleSystemSimulationSpace.Local;
            vel.orbitalY = new ParticleSystem.MinMaxCurve(2.2f);          // la niebla gira dentro del cristal
            vel.radial = new ParticleSystem.MinMaxCurve(0f);
            var rot = niebla.rotationOverLifetime; rot.enabled = true; rot.z = new ParticleSystem.MinMaxCurve(0.8f);
            var col = niebla.colorOverLifetime; col.enabled = true;
            var g = new Gradient();
            g.SetKeys(new[] { new GradientColorKey(Color.white, 0f), new GradientColorKey(Color.white, 1f) },
                      new[] { new GradientAlphaKey(0f, 0f), new GradientAlphaKey(1f, 0.4f), new GradientAlphaKey(0f, 1f) });
            col.color = g;
            var r = go.GetComponent<ParticleSystemRenderer>();
            r.sharedMaterial = MaterialNiebla();
            r.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
        }

        /// <summary>Crea la imagen que aparece dentro de la bola.</summary>
        private void CrearVision()
        {
            if (imagen == null) return;
            var go = GameObject.CreatePrimitive(PrimitiveType.Quad);
            Destroy(go.GetComponent<Collider>());
            go.name = "Vision";
            go.transform.SetParent(transform, false);
            go.transform.position = Centro;
            go.transform.localScale = Vector3.one * radioBola * 1.3f;
            vision = go.GetComponent<Renderer>();
            vision.sharedMaterial = MaterialAditivo(imagen);
            // la visión con mezcla normal, no aditiva: sobre el cristal iluminado en azul, lo aditivo se perdía
            vision.sharedMaterial.SetFloat("_Blend", 0f);
            vision.sharedMaterial.SetFloat("_DstBlend", (float)UnityEngine.Rendering.BlendMode.OneMinusSrcAlpha);
            vision.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
            bloque = new MaterialPropertyBlock();
            vision.enabled = false;
        }

        private static Material matNiebla;
        private static Texture2D texSuave;

        /// <summary>Material aditivo de la niebla (asset M_Bola_Niebla si está guardado).</summary>
        private static Material MaterialNiebla()
        {
            if (matNiebla != null) return matNiebla;
            matNiebla = Anuario.Ambiente.EfectosGuardados.Cargar<Material>("M_Bola_Niebla");
            if (matNiebla != null) return matNiebla;
            var m = MaterialAditivo(Anuario.Ambiente.EfectosGuardados.Asset(TexturaSuave(), "T_Bola_Niebla"));
            return matNiebla = Anuario.Ambiente.EfectosGuardados.Asset(m, "M_Bola_Niebla");
        }

        /// <summary>Textura redonda y difuminada.</summary>
        private static Texture2D TexturaSuave()
        {
            if (texSuave != null) return texSuave;
            texSuave = new Texture2D(64, 64, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < 64; y++)
                for (int x = 0; x < 64; x++)
                {
                    float d = Vector2.Distance(new Vector2(x, y), new Vector2(31.5f, 31.5f)) / 32f;
                    float a = Mathf.Clamp01(1f - d); a = a * a * (0.7f + 0.3f * Mathf.PerlinNoise(x * 0.2f, y * 0.2f));
                    texSuave.SetPixel(x, y, new Color(1, 1, 1, a));
                }
            texSuave.Apply();
            return texSuave;
        }

        /// <summary>Material brillante con la textura indicada.</summary>
        private static Material MaterialAditivo(Texture tex)
        {
            var m = new Material(Anuario.Ambiente.ShadersJuego.Particulas);
            m.SetFloat("_Surface", 1f); m.SetFloat("_Blend", 2f);          // transparente, aditivo
            m.SetFloat("_SrcBlend", (float)UnityEngine.Rendering.BlendMode.SrcAlpha);
            m.SetFloat("_DstBlend", (float)UnityEngine.Rendering.BlendMode.One);
            m.SetFloat("_ZWrite", 0f);
            m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            m.renderQueue = (int)UnityEngine.Rendering.RenderQueue.Transparent;
            m.SetTexture("_BaseMap", tex);
            return m;
        }

        protected override void AlEmpezar()
        {
            luzExtra.enabled = true;
            niebla.Play();
            casaSimbolo = null;
            foreach (var c in Anuario.Juego.Progreso.Orden) if (!Anuario.Juego.Progreso.Colocado(c)) { casaSimbolo = c; break; }
            textoActual = Pronostico();
            Anuario.Juego.Progreso.EmpezarVision(duracionVision);
            Anuario.Ambiente.Efectos.Chispas(Centro, new Color(0.5f, 0.7f, 1f), 30, 0.6f, 1.6f, 0.03f);
        }

        /// <summary>Lo que dice la bola: qué falta y dónde buscarlo, según la partida.</summary>
        private string Pronostico()
        {
            string casa = casaSimbolo.HasValue ? casaSimbolo.Value.ToString() : null;
            int llaves = 0; string sala = null;
            foreach (var l in Anuario.Juego.LlaveAlada.Todas)
                if (l != null && l.Pendiente && casaSimbolo.HasValue && l.CasaLlave == casaSimbolo.Value) llaves++;
            int paginas = Anuario.Juego.Progreso.TotalPaginas - Anuario.Juego.Progreso.NumPaginas;
            string extra = paginas > 0 ? Idioma.T($" Quedan {paginas} páginas sueltas en los cofres: brillan en azul.", $" {paginas} loose pages remain in the chests: they glow blue.") : "";
            if (casa == null)
                return !Anuario.Juego.Progreso.AnuarioEncontrado
                         ? (paginas > 0 ? Idioma.T("Un ojo se abre en la niebla: el anuario del atril no se dejará coger hasta tener todas sus páginas.", "An eye opens in the mist: the yearbook on the lectern will not let itself be taken until it has all its pages.") + extra
                                        : Idioma.T("Un ojo se abre en la niebla: el anuario del atril ya está entero. Cógelo.", "An eye opens in the mist: the yearbook on the lectern is whole again. Take it."))
                     : !Anuario.Juego.Progreso.UltimaPagina ? Idioma.T("Un ojo se abre en la niebla: la última página espera en el cofre de las criptas.", "An eye opens in the mist: the last page waits in the chest in the crypts.") + extra
                     : Idioma.T("La bola ve la luz del día al final del túnel de las criptas. Corre.", "The ball sees daylight at the end of the crypt tunnel. Run.") + extra;
            if (casaSimbolo == Anuario.Juego.Casa.Ravenclaw && llaves > 0)
                sala = Idioma.T($"Las {llaves} llaves de Ravenclaw se dejan ver mientras dure la visión: atráelas con el hechizo Abrir ({Anuario.Jugador.Entrada.TeclaHechizo(2)}).", $"The {llaves} Ravenclaw keys show themselves while the vision lasts: pull them in with the Unlock spell ({Anuario.Jugador.Entrada.TeclaHechizo(2)}).");
            else if (Anuario.Juego.Progreso.EnMano(casaSimbolo.Value)) sala = Idioma.T($"El emblema de {casa} pesa en tu bolsillo: llévalo al atril.", $"The {casa} emblem weighs in your pocket: take it to the lectern.");
            else if (Anuario.Juego.Progreso.JaulaAbierta(casaSimbolo.Value)) sala = Idioma.T($"La jaula de {casa} está abierta: el emblema te espera.", $"The {casa} cage is open: the emblem awaits you.");
            else if (llaves > 0) sala = Idioma.T($"Faltan {llaves} llaves de {casa}; mientras dure la visión brillan en azul, también las escondidas.", $"{llaves} {casa} keys are missing; while the vision lasts they glow blue, even the hidden ones.");
            return Idioma.T($"El símbolo de {casa} arde en el cristal. {sala}{extra}", $"The {casa} symbol burns in the crystal. {sala}{extra}");
        }

        protected override void AlTerminar()
        {
            luzExtra.enabled = false;
            niebla.Stop(true, ParticleSystemStopBehavior.StopEmitting);
        }

        protected override void AlAvanzar(float v) => k = v;

        protected override void Update()
        {
            base.Update();
            if (!Abierto) return;
            float pulso = 0.85f + 0.15f * Mathf.Sin(Time.time * 2.3f);
            // con visión, el cristal brilla menos para que se distinga lo de dentro
            float brillo = vision != null ? 0.5f : 1f;
            luzExtra.intensity = intensidadBrillo * k * pulso * brillo;
            if (luzBola != null) luzBola.intensity = luzBase * (1f + 2f * k * pulso * brillo);
            if (vision != null)
            {
                // la visión flota en la cara del cristal que da a la cámara y aparece poco a poco
                var haciaCam = (Camera.main.transform.position - Centro).normalized;
                vision.transform.position = Centro + haciaCam * radioBola * 1.03f * Escala;
                vision.transform.rotation = Quaternion.LookRotation(vision.transform.position - Camera.main.transform.position);
                bloque.SetColor("_BaseColor", new Color(1, 1, 1, k * (0.8f + 0.2f * pulso)));
                vision.SetPropertyBlock(bloque);
            }
            if (!Abierto && luzBola != null) luzBola.intensity = luzBase;
        }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            if (!Abierto || k < 0.05f) return;
            DibujarSimbolo();
            string msg = !string.IsNullOrEmpty(textoActual) ? textoActual : Anuario.Interfaz.Idioma.Ingles && !string.IsNullOrEmpty(textoIngles) ? textoIngles : this.texto;
            if (string.IsNullOrEmpty(msg)) return;
            Anuario.Interfaz.EstiloUI.Empezar();
            estilo ??= new GUIStyle(GUI.skin.label) { alignment = TextAnchor.MiddleCenter, wordWrap = true, fontStyle = FontStyle.Italic, fontSize = Mathf.RoundToInt(Screen.height * 0.026f) };
            estilo.normal.textColor = new Color(0.75f, 0.88f, 1f, k);
            var r = new Rect(Screen.width * 0.15f, Screen.height * 0.06f, Screen.width * 0.7f, Screen.height * 0.16f);
            Anuario.Interfaz.EstiloUI.Panel(r, k);
            GUI.Label(new Rect(r.x + 16, r.y, r.width - 32, r.height), msg, estilo);
        }

        /// <summary>El símbolo, encima de la bola en pantalla: aparece con la niebla, late y gira despacio.</summary>
        private void DibujarSimbolo()
        {
            var cam = Camera.main;
            if (cam == null || Event.current.type != EventType.Repaint) return;
            var c = cam.WorldToScreenPoint(Centro);
            if (c.z <= 0f) return;
            var borde = cam.WorldToScreenPoint(Centro + cam.transform.right * radioBola * Escala);
            float rad = Mathf.Abs(borde.x - c.x) * 0.9f;
            var centro = new Vector2(c.x, Screen.height - c.y);
            float pulso = 0.8f + 0.2f * Mathf.Sin(Time.time * 2.3f);
            var tex = Simbolo(casaSimbolo);
            var matriz = GUI.matrix; var col = GUI.color;
            GUIUtility.RotateAroundPivot(Time.time * 8f, centro);
            GUI.color = new Color(0.55f, 0.78f, 1f, k * 0.35f * pulso);
            GUI.DrawTexture(new Rect(centro.x - rad * 1.25f, centro.y - rad * 1.25f, rad * 2.5f, rad * 2.5f), tex);   // halo
            GUI.color = new Color(0.8f, 0.92f, 1f, k * pulso);
            GUI.DrawTexture(new Rect(centro.x - rad, centro.y - rad, rad * 2f, rad * 2f), tex);
            GUI.matrix = matriz; GUI.color = col;
        }

        /// <summary>Sello alquímico dibujado a mano (anillos, runas y el triángulo del elemento de la casa).</summary>
        private static Texture2D Simbolo(Anuario.Juego.Casa? casa)
        {
            int i = casa.HasValue ? (int)casa.Value : 4;
            if (simbolos[i] != null) return simbolos[i];
            simbolos[i] = Anuario.Ambiente.EfectosGuardados.Cargar<Texture2D>("T_Bola_Simbolo" + i);
            if (simbolos[i] != null) return simbolos[i];
            const int N = 256;
            var t = new Texture2D(N, N, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp, name = "Simbolo_" + i };
            var px = new Color[N * N];
            // triángulo del elemento: fuego (arriba), tierra (abajo + barra), aire (arriba + barra), agua (abajo)
            bool arriba = i == 0 || i == 2, barra = i == 1 || i == 2;
            float s = arriba ? 1f : -1f;
            Vector2 a = new Vector2(0f, 0.5f * s), b = new Vector2(-0.43f, -0.25f * s), d = new Vector2(0.43f, -0.25f * s);
            for (int y = 0; y < N; y++)
                for (int x = 0; x < N; x++)
                {
                    var p = new Vector2((x + 0.5f) / N * 2f - 1f, (y + 0.5f) / N * 2f - 1f);
                    float r = p.magnitude, dist = 9f;
                    dist = Mathf.Min(dist, Mathf.Abs(r - 0.9f), Mathf.Abs(r - 0.78f));
                    // runas: trazos cortos entre los dos anillos
                    float ang = Mathf.Atan2(p.y, p.x), paso = Mathf.PI * 2f / 16f;
                    float ar = Mathf.Round(ang / paso) * paso;
                    if (r > 0.79f && r < 0.89f) dist = Mathf.Min(dist, Mathf.Abs(Mathf.Sin(ang - ar)) * r * (Mathf.RoundToInt(ar / paso) % 2 == 0 ? 1f : 1.6f));
                    if (i == 4)
                    {
                        // ojo: almendra y pupila
                        float e = Mathf.Abs(Mathf.Abs(p.y) - 0.32f * (1f - p.x * p.x / 0.36f));
                        if (Mathf.Abs(p.x) < 0.6f) dist = Mathf.Min(dist, e);
                        dist = Mathf.Min(dist, Mathf.Abs(r - 0.14f));
                    }
                    else
                    {
                        dist = Mathf.Min(dist, Segmento(p, a, b), Segmento(p, b, d), Segmento(p, d, a));
                        if (barra) dist = Mathf.Min(dist, Segmento(p, new Vector2(-0.3f, 0f), new Vector2(0.3f, 0f)));
                        dist = Mathf.Min(dist, Mathf.Abs(r - 0.06f));
                    }
                    float linea = Mathf.Clamp01(1f - dist / 0.018f);
                    float brillo = Mathf.Clamp01(1f - dist / 0.08f) * 0.35f;
                    px[y * N + x] = new Color(1f, 1f, 1f, Mathf.Max(linea, brillo));
                }
            t.SetPixels(px); t.Apply();
            simbolos[i] = Anuario.Ambiente.EfectosGuardados.Asset(t, "T_Bola_Simbolo" + i);
            return simbolos[i];
        }

        /// <summary>Distancia de un punto a un segmento.</summary>
        private static float Segmento(Vector2 p, Vector2 a, Vector2 b)
        {
            var ab = b - a; float u = Mathf.Clamp01(Vector2.Dot(p - a, ab) / ab.sqrMagnitude);
            return Vector2.Distance(p, a + ab * u);
        }
    }
}
