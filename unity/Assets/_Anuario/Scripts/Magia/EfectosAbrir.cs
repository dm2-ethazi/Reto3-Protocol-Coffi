using UnityEngine;
using UnityEngine.Rendering;

namespace Anuario.Magia
{
    /// <summary>
    /// Efectos del hechizo Abrir: un rayo dorado continuo que serpentea desde la punta de la varita hasta la
    /// cerradura y un círculo de runas que gira y se enciende sobre el objeto. Se crea al lanzar y se destruye solo.
    /// Al llegar al pico (a mitad del efecto) llama a <see cref="alAbrir"/>.
    /// </summary>
    internal class RayoAbrir : MonoBehaviour
    {
        private const float Duracion = 0.9f, MomentoAbrir = 0.45f;
        private const int Puntos = 16;

        private Transform punta;
        private Vector3 destino, normal;
        private System.Action alAbrir;
        private LineRenderer linea, nucleo;
        private Transform circulo;
        private Material matCirculo;
        private Light luz;
        private Color color;
        private float t;

        private static Material matRayo;
        private static Texture2D texRunas;

        /// <summary>Lanza el rayo que abre y avisa al llegar.</summary>
        public static void Crear(Transform punta, Vector3 destino, Vector3 haciaJugador, Color color, System.Action alAbrir)
        {
            var go = new GameObject("Rayo_Abrir");
            go.transform.position = destino + haciaJugador.normalized * 0.3f;   // antes de colgarle hijos: si se mueve después, los arrastra
            var r = go.AddComponent<RayoAbrir>();
            r.color = color; r.punta = punta; r.destino = destino; r.normal = haciaJugador.normalized; r.alAbrir = alAbrir;
            r.linea = r.Linea("Rayo", color, 0.08f, 0.04f);
            r.nucleo = r.Linea("Nucleo", Color.Lerp(color, Color.white, 0.7f), 0.025f, 0.012f);

            // círculo de runas: un quad frente al objeto, mirando al jugador
            var c = GameObject.CreatePrimitive(PrimitiveType.Quad);
            Destroy(c.GetComponent<Collider>());
            c.name = "Circulo_Runas";
            c.transform.SetParent(go.transform, false);
            c.transform.position = destino + r.normal * 0.3f;   // por delante de la superficie: la colisión queda dentro del modelo
            c.transform.rotation = Quaternion.LookRotation(-r.normal);
            c.transform.localScale = Vector3.one * 0.05f;
            var mr = c.GetComponent<MeshRenderer>();
            mr.shadowCastingMode = ShadowCastingMode.Off; mr.receiveShadows = false;
            r.matCirculo = new Material(MatRayo()) { mainTexture = TexRunas() };
            r.matCirculo.SetTexture("_BaseMap", TexRunas());
            mr.sharedMaterial = r.matCirculo;
            r.circulo = c.transform;

            r.luz = go.AddComponent<Light>();
            r.luz.type = LightType.Point; r.luz.color = color; r.luz.range = 3.5f; r.luz.intensity = 0f; r.luz.shadows = LightShadows.None;
        }

        /// <summary>Crea una línea luminosa.</summary>
        private LineRenderer Linea(string nombre, Color color, float ancho0, float ancho1)
        {
            var go = new GameObject(nombre);
            go.transform.SetParent(transform, false);
            var l = go.AddComponent<LineRenderer>();
            l.positionCount = Puntos;
            l.useWorldSpace = true;
            l.sharedMaterial = MatRayo();
            l.startWidth = ancho0; l.endWidth = ancho1;
            l.startColor = color; l.endColor = color;
            l.numCapVertices = 2;
            l.shadowCastingMode = ShadowCastingMode.Off; l.receiveShadows = false;
            l.textureMode = LineTextureMode.Stretch;
            return l;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            t += Time.deltaTime;
            if (punta == null || t >= Duracion) { Destroy(gameObject); return; }
            // entra rápido, se mantiene y se apaga al final
            float fuerza = Mathf.Clamp01(t / 0.12f) * Mathf.Clamp01((Duracion - t) / 0.25f);

            Vector3 a = punta.position, b = destino;
            Vector3 eje = (b - a).normalized;
            Vector3 lado = Vector3.Cross(eje, Vector3.up).sqrMagnitude > 0.01f ? Vector3.Cross(eje, Vector3.up).normalized : Vector3.right;
            Vector3 arriba = Vector3.Cross(lado, eje);
            for (int i = 0; i < Puntos; i++)
            {
                float u = i / (float)(Puntos - 1);
                float env = Mathf.Sin(u * Mathf.PI);   // fijo en la varita y en el objeto, ondula en medio
                float fase = u * 9f - t * 14f;
                Vector3 p = Vector3.Lerp(a, b, u) + (lado * Mathf.Sin(fase) + arriba * Mathf.Cos(fase * 0.8f)) * 0.06f * env;
                linea.SetPosition(i, p);
                nucleo.SetPosition(i, Vector3.Lerp(a, b, u) + (p - Vector3.Lerp(a, b, u)) * 0.4f);
            }
            linea.widthMultiplier = nucleo.widthMultiplier = fuerza;

            // runas: crecen, giran y brillan con el pico
            float tam = Mathf.Lerp(0.05f, 0.75f, Mathf.SmoothStep(0f, 1f, Mathf.Clamp01(t / 0.35f)));
            circulo.localScale = Vector3.one * tam;
            circulo.Rotate(0f, 0f, Time.deltaTime * 120f, Space.Self);
            matCirculo.SetColor("_BaseColor", new Color(color.r * 1.4f, color.g * 1.2f, color.b, fuerza));   // dorado, algo más brillante que el rayo
            luz.intensity = 3f * fuerza * (1f + 0.3f * Mathf.Sin(t * 40f));

            if (alAbrir != null && t >= MomentoAbrir) { alAbrir(); alAbrir = null; }
        }

        /// <summary>Libera lo creado y deja de escuchar eventos.</summary>
        private void OnDestroy() { if (matCirculo != null) Destroy(matCirculo); }

        /// <summary>Material compartido del rayo.</summary>
        internal static Material MatRayo()
        {
            if (matRayo != null) return matRayo;
            matRayo = Anuario.Ambiente.EfectosGuardados.Cargar<Material>("M_Abrir_Rayo");
            if (matRayo != null) return matRayo;
            var shader = Anuario.Ambiente.ShadersJuego.Particulas;
            if (shader == null) { Debug.LogError("RayoAbrir: no encuentro el shader 'Universal Render Pipeline/Particles/Unlit'"); shader = Shader.Find("Sprites/Default"); }
            var m = new Material(shader);
            m.SetFloat("_Surface", 1f);
            m.SetFloat("_Blend", 2f);
            m.SetOverrideTag("RenderType", "Transparent");
            m.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha);
            m.SetInt("_DstBlend", (int)BlendMode.One);
            m.SetInt("_ZWrite", 0);
            m.SetInt("_Cull", (int)CullMode.Off);
            m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            m.renderQueue = (int)RenderQueue.Transparent;
            return matRayo = Anuario.Ambiente.EfectosGuardados.Asset(m, "M_Abrir_Rayo");
        }

        /// <summary>Guarda el material del rayo de Abrir como asset (menú Anuario > Guardar efectos en los prefabs).</summary>
        [Anuario.Ambiente.GuardarMateriales]
        private static void GuardarMateriales() { matRayo = null; MatRayo(); }

        /// <summary>Círculo mágico: dos anillos, marcas como runas entre ellos y una estrella de seis puntas dentro.</summary>
        internal static Texture2D TexRunas()
        {
            if (texRunas != null) return texRunas;
            const int n = 256;
            texRunas = new Texture2D(n, n, TextureFormat.RGBA32, true) { wrapMode = TextureWrapMode.Clamp };
            var rnd = new System.Random(11);
            var marcas = new float[48];
            for (int i = 0; i < marcas.Length; i++) marcas[i] = (float)rnd.NextDouble();
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    float dx = (x + 0.5f) / n * 2f - 1f, dy = (y + 0.5f) / n * 2f - 1f;
                    float r = Mathf.Sqrt(dx * dx + dy * dy), ang = Mathf.Atan2(dy, dx);
                    float a = 0f;
                    a += Banda(r, 0.94f, 0.018f) + Banda(r, 0.72f, 0.014f) + 0.6f * Banda(r, 0.36f, 0.01f);
                    // runas: trazos cortos entre los dos anillos, distintos en cada sector
                    float s = (ang / (Mathf.PI * 2f) + 0.5f) * marcas.Length;
                    int idx = Mathf.Clamp((int)s, 0, marcas.Length - 1);
                    float fs = s - idx, m = marcas[idx];
                    if (r > 0.76f && r < 0.9f)
                    {
                        float rr = (r - 0.76f) / 0.14f;
                        bool trazo = Mathf.Abs(fs - 0.5f) < 0.07f && rr > 0.15f && rr < 0.85f;                 // palo vertical
                        trazo |= m > 0.4f && Mathf.Abs(rr - m) < 0.08f && fs > 0.2f && fs < 0.8f;              // travesaño
                        trazo |= m > 0.7f && Mathf.Abs((fs - 0.5f) - (rr - 0.5f) * 0.6f) < 0.06f;              // diagonal
                        if (trazo) a += 0.9f;
                    }
                    // estrella de seis puntas: dos triángulos
                    if (r < 0.7f)
                        for (int tri = 0; tri < 2; tri++)
                            for (int lado = 0; lado < 3; lado++)
                            {
                                float an = tri * Mathf.PI / 3f + lado * Mathf.PI * 2f / 3f + Mathf.PI / 2f;
                                float d = dx * Mathf.Cos(an) + dy * Mathf.Sin(an);
                                a += 0.7f * Banda(d, -0.35f, 0.01f) * (r < 0.7f ? 1f : 0f);
                            }
                    a += 0.25f * Mathf.Clamp01(1f - r) * Mathf.Clamp01(1f - r);   // halo suave
                    texRunas.SetPixel(x, y, new Color(1f, 1f, 1f, Mathf.Clamp01(a)));
                }
            texRunas.Apply();
            return texRunas;
        }

        /// <summary>Intensidad según la distancia al centro de la banda.</summary>
        private static float Banda(float v, float centro, float ancho) => Mathf.Clamp01(1f - Mathf.Abs(v - centro) / ancho);
    }

    /// <summary>
    /// Con el hechizo Abrir elegido, lo que se puede abrir y está en la mira se marca con un brillo dorado
    /// que late (luz puntual y un aro de chispas alrededor). Lo maneja <see cref="Hechizos"/>.
    /// </summary>
    internal class ResaltadoAbrir : MonoBehaviour
    {
        private Light luz;
        private ParticleSystem aro;
        private Transform blanco;

        /// <summary>Crea el resaltado del color indicado.</summary>
        public static ResaltadoAbrir Crear(Color color)
        {
            var go = new GameObject("Resaltado_Abrir");
            var r = go.AddComponent<ResaltadoAbrir>();
            r.luz = go.AddComponent<Light>();
            r.luz.type = LightType.Point; r.luz.color = color; r.luz.range = 2.2f; r.luz.shadows = LightShadows.None;
            r.aro = Hechizos.Particulas(go.transform, color);
            var main = r.aro.main;
            main.loop = true; main.startLifetime = 0.8f; main.startSpeed = 0.05f;
            main.startSize = new ParticleSystem.MinMaxCurve(0.015f, 0.035f); main.maxParticles = 60;
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            var em = r.aro.emission; em.rateOverTime = 35f;
            var forma = r.aro.shape; forma.shapeType = ParticleSystemShapeType.Circle; forma.radius = 0.5f; forma.radiusThickness = 0.1f;
            go.SetActive(false);
            return r;
        }

        /// <summary>Marca el objeto (null = ninguno). La luz queda un poco hacia el jugador para que se vea la cara visible.</summary>
        public void Marcar(Transform objeto, Vector3 haciaJugador)
        {
            if (objeto == null) { if (gameObject.activeSelf) gameObject.SetActive(false); blanco = null; return; }
            if (objeto != blanco)
            {
                blanco = objeto;
                var b = new Bounds(objeto.position, Vector3.zero);
                foreach (var rd in objeto.GetComponentsInChildren<Renderer>()) if (!(rd is ParticleSystemRenderer)) b.Encapsulate(rd.bounds);
                transform.position = b.center + haciaJugador.normalized * Mathf.Min(b.extents.magnitude, 1.2f);
                transform.rotation = Quaternion.LookRotation(Vector3.up);   // el aro de chispas queda horizontal, rodeando el objeto
                var forma = aro.shape; forma.radius = Mathf.Clamp(Mathf.Max(b.extents.x, b.extents.z), 0.3f, 1.6f);
                aro.transform.position = new Vector3(b.center.x, b.min.y + 0.05f, b.center.z);
                if (!gameObject.activeSelf) { gameObject.SetActive(true); aro.Play(); }
            }
            luz.intensity = 1.2f + 0.8f * Mathf.Sin(Time.time * 5f);
        }
    }
}
