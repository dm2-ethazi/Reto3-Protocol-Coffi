using Anuario.Interaccion;
using Anuario.Interfaz;
using Anuario.Jugador;
using UnityEngine;
using UnityEngine.InputSystem;
using UnityEngine.Rendering;

namespace Anuario.Magia
{
    /// <summary>
    /// Hechizos de la varita. Clic izquierdo lanza el elegido; 1, 2, 3 o la rueda del ratón cambian de hechizo.
    /// La E sigue siendo para interactuar (InteraccionJugador).
    ///  - Rayo: un destello que vuela hasta lo que miras y estalla en chispas con un fogonazo de luz.
    ///  - Lumos: enciende o apaga una luz en la punta de la varita.
    ///  - Abrir: abre o cierra a distancia la reja o el cofre que miras.
    /// Todo (partículas, luces, materiales) se crea en tiempo de ejecución, sin assets extra.
    /// </summary>
    [DefaultExecutionOrder(-60)]   // antes que ControladorPrimeraPersona: el clic que recaptura el cursor no lanza
    [RequireComponent(typeof(BrazoVarita))]
    public class Hechizos : MonoBehaviour
    {
        /// <summary>Hechizos disponibles.</summary>
        private enum Tipo { Rayo, Lumos, Abrir }
        private static string[] Nombres => new[] { Idioma.T("Rayo", "Bolt"), "Lumos", Idioma.T("Abrir", "Unlock") };

        [Header("Ajustes")]
        [Tooltip("Segundos de espera entre un hechizo y el siguiente")]
        [SerializeField] private float espera = 0.45f;
        [Tooltip("Distancia máxima a la que funciona Abrir, en metros")]
        [SerializeField] private float alcanceAbrir = 12f;
        [Tooltip("Velocidad del Rayo, en m/s")]
        [SerializeField] private float velocidadRayo = 24f;

        [Header("Sonidos")]
        [Tooltip("Sonido al lanzar el Rayo")]
        [SerializeField] private AudioClip sonidoRayo;
        [Tooltip("Sonido del impacto del Rayo")]
        [SerializeField] private AudioClip sonidoImpacto;
        [Tooltip("Sonido al encender Lumos")]
        [SerializeField] private AudioClip sonidoLumos;
        [Tooltip("Sonido al apagar Lumos")]
        [SerializeField] private AudioClip sonidoApagar;
        [Tooltip("Sonido al lanzar Abrir")]
        [SerializeField] private AudioClip sonidoAbrir;
        [Tooltip("Sonido al cambiar de hechizo")]
        [SerializeField] private AudioClip sonidoCambio;

        private static readonly Color ColorRayo = new Color(0.55f, 0.75f, 1f);
        private static readonly Color ColorLumos = new Color(1f, 0.93f, 0.78f);
        private static readonly Color ColorAbrir = new Color(1f, 0.78f, 0.35f);

        private ControladorPrimeraPersona control;
        private InteraccionJugador interaccion;
        private BrazoVarita brazo;
        private Transform camara;
        private AudioSource fuente;
        private Light luzLumos;
        private const float IntensidadLumos = 5f;
        private readonly RaycastHit[] golpeLumos = new RaycastHit[1];
        private static Hechizos instancia;
        /// <summary>Lumos encendido: la tinta invisible y la runa del sarcófago solo se ven con él.</summary>
        public static bool LumosActivo => instancia != null && instancia.luzLumos != null && instancia.luzLumos.enabled;
        public static Vector3 PosicionVarita => instancia != null ? instancia.camara.position : Vector3.zero;
        private ParticleSystem brilloLumos;
        private ResaltadoAbrir resaltado;
        private Interactuable apuntado;
        private Tipo actual;
        private float listo, avisoHasta;
        private string aviso;
        private GUIStyle estilo;
        private static Material matChispa;
        private static Texture2D texChispa;

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            control = GetComponent<ControladorPrimeraPersona>();
            interaccion = GetComponent<InteraccionJugador>();
            brazo = GetComponent<BrazoVarita>();
            fuente = gameObject.AddComponent<AudioSource>();
            fuente.playOnAwake = false;
            fuente.spatialBlend = 0f;   // suena "en la mano"
            fuente.volume = 0.7f;
        }

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            instancia = this;
            camara = Camera.main != null ? Camera.main.transform : GetComponentInChildren<Camera>()?.transform;
            if (camara == null || brazo.Punta == null) { Debug.LogError($"Hechizos en '{name}': falta la cámara o la punta de la varita (BrazoVarita)."); enabled = false; return; }

            // Lumos: luz y brillo en la punta, apagados al empezar
            luzLumos = new GameObject("Luz_Lumos").AddComponent<Light>();
            luzLumos.transform.SetParent(brazo.Punta, false);
            luzLumos.type = LightType.Point;
            luzLumos.color = ColorLumos;
            luzLumos.range = 14f;        // alumbra media sala: es la linterna del jugador en las zonas oscuras
            luzLumos.intensity = IntensidadLumos;
            luzLumos.shadows = LightShadows.None;
            luzLumos.enabled = false;
            brilloLumos = Brillo(brazo.Punta, ColorLumos, 0.16f, 40f);
            resaltado = ResaltadoAbrir.Crear(ColorAbrir);
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            // la luz de Lumos va un poco por delante de la punta: pegada a ella deslumbraría la mano
            if (luzLumos.enabled)
            {
                luzLumos.transform.position = brazo.Punta.position + camara.forward * 0.3f;
                luzLumos.intensity = Mathf.MoveTowards(luzLumos.intensity, IntensidadLumos * FactorLumos(), Time.deltaTime * IntensidadLumos * 3f);
            }

            if (control.Bloqueado || Cursor.lockState != CursorLockMode.Locked) { apuntado = null; resaltado.Marcar(null, Vector3.zero); return; }

            // teclado (1 2 3, rueda) o mando (RB / LB): Anuario.Jugador.Entrada
            int directo = Anuario.Jugador.Entrada.HechizoDirecto();
            if (directo >= 0) Elegir((Tipo)directo);
            int cambio = Anuario.Jugador.Entrada.CambiarHechizo();
            if (cambio != 0) Elegir((Tipo)(((int)actual + 3 + cambio) % 3));

            // con Abrir elegido, lo que se puede abrir y está en la mira brilla
            apuntado = actual == Tipo.Abrir ? BlancoAbrir(out _) : null;
            resaltado.Marcar(apuntado != null ? apuntado.transform : null, -camara.forward);

            // mando: cada hechizo tiene su botón y se lanza al pulsarlo (sin pasar por el elegido)
            int mando = Anuario.Jugador.Entrada.HechizoMando();
            if (mando >= 0) Elegir((Tipo)mando);

            if ((mando >= 0 || Anuario.Jugador.Entrada.Lanzar(true)) && Time.time >= listo)
            {
                listo = Time.time + espera;
                brazo.Lanzar();
                switch (actual)
                {
                    case Tipo.Rayo: LanzarRayo(); break;
                    case Tipo.Lumos: AlternarLumos(); break;
                    case Tipo.Abrir: LanzarAbrir(); break;
                }
            }
        }

        /// <summary>Elige el hechizo activo.</summary>
        private void Elegir(Tipo t)
        {
            if (t == actual) return;
            actual = t;
            Sonar(sonidoCambio, 0.5f);
        }

        /// <summary>Reproduce un sonido con una ligera variación de tono.</summary>
        private void Sonar(AudioClip clip, float volumen = 1f)
        {
            if (clip == null) return;
            fuente.pitch = Random.Range(0.95f, 1.05f);
            fuente.PlayOneShot(clip, volumen);
        }

        /// <summary>Punto al que apunta la mira (centro de la pantalla).</summary>
        private Vector3 Objetivo(float alcance, out RaycastHit golpe, out bool hay)
        {
            hay = Physics.Raycast(camara.position, camara.forward, out golpe, alcance, ~0, QueryTriggerInteraction.Ignore);
            return hay ? golpe.point : camara.position + camara.forward * alcance;
        }

        // ---------- Rayo
        /// <summary>Lanza el hechizo Rayo hacia el punto de mira.</summary>
        private void LanzarRayo()
        {
            Sonar(sonidoRayo);
            Vector3 destino = Objetivo(60f, out _, out _);
            // ayuda a apuntar: si la mira está casi sobre una llave alada, el rayo va a donde estará al llegar
            float mejor = 5f;
            foreach (var llave in Anuario.Juego.LlaveAlada.Activas)
            {
                if (!llave.Derribable) continue;
                var hacia = llave.transform.position - camara.position;
                float ang = Vector3.Angle(camara.forward, hacia);
                if (ang > mejor || hacia.magnitude > 30f) continue;
                mejor = ang; destino = llave.transform.position + llave.Velocidad * (hacia.magnitude / velocidadRayo);
            }
            Proyectil.Crear(brazo.Punta.position, destino, velocidadRayo, ColorRayo, transform, p => { Estallido(p, ColorRayo, true); Golpear(p); });
        }

        /// <summary>El rayo rompe lo que es rompible (escombros del cofre, montones de cascotes y los derrumbes de las salas) y el
        /// sello del sarcófago, y derriba las llaves aladas.</summary>
        private static void Golpear(Vector3 p)
        {
            Anuario.Ambiente.Escombros.RomperEn(p);   // montones de los derrumbes de las salas
            foreach (var c in Physics.OverlapSphere(p, 0.9f, ~0, QueryTriggerInteraction.Collide))
            {
                var r = c.GetComponentInParent<Rompible>(); if (r != null) r.Romper(p);
                var k = c.GetComponentInParent<CascotesRompibles>(); if (k != null) k.Romper(p);
                var s = c.GetComponentInParent<Sello>(); if (s != null) s.Rayo();
                var l = c.GetComponentInParent<Anuario.Juego.LlaveAlada>(); if (l != null) l.Derribar();
            }
        }

        // ---------- Lumos
        /// <summary>
        /// Cuánto alumbra Lumos ahora (0..1): de cerca baja para no deslumbrar lo que se mira (un retrato, el libro, un
        /// cofre) y, mientras la cámara está acercada a un objeto, se queda en una luz suave.
        /// </summary>
        private float FactorLumos()
        {
            float f = 1f;
            int n = Physics.RaycastNonAlloc(camara.position, camara.forward, golpeLumos, 3f, ~0, QueryTriggerInteraction.Ignore);
            if (n > 0) f = Mathf.Lerp(0.15f, 1f, Mathf.InverseLerp(0.4f, 3f, golpeLumos[0].distance));
            if (control.Bloqueado) f = Mathf.Min(f, 0.15f);
            return f;
        }

        /// <summary>Enciende o apaga la luz de la varita.</summary>
        private void AlternarLumos()
        {
            luzLumos.enabled = !luzLumos.enabled;
            if (luzLumos.enabled) { brilloLumos.Play(); Sonar(sonidoLumos); }
            else { brilloLumos.Stop(); Sonar(sonidoApagar); }
        }

        // ---------- Abrir
        /// <summary>Reja o cofre que se puede abrir o cerrar ahora y está en la mira (o null).</summary>
        private Interactuable BlancoAbrir(out Vector3 punto)
        {
            punto = Objetivo(alcanceAbrir, out var golpe, out bool hay);
            if (!hay) return null;
            var it = golpe.collider.GetComponentInParent<Interactuable>();
            return (it is Reja || it is Cofre || it is Sello || it is Anuario.Juego.LlaveEnCofre) && it.Disponible ? it : null;
        }

        /// <summary>Lanza el hechizo que abre cerraduras.</summary>
        private void LanzarAbrir()
        {
            var blanco = BlancoAbrir(out var punto);
            Sonar(sonidoAbrir);
            if (blanco == null)
            {
                // nada que abrir: se deshace en chispas a poca distancia
                Estallido(brazo.Punta.position + camara.forward * 0.4f, ColorAbrir, false);
                Avisar(Idioma.T("Nada que abrir ahí", "Nothing to unlock there"));
                return;
            }
            // rayo dorado continuo hasta la cerradura y círculo de runas; a mitad del efecto se abre
            RayoAbrir.Crear(brazo.Punta, punto, -camara.forward, ColorAbrir, () =>
            {
                Estallido(punto, ColorAbrir, false);
                if (blanco == null || !blanco.Disponible || interaccion == null) return;
                if (blanco is Cofre c) c.AbrirConMagia(interaccion);
                else if (blanco is Sello s) s.Abrir();
                else blanco.Interactuar(interaccion);
            });
        }

        /// <summary>Muestra un aviso breve.</summary>
        private void Avisar(string texto) { aviso = texto; avisoHasta = Time.time + 1.2f; }

        // ---------- efectos
        /// <summary>Crea el estallido donde impacta el hechizo.</summary>
        private void Estallido(Vector3 p, Color color, bool fuerte)
        {
            var go = new GameObject("Estallido_Hechizo");
            go.transform.position = p;
            var ps = Particulas(go.transform, color);
            var main = ps.main;
            main.loop = false;
            main.duration = 0.2f;
            main.startLifetime = new ParticleSystem.MinMaxCurve(0.25f, 0.7f);
            main.startSpeed = new ParticleSystem.MinMaxCurve(1f, fuerte ? 4.5f : 2.5f);
            main.startSize = new ParticleSystem.MinMaxCurve(0.02f, 0.06f);
            main.gravityModifier = 0.4f;
            var em = ps.emission;
            em.rateOverTime = 0f;
            em.SetBursts(new[] { new ParticleSystem.Burst(0f, (short)(fuerte ? 40 : 24)) });
            var forma = ps.shape;
            forma.shapeType = ParticleSystemShapeType.Sphere;
            forma.radius = 0.05f;
            ps.Play();

            var luz = go.AddComponent<Light>();
            luz.type = LightType.Point;
            luz.color = color;
            luz.range = fuerte ? 5f : 3f;
            luz.shadows = LightShadows.None;
            go.AddComponent<Desvanecer>().Iniciar(luz, fuerte ? 4f : 2.5f, 0.45f, 1.2f);
            if (fuerte && sonidoImpacto != null) AudioSource.PlayClipAtPoint(sonidoImpacto, p, 0.8f);
        }

        /// <summary>Sistema de partículas aditivo (chispas redondas) hijo de t, parado y listo para configurar.</summary>
        internal static ParticleSystem Particulas(Transform t, Color color)
        {
            var go = new GameObject("Particulas");
            go.transform.SetParent(t, false);
            var ps = go.AddComponent<ParticleSystem>();
            ps.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);
            var r = go.GetComponent<ParticleSystemRenderer>();
            r.sharedMaterial = MatChispa();
            r.shadowCastingMode = ShadowCastingMode.Off;
            r.receiveShadows = false;
            var main = ps.main;
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            main.startColor = color;
            main.playOnAwake = false;
            var col = ps.colorOverLifetime;
            col.enabled = true;
            var g = new Gradient();
            g.SetKeys(new[] { new GradientColorKey(Color.white, 0f), new GradientColorKey(color, 0.3f), new GradientColorKey(color, 1f) },
                      new[] { new GradientAlphaKey(1f, 0f), new GradientAlphaKey(0.8f, 0.5f), new GradientAlphaKey(0f, 1f) });
            col.color = g;
            return ps;
        }

        /// <summary>Halo que se queda en la punta (Lumos) o acompaña al proyectil.</summary>
        internal static ParticleSystem Brillo(Transform t, Color color, float tamano, float tasa)
        {
            var ps = Particulas(t, color);
            var main = ps.main;
            main.loop = true;
            main.startLifetime = 0.35f;
            main.startSpeed = 0f;
            main.startSize = new ParticleSystem.MinMaxCurve(tamano * 0.7f, tamano);
            main.simulationSpace = ParticleSystemSimulationSpace.Local;
            main.maxParticles = 40;
            var em = ps.emission;
            em.rateOverTime = tasa;
            var forma = ps.shape;
            forma.shapeType = ParticleSystemShapeType.Sphere;
            forma.radius = 0.01f;
            return ps;
        }

        /// <summary>Material compartido de las chispas.</summary>
        private static Material MatChispa()
        {
            if (matChispa != null) return matChispa;
            matChispa = Anuario.Ambiente.EfectosGuardados.Cargar<Material>("M_Hechizo_Chispa");
            if (matChispa != null) return matChispa;
            var shader = Anuario.Ambiente.ShadersJuego.Particulas;
            if (shader == null) { Debug.LogError("Hechizos: no encuentro el shader 'Universal Render Pipeline/Particles/Unlit'"); shader = Shader.Find("Sprites/Default"); }
            var m = new Material(shader);
            m.SetFloat("_Surface", 1f);
            m.SetFloat("_Blend", 2f);   // aditivo
            m.SetOverrideTag("RenderType", "Transparent");
            m.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha);
            m.SetInt("_DstBlend", (int)BlendMode.One);
            m.SetInt("_ZWrite", 0);
            m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            m.renderQueue = (int)RenderQueue.Transparent;
            m.SetTexture("_BaseMap", Anuario.Ambiente.EfectosGuardados.Asset(TexChispa(), "T_Hechizo_Chispa"));
            return matChispa = Anuario.Ambiente.EfectosGuardados.Asset(m, "M_Hechizo_Chispa");
        }

        /// <summary>Guarda el material de las chispas de los hechizos como asset (menú Anuario > Guardar efectos en los prefabs).</summary>
        [Anuario.Ambiente.GuardarMateriales]
        private static void GuardarMateriales() { matChispa = null; texChispa = null; MatChispa(); }

        // punto de luz redondo con el centro casi blanco
        /// <summary>Devuelve la textura redonda de las chispas.</summary>
        private static Texture2D TexChispa()
        {
            if (texChispa != null) return texChispa;
            const int n = 32;
            texChispa = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    float dx = (x + 0.5f) / n * 2f - 1f, dy = (y + 0.5f) / n * 2f - 1f;
                    float a = Mathf.Clamp01(1f - Mathf.Sqrt(dx * dx + dy * dy));
                    texChispa.SetPixel(x, y, new Color(1f, 1f, 1f, a * a * a));
                }
            texChispa.Apply();
            return texChispa;
        }

        // ---------- interfaz: hechizo elegido abajo a la izquierda y un punto de mira
        /// <summary>Dibuja el hechizo elegido y el punto de mira.</summary>
        private void OnGUI()
        {
            if (!enabled || control.Bloqueado) return;
            Anuario.Interfaz.EstiloUI.Empezar();
            float h = Screen.height;
            estilo ??= new GUIStyle(GUI.skin.label) { font = Anuario.Interfaz.EstiloUI.Cinzel, fontSize = Mathf.Max(18, Mathf.RoundToInt(h * 0.022f)), alignment = TextAnchor.MiddleLeft };

            float y = h * 0.87f, x = h * 0.035f;
            Anuario.Interfaz.EstiloUI.Panel(new Rect(x - h * 0.014f, y - h * 0.012f, h * 0.2f, Nombres.Length * h * 0.03f + h * 0.024f));
            for (int i = 0; i < Nombres.Length; i++)
            {
                bool sel = i == (int)actual;
                // con mando, el botón de cada hechizo en vez de 1 2 3
                string tecla = Anuario.Jugador.Entrada.UsandoMando ? Anuario.Jugador.Entrada.Boton(i == 0 ? "rt" : i == 1 ? "norte" : "lt") : (i + 1).ToString();
                string txt = $"{tecla}  {Nombres[i]}" + (i == (int)Tipo.Lumos && luzLumos != null && luzLumos.enabled ? " *" : "");
                var c = sel ? Anuario.Interfaz.EstiloUI.OroClaro : new Color(0.85f, 0.82f, 0.75f, 0.6f);
                Etiqueta(new Rect(x, y, h * 0.3f, h * 0.035f), (sel ? "> " : "   ") + txt, c);
                y += h * 0.03f;
            }
            if (Time.time < avisoHasta) Etiqueta(new Rect(x, h * 0.86f, h * 0.5f, h * 0.035f), aviso, new Color(0.95f, 0.75f, 0.6f));
            else if (apuntado != null) Etiqueta(new Rect(x, h * 0.86f, h * 0.5f, h * 0.035f), apuntado is Cofre c && c.Abierto || apuntado is Reja rj && rj.Abierta ? Idioma.T($"{TeclaAbrir} - Cerrar con magia", $"{TeclaAbrir} - Lock with magic") : Idioma.T($"{TeclaAbrir} - Abrir con magia", $"{TeclaAbrir} - Unlock with magic"), new Color(1f, 0.85f, 0.5f));

            // punto de mira
            float r = Mathf.Max(2f, h * 0.0025f);
            var prev = GUI.color;
            GUI.color = new Color(1f, 0.95f, 0.85f, 0.6f);
            GUI.DrawTexture(new Rect(Screen.width * 0.5f - r, h * 0.5f - r, r * 2f, r * 2f), Texture2D.whiteTexture);
            GUI.color = prev;
        }

        private static string TeclaAbrir => Anuario.Jugador.Entrada.UsandoMando ? Anuario.Jugador.Entrada.Boton("lt") : Idioma.T("Clic", "Click");

        /// <summary>Dibuja un texto con sombra.</summary>
        private void Etiqueta(Rect zona, string texto, Color color)
        {
            estilo.normal.textColor = new Color(0f, 0f, 0f, 0.8f);
            GUI.Label(new Rect(zona.x + 2, zona.y + 2, zona.width, zona.height), texto, estilo);
            estilo.normal.textColor = color;
            GUI.Label(zona, texto, estilo);
        }
    }

    /// <summary>Bola de luz con estela que vuela en línea recta hasta chocar o llegar al blanco.</summary>
    internal class Proyectil : MonoBehaviour
    {
        private Vector3 direccion;
        private float velocidad, vida = 3f;
        private Transform ignorar;
        private System.Action<Vector3> alChocar;

        /// <summary>Crea un proyectil y avisa dónde choca.</summary>
        public static void Crear(Vector3 origen, Vector3 destino, float velocidad, Color color, Transform ignorar, System.Action<Vector3> alChocar)
        {
            var go = new GameObject("Proyectil_Hechizo");
            go.transform.position = origen;
            var p = go.AddComponent<Proyectil>();
            p.direccion = (destino - origen).sqrMagnitude > 0.0001f ? (destino - origen).normalized : Vector3.forward;
            p.velocidad = velocidad; p.ignorar = ignorar; p.alChocar = alChocar;

            var luz = go.AddComponent<Light>();
            luz.type = LightType.Point; luz.color = color; luz.range = 3.5f; luz.intensity = 2.5f; luz.shadows = LightShadows.None;

            Hechizos.Brillo(go.transform, color, 0.14f, 50f).Play();
            var estela = Hechizos.Particulas(go.transform, color);
            var main = estela.main;
            main.loop = true;
            main.startLifetime = new ParticleSystem.MinMaxCurve(0.15f, 0.4f);
            main.startSpeed = new ParticleSystem.MinMaxCurve(0f, 0.3f);
            main.startSize = new ParticleSystem.MinMaxCurve(0.02f, 0.05f);
            main.maxParticles = 120;
            var em = estela.emission;
            em.rateOverDistance = 60f;
            em.rateOverTime = 0f;
            var forma = estela.shape;
            forma.shapeType = ParticleSystemShapeType.Sphere;
            forma.radius = 0.02f;
            estela.Play();
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            float paso = velocidad * Time.deltaTime;
            vida -= Time.deltaTime;
            Vector3 p = transform.position;
            if (vida <= 0f) { Terminar(p); return; }
            var impactos = Physics.RaycastAll(p, direccion, paso, ~0, QueryTriggerInteraction.Ignore);
            float mejor = float.MaxValue; bool choca = false;
            foreach (var h in impactos)
            {
                if (ignorar != null && h.collider.transform.IsChildOf(ignorar)) continue;
                if (h.distance < mejor) { mejor = h.distance; choca = true; }
            }
            if (choca) { Terminar(p + direccion * mejor); return; }
            transform.position = p + direccion * paso;
        }

        /// <summary>Termina el vuelo en el punto indicado.</summary>
        private void Terminar(Vector3 p)
        {
            alChocar?.Invoke(p);
            alChocar = null;
            // la estela se apaga sola antes de destruir el objeto
            foreach (var ps in GetComponentsInChildren<ParticleSystem>()) ps.Stop(true, ParticleSystemStopBehavior.StopEmitting);
            var luz = GetComponent<Light>();
            if (luz != null) luz.enabled = false;
            enabled = false;
            Destroy(gameObject, 0.5f);
        }
    }

    /// <summary>Fogonazo: la luz sube de golpe y se apaga; luego destruye el objeto.</summary>
    internal class Desvanecer : MonoBehaviour
    {
        private Light luz;
        private float pico, dura, t;

        /// <summary>Fija la luz, su duración y la vida total.</summary>
        public void Iniciar(Light l, float intensidad, float duracion, float vidaTotal)
        {
            luz = l; pico = intensidad; dura = duracion;
            Destroy(gameObject, vidaTotal);
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            t += Time.deltaTime;
            if (luz != null) luz.intensity = pico * Mathf.Clamp01(1f - t / dura);
        }
    }
}
