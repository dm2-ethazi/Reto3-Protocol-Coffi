using Anuario.Juego;
using UnityEngine;
using UnityEngine.Rendering;
using Anuario.Interfaz;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Montón de escombros que tapa algo (el cofre de la capilla de Gryffindor) y que se rompe con el Rayo:
    /// el montón revienta en pedazos de roca con física (salen despedidos desde donde pega el rayo, rebotan por el
    /// suelo y al rato se hunden y desaparecen) y se levanta una nube de polvo. Si su casa ya tiene el emblema
    /// encontrado, empieza roto. El objeto se llama Escombros_Rompibles_&lt;Casa&gt;.
    /// </summary>
    public class Rompible : Interactuable
    {
        // al mirarlos dicen qué hacer (antes no decían nada y parecía que el cofre de debajo no se podía abrir)
        public override string Aviso => roto ? "" : Idioma.T("Los escombros tapan algo: rómpelos con el Rayo", "The rubble is covering something: break it with the Bolt");
        public override bool Disponible => !roto;
        /// <summary>Sigue entero y tapando lo que haya debajo (el cofre de Gryffindor).</summary>
        public bool Tapando => !roto && isActiveAndEnabled;
        public override void Interactuar(InteraccionJugador jugador) =>
            Progreso.Avisar(Anuario.Jugador.Entrada.UsandoMando ? Idioma.T($"Con las manos no se mueven: elige el Rayo ({Anuario.Jugador.Entrada.Boton("rb")}) y dispara ({Anuario.Jugador.Entrada.Boton("rt")})", $"You can't move it by hand: choose the Bolt ({Anuario.Jugador.Entrada.Boton("rb")}) and fire ({Anuario.Jugador.Entrada.Boton("rt")})") : Idioma.T("Con las manos no se mueven: elige el Rayo (1) y haz clic", "You can't move it by hand: choose the Bolt (1) and click"));

        [SerializeField, Tooltip("Pedazos de roca que salen al romperse")] private int pedazos = 16;
        [SerializeField, Tooltip("Segundos que quedan los pedazos en el suelo antes de hundirse")] private float vidaPedazos = 6f;
        private bool roto;

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            if (Progreso.TryCasa(name, out var c) && Progreso.Encontrado(c)) gameObject.SetActive(false);
        }

        /// <summary>Rompe el objeto con un golpe de frente.</summary>
        public void Romper() => Romper(transform.position + Vector3.up * 0.3f - transform.forward);

        /// <summary>Revienta el montón; los pedazos salen despedidos alejándose de <paramref name="impacto"/>.</summary>
        public void Romper(Vector3 impacto)
        {
            if (roto) return;
            roto = true;
            // caja del montón (de sus mallas) antes de esconderlo
            var caja = new Bounds(transform.position + Vector3.up * 0.4f, Vector3.one);
            bool hay = false;
            foreach (var r in GetComponentsInChildren<Renderer>())
            {
                if (!r.enabled) continue;
                if (!hay) { caja = r.bounds; hay = true; } else caja.Encapsulate(r.bounds);
            }
            foreach (var c in GetComponentsInChildren<Collider>()) c.enabled = false;
            foreach (var r in GetComponentsInChildren<Renderer>()) r.enabled = false;

            var mf = GetComponentInChildren<MeshFilter>(true);
            var mr = GetComponentInChildren<MeshRenderer>(true);
            Pedazos(caja, impacto, pedazos, vidaPedazos, mf != null ? mf.sharedMesh : null, mr != null ? mr.sharedMaterial : null);
            Polvo(caja);
            Progreso.Avisar(Idioma.T("Los escombros saltan en pedazos", "The rubble shatters into pieces"));
            gameObject.SetActive(false);
        }

        /// <summary>Revienta un montón de los derrumbes de la sala (Escombros) con los mismos pedazos y polvo.</summary>
        public static void Reventar(Bounds caja, Vector3 impacto, int cuantos, float vida = 6f)
        {
            Pedazos(caja, impacto, cuantos, vida, null, null);
            Polvo(caja);
        }

        /// <summary>Crea los pedazos y los lanza desde el impacto.</summary>
        private static void Pedazos(Bounds caja, Vector3 impacto, int pedazos, float vidaPedazos, Mesh mallaPropia, Material matPropio)
        {
            // las rocas de los derrumbes de la sala (Escombros.cs); si no hay, trozos de la malla del propio montón
            for (int i = 0; i < pedazos; i++)
            {
                if (!Anuario.Ambiente.Escombros.PiedraSuelta(out var malla, out var mat))
                {
                    if (mallaPropia == null || matPropio == null) return;
                    malla = mallaPropia; mat = matPropio;
                }
                if (malla == null) continue;
                float tam = Random.Range(0.16f, 0.42f);   // metros, de canto a canto
                var go = new GameObject("Pedazo_Escombros");
                go.transform.position = new Vector3(Random.Range(caja.min.x, caja.max.x) * 0.8f + caja.center.x * 0.2f,
                    Mathf.Lerp(caja.min.y, caja.max.y, Random.Range(0.3f, 0.9f)),
                    Random.Range(caja.min.z, caja.max.z) * 0.8f + caja.center.z * 0.2f);
                go.transform.rotation = Random.rotation;
                go.transform.localScale = Vector3.one * (tam / Mathf.Max(0.01f, malla.bounds.size.magnitude * 0.6f));
                go.AddComponent<MeshFilter>().sharedMesh = malla;
                var rend = go.AddComponent<MeshRenderer>(); rend.sharedMaterial = mat;
                go.AddComponent<BoxCollider>();   // caja: barata y vale para cualquier malla (las convexas piden mallas legibles)
                var rb = go.AddComponent<Rigidbody>();
                rb.mass = Mathf.Max(0.3f, tam * tam * tam * 60f);
                rb.interpolation = RigidbodyInterpolation.Interpolate;
                rb.collisionDetectionMode = CollisionDetectionMode.ContinuousDynamic;   // que no atraviesen el suelo al salir rápido
                // hacia fuera desde el impacto, hacia arriba y girando
                var fuera = go.transform.position - impacto; fuera.y = 0f;
                if (fuera.sqrMagnitude < 0.01f) fuera = Random.insideUnitSphere;
                fuera.y = 0f;
                rb.linearVelocity = fuera.normalized * Random.Range(1.5f, 4f) + Vector3.up * Random.Range(1.5f, 3.8f);
                rb.angularVelocity = Random.insideUnitSphere * 9f;
                go.AddComponent<Pedazo>().Iniciar(vidaPedazos + Random.Range(0f, 1.5f));
            }
        }

        private static Material matPolvo;
        private static Texture2D texPolvo;

        /// <summary>Nube de polvo marrón que se levanta y se aclara, y gravilla que cae.</summary>
        private static void Polvo(Bounds caja)
        {
            var go = new GameObject("Polvo_Escombros"); go.transform.position = new Vector3(caja.center.x, caja.min.y + 0.3f, caja.center.z);
            var ps = go.AddComponent<ParticleSystem>();
            ps.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);
            var main = ps.main; main.loop = false; main.duration = 0.5f; main.startLifetime = new ParticleSystem.MinMaxCurve(1.6f, 3.2f);
            main.startSpeed = new ParticleSystem.MinMaxCurve(0.4f, 1.6f); main.startSize = new ParticleSystem.MinMaxCurve(0.5f, 1.3f);
            main.startRotation = new ParticleSystem.MinMaxCurve(0f, Mathf.PI * 2f);
            main.gravityModifier = -0.02f; main.startColor = new Color(0.42f, 0.36f, 0.3f, 0.55f); main.stopAction = ParticleSystemStopAction.Destroy;
            main.maxParticles = 80;
            var em = ps.emission; em.rateOverTime = 0; em.SetBursts(new[] { new ParticleSystem.Burst(0f, 36) });
            var sh = ps.shape; sh.shapeType = ParticleSystemShapeType.Hemisphere; sh.radius = Mathf.Max(0.5f, caja.extents.x);
            var vel = ps.limitVelocityOverLifetime; vel.enabled = true; vel.limit = 0.6f; vel.dampen = 0.15f;
            var tam = ps.sizeOverLifetime; tam.enabled = true; tam.size = new ParticleSystem.MinMaxCurve(1f, AnimationCurve.EaseInOut(0f, 0.6f, 1f, 1.8f));
            var col = ps.colorOverLifetime; col.enabled = true;
            var g = new Gradient();
            g.SetKeys(new[] { new GradientColorKey(Color.white, 0f), new GradientColorKey(Color.white, 1f) },
                      new[] { new GradientAlphaKey(0f, 0f), new GradientAlphaKey(1f, 0.08f), new GradientAlphaKey(0.6f, 0.5f), new GradientAlphaKey(0f, 1f) });
            col.color = g;
            go.GetComponent<ParticleSystemRenderer>().sharedMaterial = MaterialPolvo();
            ps.Play();
        }

        /// <summary>Partículas transparentes (mezcla normal, no aditiva) con una mancha redonda y difusa.</summary>
        private static Material MaterialPolvo()
        {
            if (matPolvo != null) return matPolvo;
            matPolvo = Anuario.Ambiente.EfectosGuardados.Cargar<Material>("M_Rompible_Polvo");
            if (matPolvo != null) return matPolvo;
            var shader = Anuario.Ambiente.ShadersJuego.Particulas;
            if (shader == null) shader = Shader.Find("Sprites/Default");
            var m = new Material(shader);
            m.SetFloat("_Surface", 1f);
            m.SetFloat("_Blend", 0f);   // alfa
            m.SetOverrideTag("RenderType", "Transparent");
            m.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha);
            m.SetInt("_DstBlend", (int)BlendMode.OneMinusSrcAlpha);
            m.SetInt("_ZWrite", 0);
            m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            m.renderQueue = (int)RenderQueue.Transparent;
            if (texPolvo == null)
            {
                const int n = 64;
                texPolvo = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
                for (int y = 0; y < n; y++)
                    for (int x = 0; x < n; x++)
                    {
                        float dx = (x + 0.5f) / n * 2f - 1f, dy = (y + 0.5f) / n * 2f - 1f;
                        float a = Mathf.Clamp01(1f - Mathf.Sqrt(dx * dx + dy * dy));
                        // un poco de grumo para que no parezca un círculo perfecto
                        a *= 0.75f + 0.25f * Mathf.PerlinNoise(x * 0.15f, y * 0.15f);
                        texPolvo.SetPixel(x, y, new Color(1f, 1f, 1f, a * a));
                    }
                texPolvo.Apply();
            }
            m.SetTexture("_BaseMap", Anuario.Ambiente.EfectosGuardados.Asset(texPolvo, "T_Rompible_Polvo"));
            return matPolvo = Anuario.Ambiente.EfectosGuardados.Asset(m, "M_Rompible_Polvo");
        }

        /// <summary>Guarda el material del polvo como asset (menú Anuario > Guardar efectos en los prefabs).</summary>
        [Anuario.Ambiente.GuardarMateriales]
        private static void GuardarMateriales() { matPolvo = null; texPolvo = null; MaterialPolvo(); }
    }

    /// <summary>Pedazo de roca suelto: rueda con la física y, pasado un rato, se queda quieto, se hunde y desaparece.</summary>
    internal class Pedazo : MonoBehaviour
    {
        private float vida, t;
        private bool hundiendo;

        /// <summary>Fija los segundos que dura el pedazo.</summary>
        public void Iniciar(float segundos) => vida = segundos;

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            t += Time.deltaTime;
            if (!hundiendo && t >= vida)
            {
                hundiendo = true;
                var rb = GetComponent<Rigidbody>(); if (rb != null) rb.isKinematic = true;
                var c = GetComponent<Collider>(); if (c != null) c.enabled = false;
            }
            if (!hundiendo) return;
            transform.position += Vector3.down * 0.25f * Time.deltaTime;
            if (t >= vida + 1.6f) Destroy(gameObject);
        }
    }
}
