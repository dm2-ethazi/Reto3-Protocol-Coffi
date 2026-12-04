using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Bola de cristal de la torre. Con E la cámara se acerca, la bola se ilumina, una niebla gira
    /// dentro y aparece una imagen (flotando en el cristal) y un texto, los dos configurables.
    /// E o Esc para volver. La bola está en lo alto del pedestal (altura y radio en el inspector).
    /// </summary>
    public class BolaCristal : InteractuableConFoco
    {
        [Tooltip("Centro de la bola sobre la base del prefab, en metros")]
        [SerializeField] private float alturaBola = 0.99f;
        [SerializeField] private float radioBola = 0.25f;
        [SerializeField] private float distanciaFoco = 0.95f;
        [Tooltip("Imagen que aparece dentro de la bola (opcional)")]
        [SerializeField] private Texture imagen;
        [TextArea] [SerializeField] private string texto = "La bola muestra lo que está por venir...";
        [SerializeField] private Color colorBrillo = new Color(0.45f, 0.7f, 1f);
        [SerializeField] private float intensidadBrillo = 6f;

        private Light luzBola, luzExtra;
        private float luzBase;
        private ParticleSystem niebla;
        private Renderer vision;
        private MaterialPropertyBlock bloque;
        private float k;
        private GUIStyle estilo;

        public override string Aviso => "E - Mirar la bola de cristal";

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

        private void Awake()
        {
            CrearVolumen(new Vector3(0f, alturaBola * 0.6f, 0f), new Vector3(1.2f, alturaBola * 1.3f, 1.2f));
            luzBola = GetComponentInChildren<Light>();
            if (luzBola != null) luzBase = luzBola.intensity;

            var go = new GameObject("Luz_Vision");
            go.transform.SetParent(transform, false);
            go.transform.position = Centro;
            luzExtra = go.AddComponent<Light>();
            luzExtra.type = LightType.Point; luzExtra.color = colorBrillo; luzExtra.range = 5f;
            luzExtra.shadows = LightShadows.None; luzExtra.intensity = 0f; luzExtra.enabled = false;

            CrearNiebla();
            CrearVision();
        }

        private void CrearNiebla()
        {
            var go = new GameObject("Niebla_Bola");
            go.transform.SetParent(transform, false);
            go.transform.position = Centro;
            niebla = go.AddComponent<ParticleSystem>();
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
            r.sharedMaterial = MaterialAditivo(TexturaSuave());
            r.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
        }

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

        private static Material matSuave;
        private static Texture2D texSuave;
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

        private static Material MaterialAditivo(Texture tex)
        {
            var m = new Material(Shader.Find("Universal Render Pipeline/Particles/Unlit"));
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
            if (vision != null) vision.enabled = true;
        }

        protected override void AlTerminar()
        {
            luzExtra.enabled = false;
            niebla.Stop(true, ParticleSystemStopBehavior.StopEmitting);
            if (vision != null) vision.enabled = false;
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

        private void OnGUI()
        {
            if (!Abierto || k < 0.05f || string.IsNullOrEmpty(texto)) return;
            Anuario.Interfaz.EstiloUI.Empezar();
            estilo ??= new GUIStyle(GUI.skin.label) { alignment = TextAnchor.MiddleCenter, wordWrap = true, fontStyle = FontStyle.Italic, fontSize = Mathf.RoundToInt(Screen.height * 0.032f) };
            estilo.normal.textColor = new Color(0.75f, 0.88f, 1f, k);
            var r = new Rect(Screen.width * 0.15f, Screen.height * 0.08f, Screen.width * 0.7f, Screen.height * 0.12f);
            Anuario.Interfaz.EstiloUI.Panel(r, k);
            GUI.Label(new Rect(r.x + 16, r.y, r.width - 32, r.height), texto, estilo);
        }
    }
}
