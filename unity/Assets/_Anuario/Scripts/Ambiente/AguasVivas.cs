using System.Collections.Generic;
using UnityEngine;
using UnityEngine.Rendering;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Convierte en agua de verdad las mallas con material de agua (M_Agua del estanque y M_AguaCharco de los charcos):
    /// material de espejo oscuro con dos capas de ondas que se mueven (normal map generado aquí), y un trigger encima
    /// para que, al pisar o meterse, salgan ondas en la superficie, gotas y el sonido de chapoteo.
    /// Todo se crea al arrancar (las mallas del agua salen de la sala generada, no de un prefab); solo los materiales y
    /// texturas de las ondas y las gotas se guardan como assets con el menú Anuario > Guardar efectos en los prefabs.
    /// </summary>
    public class AguasVivas : MonoBehaviour
    {
        [Header("Sonido")]
        [Tooltip("Sonido de chapoteo al pisar o meterse en el agua")]
        [SerializeField] private AudioClip chapoteo;
        [Header("Aspecto")]
        [Tooltip("Shaders/Agua.shader: fondo visible con refracción, absorción por profundidad, Fresnel y destellos. Vacío: el agua de espejo de antes")]
        [SerializeField] private Shader shaderAgua;
        [Tooltip("Color del agua del estanque")]
        [SerializeField] private Color colorEstanque = new Color(0.012f, 0.022f, 0.02f, 1f);
        [Tooltip("Color del agua de los charcos")]
        [SerializeField] private Color colorCharco = new Color(0.035f, 0.035f, 0.032f, 1f);
        [Header("Ondas")]
        [Tooltip("Desplazamiento por segundo (UV) de la primera capa de ondas")]
        [SerializeField] private Vector2 velocidadA = new Vector2(0.018f, 0.011f);
        [Tooltip("Desplazamiento por segundo (UV) de la segunda capa de ondas")]
        [SerializeField] private Vector2 velocidadB = new Vector2(-0.013f, 0.016f);

        private readonly List<Material> materiales = new List<Material>();
        private Texture2D olas;

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            olas = NormalOlas(256);
            foreach (var r in FindObjectsByType<MeshRenderer>(FindObjectsSortMode.None))
            {
                var mat = r.sharedMaterial;
                if (mat == null || !mat.name.StartsWith("M_Agua")) continue;
                bool charco = mat.name.Contains("Charco");
                Material m;
                if (shaderAgua != null && shaderAgua.isSupported) { m = new Material(shaderAgua) { name = mat.name }; AguaReal(m, charco); }
                else { m = new Material(mat) { name = mat.name }; HacerAgua(m, charco ? colorCharco : colorEstanque, r.bounds.size, charco); }
                r.sharedMaterial = m; materiales.Add(m);
                r.shadowCastingMode = ShadowCastingMode.Off;
                CrearTrigger(r, charco);
            }
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            float t = Time.time;
            foreach (var m in materiales)
            {
                if (m.shader == shaderAgua) continue;   // el shader propio mueve sus ondas solo
                m.SetTextureOffset("_BumpMap", velocidadA * t);
                m.SetTextureOffset("_DetailNormalMap", velocidadB * t);
            }
        }

        /// <summary>El agua con el shader propio: el estanque oscuro y profundo; los charcos casi transparentes.</summary>
        private void AguaReal(Material m, bool charco)
        {
            m.SetTexture("_Olas", olas);
            if (charco)
            {
                m.SetColor("_ColorSomero", new Color(0.8f, 0.8f, 0.78f)); m.SetColor("_ColorProfundo", new Color(0.02f, 0.02f, 0.018f));
                m.SetFloat("_Absorcion", 30f); m.SetFloat("_TamOlas", 0.9f); m.SetFloat("_FuerzaOlas", 0.25f);
                m.SetFloat("_Refraccion", 0.015f); m.SetFloat("_BordeHumedo", 0.004f); m.SetFloat("_FuerzaReflejo", 0f);
            }
            else
            {
                m.SetColor("_ColorSomero", new Color(0.5f, 0.6f, 0.55f)); m.SetColor("_ColorProfundo", new Color(0.006f, 0.014f, 0.012f));
                m.SetFloat("_Absorcion", 3f); m.SetFloat("_TamOlas", 1.6f); m.SetFloat("_FuerzaOlas", 0.55f);
                m.SetFloat("_Refraccion", 0.05f); m.SetFloat("_BordeHumedo", 0.05f); m.SetFloat("_FuerzaReflejo", 0f);   // la sonda de la cripta sale gris: solo destellos
            }
        }

        /// <summary>Da al material el aspecto de agua en movimiento.</summary>
        private void HacerAgua(Material m, Color c, Vector3 tam, bool charco)
        {
            // opaco: con transparencia parcial el agua salia gris lechosa en este proyecto (probado en Play); un espejo
            // oscuro con ondas y los destellos del fuego se lee mejor como agua quieta de cripta
            m.SetFloat("_Surface", 0f);
            m.SetColor("_BaseColor", c);
            m.SetFloat("_Smoothness", 0.96f); m.SetFloat("_Metallic", 0f);
            // sin reflejo de entorno (la sonda en tiempo real aun no ha pintado y devuelve gris: el agua se veia como cemento);
            // el agua brilla con los destellos de antorchas y velas, que es lo que se ve en una cripta a oscuras
            m.SetFloat("_EnvironmentReflections", 0f); m.EnableKeyword("_ENVIRONMENTREFLECTIONS_OFF");
            m.SetFloat("_SpecularHighlights", 1f); m.DisableKeyword("_SPECULARHIGHLIGHTS_OFF");
            // dos capas de ondas de distinto tamaño que se mueven en direcciones distintas
            float tiles = Mathf.Max(1f, Mathf.Max(tam.x, tam.z) / (charco ? 1.2f : 1.8f));
            m.SetTexture("_BumpMap", olas); m.SetTextureScale("_BumpMap", Vector2.one * tiles);
            m.SetFloat("_BumpScale", charco ? 0.25f : 0.45f); m.EnableKeyword("_NORMALMAP");
            m.SetTexture("_DetailNormalMap", olas); m.SetTextureScale("_DetailNormalMap", Vector2.one * tiles * 2.3f);
            m.SetFloat("_DetailNormalMapScale", charco ? 0.2f : 0.35f);
            m.SetTexture("_DetailAlbedoMap", Texture2D.grayTexture); m.SetFloat("_DetailAlbedoMapScale", 1f);
            m.SetTexture("_DetailMask", Texture2D.whiteTexture);
            m.EnableKeyword("_DETAIL_MULX2");
        }

        /// <summary>Crea la zona que detecta las pisadas en el agua.</summary>
        private void CrearTrigger(MeshRenderer r, bool charco)
        {
            var b = r.bounds;
            var go = new GameObject("Agua_" + r.name);
            go.transform.SetParent(transform, false);
            go.transform.position = new Vector3(b.center.x, b.max.y + 0.4f, b.center.z);
            go.layer = 2;   // Ignore Raycast: que no lo tome por suelo ni por pared
            var bc = go.AddComponent<BoxCollider>();
            bc.isTrigger = true;
            bc.size = new Vector3(b.size.x, 1.2f, b.size.z);
            var a = go.AddComponent<AguaViva>();
            a.Iniciar(b.max.y, charco, chapoteo);
        }

        // ------------------------------------------------------------------ texturas generadas
        /// <summary>Normal map de olas suaves y repetible (suma de ondas con periodo entero).</summary>
        private static Texture2D NormalOlas(int n)
        {
            var h = new float[n, n];
            var rnd = new System.Random(11);
            for (int k = 0; k < 14; k++)
            {
                int fx = rnd.Next(1, 7) * (rnd.Next(2) == 0 ? 1 : -1), fy = rnd.Next(1, 7);
                float a = 1f / Mathf.Sqrt(fx * fx + fy * fy), fase = (float)rnd.NextDouble() * 6.28f;
                for (int y = 0; y < n; y++)
                    for (int x = 0; x < n; x++)
                        h[x, y] += a * Mathf.Sin(2 * Mathf.PI * (fx * x + fy * y) / n + fase);
            }
            var tex = new Texture2D(n, n, TextureFormat.RGBA32, true, true) { wrapMode = TextureWrapMode.Repeat };
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    float dx = h[(x + 1) % n, y] - h[(x + n - 1) % n, y], dy = h[x, (y + 1) % n] - h[x, (y + n - 1) % n];
                    var v = new Vector3(-dx * 2.2f, -dy * 2.2f, 1f).normalized;
                    tex.SetPixel(x, y, new Color(v.x * 0.5f + 0.5f, v.y * 0.5f + 0.5f, v.z * 0.5f + 0.5f, 1f));
                }
            tex.Apply(true);
            return tex;
        }

        /// <summary>Textura de un anillo para las ondas.</summary>
        internal static Texture2D Anillo(int n)
        {
            var tex = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    float d = Vector2.Distance(new Vector2(x + 0.5f, y + 0.5f), new Vector2(n / 2f, n / 2f)) / (n / 2f);
                    float a = Mathf.Clamp01(1f - Mathf.Abs(d - 0.82f) / 0.12f);
                    tex.SetPixel(x, y, new Color(1, 1, 1, a * a));
                }
            tex.Apply();
            return tex;
        }

        /// <summary>Textura de un punto difuminado para las gotas.</summary>
        internal static Texture2D PuntoSuave(int n)
        {
            var tex = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    float d = Vector2.Distance(new Vector2(x + 0.5f, y + 0.5f), new Vector2(n / 2f, n / 2f)) / (n / 2f);
                    float a = Mathf.Clamp01(1f - d);
                    tex.SetPixel(x, y, new Color(1, 1, 1, a * a));
                }
            tex.Apply();
            return tex;
        }
    }

    /// <summary>
    /// Trigger sobre una superficie de agua: al pisarla salen ondas concéntricas en la superficie y, al entrar
    /// en el estanque o moverse deprisa, gotas que saltan y el chapoteo (en los charcos el paso ya suena a agua).
    /// </summary>
    public class AguaViva : MonoBehaviour
    {
        private float nivel; private bool charco; private AudioClip clip;
        private ParticleSystem ondas, gotas;
        private float siguiente;
        private Vector3 ultima;

        private static Material matOndas, matGotas;

        /// <summary>Prepara la zona con su nivel de agua y su sonido.</summary>
        public void Iniciar(float nivelAgua, bool esCharco, AudioClip chapoteo)
        {
            nivel = nivelAgua; charco = esCharco; clip = chapoteo;
            ondas = Sistema("Ondas", false);
            gotas = Sistema("Gotas", true);
        }

        /// <summary>Material de las ondas (anillo) o de las gotas: el guardado en Resources/Efectos o, si falta, uno nuevo.</summary>
        private static Material MaterialParticulas(bool sonGotas)
        {
            var guardado = sonGotas ? matGotas : matOndas;
            if (guardado != null) return guardado;
            string nombre = sonGotas ? "M_Agua_Gotas" : "M_Agua_Ondas";
            var mat = EfectosGuardados.Cargar<Material>(nombre);
            if (mat == null)
            {
                var sh = Anuario.Ambiente.ShadersJuego.Particulas;
                if (sh == null) return null;
                mat = new Material(sh);
                mat.SetFloat("_Surface", 1f); mat.SetFloat("_Blend", 0f);
                mat.SetOverrideTag("RenderType", "Transparent");
                mat.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha); mat.SetInt("_DstBlend", (int)BlendMode.OneMinusSrcAlpha);
                mat.SetInt("_ZWrite", 0); mat.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
                mat.renderQueue = (int)RenderQueue.Transparent + 1;
                var tex = sonGotas ? AguasVivas.PuntoSuave(32) : AguasVivas.Anillo(64);
                mat.SetTexture("_BaseMap", EfectosGuardados.Asset(tex, sonGotas ? "T_Agua_Gota" : "T_Agua_Anillo"));
                mat = EfectosGuardados.Asset(mat, nombre);
            }
            if (sonGotas) matGotas = mat; else matOndas = mat;
            return mat;
        }

        /// <summary>Lo llama el menú Anuario > Guardar efectos en los prefabs: deja las ondas y las gotas como assets.</summary>
        [GuardarMateriales]
        private static void GuardarMateriales()
        {
            matOndas = matGotas = null;
            MaterialParticulas(false); MaterialParticulas(true);
        }

        /// <summary>Crea las partículas de ondas o de gotas.</summary>
        private ParticleSystem Sistema(string nombre, bool sonGotas)
        {
            var go = new GameObject(nombre); go.transform.SetParent(transform, false);
            var ps = go.AddComponent<ParticleSystem>();
            ps.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);
            var main = ps.main;
            main.loop = false; main.playOnAwake = false; main.simulationSpace = ParticleSystemSimulationSpace.World;
            main.maxParticles = 200;
            var em = ps.emission; em.enabled = false;
            var sh = ps.shape; sh.enabled = false;
            var col = ps.colorOverLifetime; col.enabled = true;
            var g = new Gradient();
            g.SetKeys(new[] { new GradientColorKey(Color.white, 0), new GradientColorKey(Color.white, 1) },
                      new[] { new GradientAlphaKey(sonGotas ? 0.8f : 0.55f, 0), new GradientAlphaKey(0, 1) });
            col.color = g;
            var r = go.GetComponent<ParticleSystemRenderer>();
            if (sonGotas)
            {
                main.startLifetime = new ParticleSystem.MinMaxCurve(0.35f, 0.6f);
                main.startSpeed = new ParticleSystem.MinMaxCurve(1.2f, 2.4f);
                main.startSize = new ParticleSystem.MinMaxCurve(0.02f, 0.05f);
                main.gravityModifier = 1f;
                main.startColor = new Color(0.75f, 0.8f, 0.78f, 0.8f);
            }
            else
            {
                main.startLifetime = 1.1f; main.startSpeed = 0f;
                main.startSize = 0.25f; main.startColor = new Color(0.7f, 0.75f, 0.72f, 0.5f);
                main.startRotation3D = true;
                var sz = ps.sizeOverLifetime; sz.enabled = true;
                sz.size = new ParticleSystem.MinMaxCurve(1f, AnimationCurve.Linear(0, 0.2f, 1, 1f));
                main.startSizeMultiplier = charco ? 1.0f : 1.6f;
                r.alignment = ParticleSystemRenderSpace.World;
            }
            var matSistema = MaterialParticulas(sonGotas);
            if (matSistema != null) r.sharedMaterial = matSistema;
            r.shadowCastingMode = ShadowCastingMode.Off; r.receiveShadows = false;
            return ps;
        }

        /// <summary>Responde cuando algo entra en la zona.</summary>
        private void OnTriggerEnter(Collider c)
        {
            if (c.GetComponent<CharacterController>() == null) return;
            ultima = c.transform.position;
            if (!charco) Salpicar(c.transform.position, true);
        }

        /// <summary>Responde mientras algo sigue en la zona.</summary>
        private void OnTriggerStay(Collider c)
        {
            if (c.GetComponent<CharacterController>() == null) return;
            var p = c.transform.position;
            float v = Vector3.Distance(new Vector3(p.x, 0, p.z), new Vector3(ultima.x, 0, ultima.z)) / Mathf.Max(Time.fixedDeltaTime, 1e-4f);
            ultima = p;
            if (v < 0.4f || Time.time < siguiente) return;
            siguiente = Time.time + (charco ? 0.42f : 0.33f);
            Salpicar(p, false);
        }

        /// <summary>Emite ondas, gotas y sonido en el punto pisado.</summary>
        private void Salpicar(Vector3 p, bool fuerte)
        {
            var q = new Vector3(p.x, nivel + 0.01f, p.z);
            var ep = new ParticleSystem.EmitParams { position = q, rotation3D = new Vector3(90, Random.Range(0, 360f), 0), applyShapeToPosition = false };
            ondas.Emit(ep, 1);
            if (fuerte) { ep.startSize = 0.45f; ondas.Emit(ep, 1); }
            var eg = new ParticleSystem.EmitParams { position = q };
            for (int i = 0; i < (fuerte ? 22 : charco ? 3 : 7); i++)
            {
                var d = Random.insideUnitCircle * (fuerte ? 0.8f : 0.35f);
                eg.velocity = new Vector3(d.x, Random.Range(fuerte ? 1.6f : 0.8f, fuerte ? 3.2f : 1.6f), d.y);
                gotas.Emit(eg, 1);
            }
            if (!charco && clip != null) AudioSource.PlayClipAtPoint(clip, q, fuerte ? 0.9f : 0.35f);
        }
    }
}
