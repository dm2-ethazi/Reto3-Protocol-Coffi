using UnityEngine;
using UnityEngine.Rendering;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Haz de luz fría que sale de una grieta luminosa, con motas de polvo flotando dentro.
    /// Barato: tres planos cruzados aditivos (sin cálculo volumétrico) y un sistema de partículas.
    /// El haz sale por +Z local y cae un poco; se crea al arrancar, sin assets extra.
    /// Con efectos medios o bajos (ajustes del juego) lleva la mitad de motas.
    /// </summary>
    public class HazPolvo : MonoBehaviour
    {
        [Header("Medidas (m)")]
        [Tooltip("Largo del haz hacia +Z local, en metros")]
        [SerializeField] private float largo = 4f;
        [Tooltip("Ancho del haz, en metros")]
        [SerializeField] private float ancho = 1.6f;
        [Tooltip("Alto del haz, en metros")]
        [SerializeField] private float alto = 2.2f;
        [Header("Aspecto")]
        [Tooltip("Color y transparencia del haz")]
        [SerializeField] private Color color = new Color(0.45f, 0.65f, 1f, 0.16f);
        [Tooltip("Número de motas de polvo (la mitad con efectos medios o bajos)")]
        [SerializeField] private int motas = 70;

        private static Texture2D texHaz, texMota;
        private Material mat;
        private float fase;

        private void Start()
        {
            fase = Random.value * 10f;
            mat = Aditivo(TexturaHaz());
            mat.SetColor("_BaseColor", color);
            // tres planos: uno vertical, uno horizontal y uno inclinado, para que no se note de canto
            for (int i = 0; i < 3; i++)
            {
                var q = GameObject.CreatePrimitive(PrimitiveType.Quad);
                Destroy(q.GetComponent<Collider>());
                q.name = "Haz_" + i;
                q.transform.SetParent(transform, false);
                q.transform.localPosition = new Vector3(0f, 0f, largo / 2f);
                q.transform.localRotation = Quaternion.Euler(0f, -90f, 0f) * Quaternion.Euler(i * 60f, 0f, 0f);   // largo del plano a lo largo de +Z
                q.transform.localScale = new Vector3(largo, i == 0 ? alto : ancho, 1f);
                var r = q.GetComponent<Renderer>();
                r.sharedMaterial = mat;
                r.shadowCastingMode = ShadowCastingMode.Off;
                r.receiveShadows = false;
            }
            CrearMotas();
        }

        private void Update()
        {
            // el haz respira un poco, como si pasara polvo por delante de la grieta
            float k = 0.85f + 0.15f * Mathf.PerlinNoise(fase, Time.time * 0.3f);
            mat.SetColor("_BaseColor", new Color(color.r, color.g, color.b, color.a * k));
        }

        private void CrearMotas()
        {
            var go = new GameObject("Motas");
            go.transform.SetParent(transform, false);
            go.transform.localPosition = new Vector3(0f, 0f, largo * 0.45f);
            var ps = go.AddComponent<ParticleSystem>();
            ps.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);
            int n = Anuario.Juego.AjustesJuego.Actual.efectos < 2 ? motas / 2 : motas;
            var main = ps.main;
            main.loop = true; main.prewarm = true;
            main.startLifetime = new ParticleSystem.MinMaxCurve(6f, 10f);
            main.startSpeed = 0f;
            main.startSize = new ParticleSystem.MinMaxCurve(0.008f, 0.022f);
            main.startColor = new Color(0.75f, 0.85f, 1f, 0.8f);
            main.maxParticles = n;
            main.simulationSpace = ParticleSystemSimulationSpace.Local;
            var em = ps.emission; em.rateOverTime = n / 8f;
            var sh = ps.shape; sh.shapeType = ParticleSystemShapeType.Box; sh.scale = new Vector3(ancho * 0.7f, alto * 0.7f, largo * 0.8f);
            var ruido = ps.noise; ruido.enabled = true; ruido.strength = 0.04f; ruido.frequency = 0.3f; ruido.scrollSpeed = 0.1f;
            var col = ps.colorOverLifetime; col.enabled = true;
            var g = new Gradient();
            g.SetKeys(new[] { new GradientColorKey(Color.white, 0f), new GradientColorKey(Color.white, 1f) },
                      new[] { new GradientAlphaKey(0f, 0f), new GradientAlphaKey(1f, 0.3f), new GradientAlphaKey(1f, 0.7f), new GradientAlphaKey(0f, 1f) });
            col.color = g;
            var r = go.GetComponent<ParticleSystemRenderer>();
            r.sharedMaterial = Aditivo(TexturaMota());
            r.shadowCastingMode = ShadowCastingMode.Off;
            r.receiveShadows = false;
            ps.Play();
        }

        private static Texture2D TexturaHaz()
        {
            if (texHaz != null) return texHaz;
            const int n = 128;
            texHaz = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    float u = x / (n - 1f), v = y / (n - 1f);
                    // fuerte junto a la grieta (u = 0) y se apaga a lo largo; bordes suaves
                    float largoK = Mathf.Pow(1f - u, 1.6f) * Mathf.Clamp01(u * 12f);
                    float borde = Mathf.Sin(v * Mathf.PI); borde *= borde;
                    float vetas = 0.75f + 0.25f * Mathf.PerlinNoise(v * 9f, 0.5f);
                    texHaz.SetPixel(x, y, new Color(1, 1, 1, largoK * borde * vetas));
                }
            texHaz.Apply();
            return texHaz;
        }

        private static Texture2D TexturaMota()
        {
            if (texMota != null) return texMota;
            const int n = 16;
            texMota = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    float d = Vector2.Distance(new Vector2(x, y), new Vector2(7.5f, 7.5f)) / 8f;
                    texMota.SetPixel(x, y, new Color(1, 1, 1, Mathf.Clamp01(1f - d) * Mathf.Clamp01(1f - d)));
                }
            texMota.Apply();
            return texMota;
        }

        private static Material Aditivo(Texture tex)
        {
            var m = new Material(Shader.Find("Universal Render Pipeline/Particles/Unlit"));
            m.SetFloat("_Surface", 1f); m.SetFloat("_Blend", 2f);
            m.SetFloat("_SrcBlend", (float)BlendMode.SrcAlpha);
            m.SetFloat("_DstBlend", (float)BlendMode.One);
            m.SetFloat("_ZWrite", 0f);
            m.SetFloat("_Cull", 0f);                                     // se ve por las dos caras
            m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            m.renderQueue = (int)RenderQueue.Transparent;
            m.SetTexture("_BaseMap", tex);
            return m;
        }
    }
}
