using UnityEngine;
using UnityEngine.Rendering;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Fuego animado con partículas: llamas que suben y se mueven con ruido, chispas y un humo tenue.
    /// Para antorchas, braseros y la chimenea; las velas usan el shader Anuario/LlamaVela, que es mucho más barato.
    /// Las partículas están guardadas en el prefab (hijo "Fuego", menú Anuario > Guardar efectos en los prefabs) y se
    /// retocan en el inspector. Si no están guardadas, se crean al arrancar con los valores de abajo.
    /// </summary>
    public class FuegoParticulas : MonoBehaviour, IEfectoGuardable
    {
        [Header("Llama")]
        [Tooltip("Escala de las llamas y las chispas (1 = tamaño normal). Cambiarlo, o frío/chispas/humo, pide volver a pasar Anuario > Guardar efectos en los prefabs")]
        [SerializeField] private float tamano = 1f;
        [Tooltip("Fuego frío: llamas azuladas y sin crepitar")]
        [SerializeField] private bool frio = false;
        [Tooltip("Suelta chispas")]
        [SerializeField] private bool chispas = true;
        [Tooltip("Suelta un humo tenue")]
        [SerializeField] private bool humo = true;
        [Header("Sonido")]
        [Tooltip("Crepitar en bucle (3D). Vacío o fuego frío: sin sonido")]
        [SerializeField] private AudioClip sonido;

        private static Texture2D texLlama, texHumo;
        private static Material matAditivo, matHumo;
        private const string Contenedor = "Fuego";

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            if (transform.Find(Contenedor) == null) CrearEfecto();   // sin guardar en el prefab: se monta ahora
            if (sonido != null && !frio) CrearSonido();
            foreach (var ps in GetComponentsInChildren<ParticleSystem>()) bases.Add((ps, ps.emission.rateOverTimeMultiplier));
            AjustarCalidad(QualitySettings.GetQualityLevel());
            QualitySettings.activeQualityLevelChanged += AlCambiarCalidad;
            Anuario.Juego.AjustesJuego.Cambiado += AlCambiarAjustes;
        }

        private readonly System.Collections.Generic.List<(ParticleSystem ps, float tasa)> bases = new();

        /// <summary>Libera lo creado y deja de escuchar eventos.</summary>
        private void OnDestroy()
        {
            QualitySettings.activeQualityLevelChanged -= AlCambiarCalidad;
            Anuario.Juego.AjustesJuego.Cambiado -= AlCambiarAjustes;
        }

        /// <summary>Responde a un cambio de ajustes.</summary>
        private void AlCambiarAjustes() => AjustarCalidad(QualitySettings.GetQualityLevel());
        /// <summary>Adapta el resultado al nivel de calidad.</summary>
        private void AlCambiarCalidad(int anterior, int nuevo) => AjustarCalidad(nuevo);

        /// <summary>Con efectos medios o bajos (ajustes del juego) menos llamas y chispas, y sin humo.</summary>
        private void AjustarCalidad(int nivel)
        {
            int efectos = Anuario.Juego.AjustesJuego.Actual.efectos;
            foreach (var (ps, tasa) in bases)
            {
                float f = efectos >= 2 ? 1f : ps.name == "Humo" ? 0f : ps.name == "Chispas" ? (efectos == 1 ? 0.4f : 0.2f) : (efectos == 1 ? 0.6f : 0.4f);
                var em = ps.emission;
                em.rateOverTimeMultiplier = tasa * f;
            }
        }

        /// <summary>Crea el sonido del fuego.</summary>
        private void CrearSonido()
        {
            var a = gameObject.AddComponent<AudioSource>();
            a.clip = sonido;
            a.loop = true;
            a.spatialBlend = 1f;
            a.rolloffMode = AudioRolloffMode.Linear;
            a.minDistance = 0.6f * tamano;
            a.maxDistance = 5f + 5f * tamano;
            a.volume = Mathf.Clamp(0.25f * tamano, 0.12f, 0.6f);
            a.pitch = Random.Range(0.9f, 1.1f);                       // que dos fuegos no suenen igual
            a.time = Random.Range(0f, sonido.length);
            a.Play();
        }

        /// <summary>Monta las partículas en el hijo "Fuego" (menú Anuario > Guardar efectos en los prefabs).</summary>
        public void Guardar()
        {
            var viejo = transform.Find(Contenedor);
            if (viejo != null) DestroyImmediate(viejo.gameObject);
            texLlama = texHumo = null; matAditivo = matHumo = null;   // que se guarden como assets
            CrearEfecto();
        }

        /// <summary>Crea llamas, chispas y humo.</summary>
        private void CrearEfecto()
        {
            var c = new GameObject(Contenedor).transform;
            c.SetParent(transform, false);
            CrearLlamas(c);
            if (chispas) CrearChispas(c);
            if (humo) CrearHumo(c);
        }

        /// <summary>Sistema de partículas con los ajustes comunes.</summary>
        private static ParticleSystem Nuevo(Transform padre, string nombre, Material mat)
        {
            var go = new GameObject(nombre);
            go.transform.SetParent(padre, false);
            go.transform.localRotation = Quaternion.Euler(-90f, 0f, 0f);   // el cono emite hacia arriba
            var ps = go.AddComponent<ParticleSystem>();
            ps.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);
            var r = go.GetComponent<ParticleSystemRenderer>();
            r.sharedMaterial = mat;
            r.shadowCastingMode = ShadowCastingMode.Off;
            r.receiveShadows = false;
            return ps;
        }

        /// <summary>Crea las llamas.</summary>
        private void CrearLlamas(Transform c)
        {
            var ps = Nuevo(c, "Llamas", MaterialAditivo());
            var main = ps.main;
            main.loop = true;
            main.startLifetime = new ParticleSystem.MinMaxCurve(0.45f, 0.8f);
            main.startSpeed = new ParticleSystem.MinMaxCurve(0.25f * tamano, 0.6f * tamano);
            main.startSize = new ParticleSystem.MinMaxCurve(0.22f * tamano, 0.42f * tamano);
            main.startRotation = new ParticleSystem.MinMaxCurve(-0.35f, 0.35f);
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            main.maxParticles = Mathf.RoundToInt(70 * Mathf.Clamp(tamano, 0.5f, 2.5f));
            main.prewarm = true;

            var em = ps.emission;
            em.rateOverTime = 38f * Mathf.Clamp(tamano, 0.5f, 2.5f);

            var forma = ps.shape;
            forma.shapeType = ParticleSystemShapeType.Cone;
            forma.angle = 6f;
            forma.radius = 0.07f * tamano;

            var col = ps.colorOverLifetime;
            col.enabled = true;
            col.color = frio
                ? Gradiente(new Color(0.75f, 0.95f, 1f), new Color(0.35f, 0.65f, 1f), new Color(0.15f, 0.3f, 0.9f), 0.9f)
                : Gradiente(new Color(1f, 0.9f, 0.6f), new Color(1f, 0.55f, 0.15f), new Color(0.8f, 0.18f, 0.03f), 0.9f);

            var tam = ps.sizeOverLifetime;
            tam.enabled = true;
            tam.size = new ParticleSystem.MinMaxCurve(1f, new AnimationCurve(new Keyframe(0f, 0.55f), new Keyframe(0.25f, 1f), new Keyframe(1f, 0.15f)));

            var ruido = ps.noise;
            ruido.enabled = true;
            ruido.strength = 0.25f * tamano;
            ruido.frequency = 1.6f;
            ruido.scrollSpeed = 1.2f;

            var rot = ps.rotationOverLifetime;
            rot.enabled = true;
            rot.z = new ParticleSystem.MinMaxCurve(-1f, 1f);

            if (!EfectosGuardados.Guardando) ps.Play();   // guardado en el prefab: arranca solo (Play On Awake)
        }

        /// <summary>Crea las chispas.</summary>
        private void CrearChispas(Transform c)
        {
            var ps = Nuevo(c, "Chispas", MaterialAditivo());
            var main = ps.main;
            main.startLifetime = new ParticleSystem.MinMaxCurve(0.8f, 1.8f);
            main.startSpeed = new ParticleSystem.MinMaxCurve(0.5f * tamano, 1.2f * tamano);
            main.startSize = new ParticleSystem.MinMaxCurve(0.012f, 0.028f);
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            main.gravityModifier = -0.05f;
            main.maxParticles = 30;
            main.startColor = frio ? new Color(0.5f, 0.8f, 1f) : new Color(1f, 0.6f, 0.2f);

            var em = ps.emission;
            em.rateOverTime = 5f * Mathf.Clamp(tamano, 0.5f, 2.5f);

            var forma = ps.shape;
            forma.shapeType = ParticleSystemShapeType.Cone;
            forma.angle = 18f;
            forma.radius = 0.06f * tamano;

            var ruido = ps.noise;
            ruido.enabled = true;
            ruido.strength = 0.6f;
            ruido.frequency = 2.5f;

            var col = ps.colorOverLifetime;
            col.enabled = true;
            col.color = Gradiente(Color.white, Color.white, Color.white, 1f);

            if (!EfectosGuardados.Guardando) ps.Play();   // guardado en el prefab: arranca solo (Play On Awake)
        }

        /// <summary>Crea el humo.</summary>
        private void CrearHumo(Transform c)
        {
            var ps = Nuevo(c, "Humo", MaterialHumo());
            ps.transform.localPosition = new Vector3(0f, 0.35f * tamano, 0f);
            var main = ps.main;
            main.startLifetime = new ParticleSystem.MinMaxCurve(2.5f, 4f);
            main.startSpeed = new ParticleSystem.MinMaxCurve(0.25f, 0.45f);
            main.startSize = new ParticleSystem.MinMaxCurve(0.3f * tamano, 0.5f * tamano);
            main.startRotation = new ParticleSystem.MinMaxCurve(0f, 6.28f);
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            main.maxParticles = 20;
            main.startColor = new Color(0.12f, 0.11f, 0.1f, 0.22f);

            var em = ps.emission;
            em.rateOverTime = 3f * Mathf.Clamp(tamano, 0.5f, 2f);

            var forma = ps.shape;
            forma.shapeType = ParticleSystemShapeType.Cone;
            forma.angle = 10f;
            forma.radius = 0.05f * tamano;

            var tam = ps.sizeOverLifetime;
            tam.enabled = true;
            tam.size = new ParticleSystem.MinMaxCurve(1f, new AnimationCurve(new Keyframe(0f, 0.5f), new Keyframe(1f, 2.2f)));

            var col = ps.colorOverLifetime;
            col.enabled = true;
            var g = new Gradient();
            g.SetKeys(new[] { new GradientColorKey(Color.white, 0f), new GradientColorKey(Color.white, 1f) },
                      new[] { new GradientAlphaKey(0f, 0f), new GradientAlphaKey(1f, 0.25f), new GradientAlphaKey(0f, 1f) });
            col.color = g;

            var ruido = ps.noise;
            ruido.enabled = true;
            ruido.strength = 0.2f;
            ruido.frequency = 0.6f;

            if (!EfectosGuardados.Guardando) ps.Play();   // guardado en el prefab: arranca solo (Play On Awake)
        }

        /// <summary>Degradado de tres colores con la opacidad indicada.</summary>
        private static Gradient Gradiente(Color a, Color b, Color c, float alfa)
        {
            var g = new Gradient();
            g.SetKeys(new[] { new GradientColorKey(a, 0f), new GradientColorKey(b, 0.3f), new GradientColorKey(c, 0.75f), new GradientColorKey(c * 0.4f, 1f) },
                      new[] { new GradientAlphaKey(0f, 0f), new GradientAlphaKey(alfa, 0.12f), new GradientAlphaKey(alfa * 0.6f, 0.6f), new GradientAlphaKey(0f, 1f) });
            return g;
        }

        // Material aditivo compartido por todas las llamas (una sola instancia: se agrupan en el dibujado).
        /// <summary>Devuelve el material aditivo que comparten todas las llamas.</summary>
        private static Material MaterialAditivo()
        {
            if (matAditivo != null) return matAditivo;
            var m = MaterialParticulas(true);
            m.SetTexture("_BaseMap", EfectosGuardados.Asset(TexLlama(), "T_Fuego_Llama"));
            return matAditivo = EfectosGuardados.Asset(m, "M_Fuego_Llamas");
        }

        /// <summary>Material compartido del humo.</summary>
        private static Material MaterialHumo()
        {
            if (matHumo != null) return matHumo;
            var m = MaterialParticulas(false);
            m.SetTexture("_BaseMap", EfectosGuardados.Asset(TexHumo(), "T_Fuego_Humo"));
            return matHumo = EfectosGuardados.Asset(m, "M_Fuego_Humo");
        }

        /// <summary>Material de partículas, con mezcla aditiva o normal.</summary>
        private static Material MaterialParticulas(bool aditivo)
        {
            var shader = Anuario.Ambiente.ShadersJuego.Particulas;
            if (shader == null) { Debug.LogError("FuegoParticulas: no encuentro el shader 'Universal Render Pipeline/Particles/Unlit'"); return new Material(Shader.Find("Sprites/Default")); }
            var mat = new Material(shader);
            mat.SetFloat("_Surface", 1f);
            mat.SetFloat("_Blend", aditivo ? 2f : 0f);
            mat.SetOverrideTag("RenderType", "Transparent");
            mat.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha);
            mat.SetInt("_DstBlend", aditivo ? (int)BlendMode.One : (int)BlendMode.OneMinusSrcAlpha);
            mat.SetInt("_ZWrite", 0);
            mat.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            mat.renderQueue = (int)RenderQueue.Transparent;
            return mat;
        }

        // Lengua de fuego: mas ancha abajo, afilada arriba, bordes suaves.
        /// <summary>Devuelve la textura con forma de lengua de fuego.</summary>
        private static Texture2D TexLlama()
        {
            if (texLlama != null) return texLlama;
            const int n = 64;
            texLlama = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    float u = (x + 0.5f) / n * 2f - 1f, v = (y + 0.5f) / n;
                    float ancho = Mathf.Lerp(0.75f, 0.08f, Mathf.Pow(v, 0.8f));
                    float a = Mathf.Clamp01(1f - Mathf.Abs(u) / ancho) * Mathf.Clamp01(v * 5f) * Mathf.Clamp01((1f - v) * 1.4f);
                    texLlama.SetPixel(x, y, new Color(1f, 1f, 1f, a * a));
                }
            texLlama.Apply();
            return texLlama;
        }

        /// <summary>Textura del humo.</summary>
        private static Texture2D TexHumo()
        {
            if (texHumo != null) return texHumo;
            const int n = 64;
            texHumo = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    float dx = (x + 0.5f) / n * 2f - 1f, dy = (y + 0.5f) / n * 2f - 1f;
                    float r = Mathf.Sqrt(dx * dx + dy * dy);
                    float ruido = Mathf.PerlinNoise(x * 0.15f, y * 0.15f);
                    float a = Mathf.Clamp01(1f - r) * (0.6f + 0.4f * ruido);
                    texHumo.SetPixel(x, y, new Color(1f, 1f, 1f, a * a));
                }
            texHumo.Apply();
            return texHumo;
        }
    }
}
