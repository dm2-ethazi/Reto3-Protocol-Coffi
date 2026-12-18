using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Ambiente lúgubre y mágico de la mazmorra: polvo con destellos que flota
    /// alrededor del jugador y un postprocesado propio (bloom para las llamas,
    /// viñeta y tono neutro oscuro). El polvo está guardado en la escena (hijo "PolvoMagico", menú Anuario > Guardar
    /// efectos en los prefabs) y se retoca en el inspector; si no está guardado, se crea al arrancar. El postprocesado
    /// se sigue creando al arrancar con los valores de abajo.
    /// </summary>
    public class AmbienteMagico : MonoBehaviour, IEfectoGuardable
    {
        [Header("Polvo mágico")]
        [Tooltip("Objeto alrededor del que flota el polvo. Vacío: la cámara principal")]
        [SerializeField] private Transform seguir;
        [Tooltip("Máximo de motas de polvo vivas a la vez. Cambiar esto, el volumen o el color pide volver a pasar Anuario > Guardar efectos en los prefabs")]
        [SerializeField] private int maxParticulas = 350;
        [Tooltip("Tamaño de la caja de polvo alrededor del jugador, en metros (x, y, z)")]
        [SerializeField] private Vector3 volumen = new Vector3(14f, 4f, 14f);
        [Tooltip("Color y transparencia de las motas de polvo")]
        [SerializeField] private Color colorPolvo = new Color(1f, 0.86f, 0.55f, 0.55f);

        [Header("Postprocesado")]
        [Tooltip("Exposición del postprocesado en pasos de EV (se le suma el brillo de los ajustes)")]
        [SerializeField] private float exposicion = 0.15f;
        [Tooltip("Intensidad del resplandor (bloom) de las llamas y las luces")]
        [SerializeField] private float bloom = 1.2f;
        [Tooltip("Intensidad del oscurecimiento de los bordes de la pantalla (0-1)")]
        [Range(0f, 1f)]
        [SerializeField] private float vineta = 0.42f;
        [Tooltip("Color con el que se tiñe toda la imagen (blanco: sin tinte)")]
        [SerializeField] private Color filtroColor = Color.white;

        private Transform polvo;
        private Bloom efectoBloom;
        private ColorAdjustments ajusteColor;
        private const string Contenedor = "PolvoMagico";

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            if (seguir == null && Camera.main != null) seguir = Camera.main.transform;
            var guardado = transform.Find(Contenedor);
            if (guardado != null) polvo = guardado;   // el polvo guardado en la escena
            else CrearPolvo();
            CrearPostprocesado();
            AlCambiarAjustes();
            Anuario.Juego.AjustesJuego.Cambiado += AlCambiarAjustes;
        }

        /// <summary>Libera lo creado y deja de escuchar eventos.</summary>
        private void OnDestroy() => Anuario.Juego.AjustesJuego.Cambiado -= AlCambiarAjustes;

        /// <summary>Brillo y bloom del menú de ajustes.</summary>
        private void AlCambiarAjustes()
        {
            var a = Anuario.Juego.AjustesJuego.Actual;
            if (efectoBloom != null) efectoBloom.active = a.bloom;
            if (ajusteColor != null) ajusteColor.postExposure.value = exposicion + a.brillo;
        }

        /// <summary>Se ajusta en cada fotograma, después de moverse lo demás.</summary>
        private void LateUpdate()
        {
            if (polvo != null && seguir != null) polvo.position = seguir.position;
        }

        /// <summary>Monta el polvo en el hijo "PolvoMagico" (menú Anuario > Guardar efectos en los prefabs).</summary>
        public void Guardar()
        {
            var viejo = transform.Find(Contenedor);
            if (viejo != null) DestroyImmediate(viejo.gameObject);
            CrearPolvo();
        }

        /// <summary>Crea el polvo que flota en la sala.</summary>
        private void CrearPolvo()
        {
            var go = new GameObject(Contenedor);
            go.transform.SetParent(transform, false);
            polvo = go.transform;

            var ps = go.AddComponent<ParticleSystem>();
            ps.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);

            var main = ps.main;
            main.loop = true;
            main.duration = 10f;
            main.startLifetime = new ParticleSystem.MinMaxCurve(6f, 10f);
            main.startSpeed = new ParticleSystem.MinMaxCurve(0.02f, 0.08f);
            main.startSize = new ParticleSystem.MinMaxCurve(0.015f, 0.04f);
            main.startColor = colorPolvo;
            main.maxParticles = maxParticulas;
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            main.prewarm = true;

            var emision = ps.emission;
            emision.rateOverTime = maxParticulas / 8f;

            var forma = ps.shape;
            forma.shapeType = ParticleSystemShapeType.Box;
            forma.scale = volumen;

            var ruido = ps.noise;
            ruido.enabled = true;
            ruido.strength = 0.15f;
            ruido.frequency = 0.3f;

            var alpha = ps.colorOverLifetime;
            alpha.enabled = true;
            var grad = new Gradient();
            grad.SetKeys(
                new[] { new GradientColorKey(Color.white, 0f), new GradientColorKey(Color.white, 1f) },
                new[] { new GradientAlphaKey(0f, 0f), new GradientAlphaKey(1f, 0.3f), new GradientAlphaKey(1f, 0.7f), new GradientAlphaKey(0f, 1f) });
            alpha.color = grad;

            var render = go.GetComponent<ParticleSystemRenderer>();
            var shader = Anuario.Ambiente.ShadersJuego.Particulas;
            if (shader != null)
            {
                var mat = new Material(shader);
                mat.SetFloat("_Surface", 1f);
                mat.SetFloat("_Blend", 2f); // aditivo: brillan en la oscuridad
                mat.SetOverrideTag("RenderType", "Transparent");
                mat.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha);
                mat.SetInt("_DstBlend", (int)BlendMode.One);
                mat.SetInt("_ZWrite", 0);
                mat.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
                mat.renderQueue = (int)RenderQueue.Transparent;
                mat.SetTexture("_BaseMap", EfectosGuardados.Asset(PuntoSuave(), "T_Ambiente_Polvo"));
                render.sharedMaterial = EfectosGuardados.Asset(mat, "M_Ambiente_Polvo");
            }
            render.shadowCastingMode = ShadowCastingMode.Off;
            render.receiveShadows = false;

            if (!EfectosGuardados.Guardando) ps.Play();   // guardado en la escena: arranca solo (Play On Awake)
        }

        // Textura redonda y difusa para que cada mota de polvo sea un punto de luz y no un cuadrado.
        /// <summary>Crea la textura redonda y difusa de las motas de polvo.</summary>
        private static Texture2D PuntoSuave()
        {
            const int n = 32;
            var tex = new Texture2D(n, n, TextureFormat.RGBA32, false);
            tex.wrapMode = TextureWrapMode.Clamp;
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    float dx = (x + 0.5f) / n * 2f - 1f, dy = (y + 0.5f) / n * 2f - 1f;
                    float a = Mathf.Clamp01(1f - Mathf.Sqrt(dx * dx + dy * dy));
                    tex.SetPixel(x, y, new Color(1f, 1f, 1f, a * a));
                }
            tex.Apply();
            return tex;
        }

        /// <summary>Crea los efectos de imagen de la cámara.</summary>
        private void CrearPostprocesado()
        {
            var go = new GameObject("Volumen_Ambiente");
            go.transform.SetParent(transform, false);
            var vol = go.AddComponent<Volume>();
            vol.isGlobal = true;
            vol.priority = 10f;
            var perfil = ScriptableObject.CreateInstance<VolumeProfile>();

            var b = efectoBloom = perfil.Add<Bloom>(true);
            b.intensity.value = bloom;
            b.threshold.value = 0.9f;
            b.scatter.value = 0.75f;
            b.tint.value = new Color(1f, 0.85f, 0.65f);

            var v = perfil.Add<Vignette>(true);
            v.intensity.value = vineta;
            v.smoothness.value = 0.45f;
            v.color.value = Color.black;

            var c = ajusteColor = perfil.Add<ColorAdjustments>(true);
            c.postExposure.value = exposicion;
            c.contrast.value = 12f;
            c.saturation.value = -5f;
            c.colorFilter.value = filtroColor;

            var t = perfil.Add<Tonemapping>(true);
            t.mode.value = TonemappingMode.Neutral;

            vol.sharedProfile = perfil;
        }
    }
}
