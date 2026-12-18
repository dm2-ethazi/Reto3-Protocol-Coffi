using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Efectos de un solo golpe para los momentos del juego (coger el anuario, liberar al elfo, la visión de la bola):
    /// chispas que salen de un punto y un destello de luz que se apaga solo. Todo se destruye al acabar.
    /// </summary>
    public static class Efectos
    {
        private static Texture2D suave;
        private static Material material;

        /// <summary>Chispas que saltan desde un punto y caen despacio (aditivas, sin sombras).</summary>
        public static void Chispas(Vector3 pos, Color color, int cuantas = 40, float velocidad = 1.6f, float vida = 1.4f, float tam = 0.05f)
        {
            var go = new GameObject("Chispas");
            go.transform.position = pos;
            var ps = go.AddComponent<ParticleSystem>();
            ps.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);
            var main = ps.main;
            main.loop = false; main.playOnAwake = false; main.duration = 0.2f;
            main.startLifetime = new ParticleSystem.MinMaxCurve(vida * 0.6f, vida);
            main.startSpeed = new ParticleSystem.MinMaxCurve(velocidad * 0.4f, velocidad);
            main.startSize = new ParticleSystem.MinMaxCurve(tam * 0.5f, tam);
            main.startColor = color;
            main.gravityModifier = 0.15f;
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            main.maxParticles = cuantas;
            var em = ps.emission; em.rateOverTime = 0f; em.SetBursts(new[] { new ParticleSystem.Burst(0f, (short)cuantas) });
            var sh = ps.shape; sh.shapeType = ParticleSystemShapeType.Sphere; sh.radius = 0.05f;
            var col = ps.colorOverLifetime; col.enabled = true;
            var g = new Gradient();
            g.SetKeys(new[] { new GradientColorKey(Color.white, 0f), new GradientColorKey(Color.white, 1f) },
                      new[] { new GradientAlphaKey(1f, 0f), new GradientAlphaKey(0.8f, 0.5f), new GradientAlphaKey(0f, 1f) });
            col.color = g;
            var r = go.GetComponent<ParticleSystemRenderer>();
            r.sharedMaterial = MaterialChispas();
            r.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
            ps.Play();
            Object.Destroy(go, vida + 0.5f);
        }

        /// <summary>Luz que se enciende de golpe y se apaga en <paramref name="dura"/> segundos.</summary>
        public static void Destello(Vector3 pos, Color color, float intensidad = 3f, float alcance = 4f, float dura = 0.4f)
        {
            var go = new GameObject("Destello");
            go.transform.position = pos;
            var l = go.AddComponent<Light>();
            l.type = LightType.Point; l.color = color; l.range = alcance; l.intensity = intensidad; l.shadows = LightShadows.None;
            go.AddComponent<Apagarse>().Iniciar(intensidad, dura);
        }

        /// <summary>Luz que se apaga poco a poco y desaparece.</summary>
        private class Apagarse : MonoBehaviour
        {
            private float i0, dura, t; private Light l;
            /// <summary>Fija la intensidad inicial y la duración.</summary>
            public void Iniciar(float intensidad, float d) { i0 = intensidad; dura = Mathf.Max(0.05f, d); l = GetComponent<Light>(); }
            /// <summary>Actualiza el estado en cada fotograma.</summary>
            private void Update()
            {
                t += Time.deltaTime;
                if (l != null) l.intensity = i0 * (1f - t / dura);
                if (t >= dura) Destroy(gameObject);
            }
        }

        /// <summary>Material aditivo de partículas (URP) con una mancha suave.</summary>
        public static Material MaterialChispas()
        {
            if (material != null) return material;
            material = EfectosGuardados.Cargar<Material>("M_Efecto_Chispas");
            if (material != null) return material;
            material = new Material(Anuario.Ambiente.ShadersJuego.Particulas);
            material.SetFloat("_Surface", 1f); material.SetFloat("_Blend", 2f);
            material.SetFloat("_SrcBlend", (float)UnityEngine.Rendering.BlendMode.SrcAlpha);
            material.SetFloat("_DstBlend", (float)UnityEngine.Rendering.BlendMode.One);
            material.SetFloat("_ZWrite", 0f);
            material.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            material.renderQueue = (int)UnityEngine.Rendering.RenderQueue.Transparent;
            material.SetTexture("_BaseMap", EfectosGuardados.Asset(Suave(), "T_Efecto_Suave"));
            return material = EfectosGuardados.Asset(material, "M_Efecto_Chispas");
        }

        /// <summary>Guarda el material de las chispas como asset (menú Anuario > Guardar efectos en los prefabs).</summary>
        [GuardarMateriales]
        private static void GuardarMateriales() { material = null; suave = null; MaterialChispas(); }

        /// <summary>Textura redonda y difuminada para partículas.</summary>
        public static Texture2D Suave()
        {
            if (suave != null) return suave;
            suave = new Texture2D(32, 32, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < 32; y++)
                for (int x = 0; x < 32; x++)
                {
                    float d = Vector2.Distance(new Vector2(x, y), new Vector2(15.5f, 15.5f)) / 16f;
                    float a = Mathf.Clamp01(1f - d); a *= a;
                    suave.SetPixel(x, y, new Color(1, 1, 1, a));
                }
            suave.Apply();
            return suave;
        }

        /// <summary>Material Lit de URP de un color liso (para piezas hechas con primitivas).</summary>
        public static Material Liso(Color color, float suavidad = 0.3f, float metal = 0f)
        {
            var sh = Anuario.Ambiente.ShadersJuego.Lit;
            var m = new Material(sh);
            m.SetColor("_BaseColor", color);
            m.SetFloat("_Smoothness", suavidad);
            m.SetFloat("_Metallic", metal);
            return m;
        }
    }
}
