using Anuario.Ambiente;
using Anuario.Interfaz;
using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// El libro del anuario que descansa abierto sobre el atril del vestíbulo (hecho con cajas: tapas de cuero rojo oscuro,
    /// hojas de pergamino con renglones y un sello dorado en la portada). <see cref="Abierto"/> lo cierra sobre el lomo.
    /// </summary>
    public class LibroAnuario : MonoBehaviour
    {
        private Transform der;
        private float abierto = 1f;
        public Light Luz { get; private set; }

        /// <summary>1 abierto (las dos mitades planas), 0 cerrado (la mitad derecha encima de la izquierda).</summary>
        public float Abierto
        {
            get => abierto;
            set { abierto = Mathf.Clamp01(value); if (der != null) der.localRotation = Quaternion.Euler(0f, 0f, 180f * (1f - abierto)); }
        }

        private static Material cuero, hojas, oro;

        /// <summary>Crea el libro en la posición indicada.</summary>
        public static LibroAnuario Crear(Transform padre, Vector3 pos, Quaternion rot, float escala)
        {
            if (cuero == null)
            {
                cuero = Efectos.Liso(new Color(0.26f, 0.05f, 0.04f), 0.35f);
                hojas = Efectos.Liso(new Color(0.85f, 0.77f, 0.6f), 0.1f);
                hojas.SetTexture("_BaseMap", Renglones());
                oro = Efectos.Liso(new Color(0.8f, 0.6f, 0.28f), 0.7f, 0.9f);
            }
            var go = new GameObject("Libro_Anuario");
            go.transform.SetParent(padre, true);
            go.transform.SetPositionAndRotation(pos, rot);
            go.transform.localScale = Vector3.one;
            var l = go.AddComponent<LibroAnuario>();
            var raiz = new GameObject("Libro").transform; raiz.SetParent(go.transform, false); raiz.localScale = Vector3.one * escala / Mathf.Max(0.0001f, go.transform.lossyScale.x);
            // mitad izquierda fija
            Caja(raiz, new Vector3(-0.115f, -0.006f, 0f), new Vector3(0.23f, 0.008f, 0.32f), cuero);
            Caja(raiz, new Vector3(-0.108f, 0.007f, 0f), new Vector3(0.212f, 0.018f, 0.3f), hojas);
            Caja(raiz, new Vector3(0f, 0.004f, 0f), new Vector3(0.014f, 0.022f, 0.32f), cuero);     // lomo
            // mitad derecha: gira sobre el lomo (pivote a la altura de las hojas)
            l.der = new GameObject("Mitad_Der").transform; l.der.SetParent(raiz, false); l.der.localPosition = new Vector3(0f, 0.017f, 0f);
            Caja(l.der, new Vector3(0.108f, -0.01f, 0f), new Vector3(0.212f, 0.018f, 0.3f), hojas);
            Caja(l.der, new Vector3(0.115f, -0.023f, 0f), new Vector3(0.23f, 0.008f, 0.32f), cuero);
            var sello = GameObject.CreatePrimitive(PrimitiveType.Cylinder); Destroy(sello.GetComponent<Collider>());
            sello.transform.SetParent(l.der, false); sello.transform.localPosition = new Vector3(0.115f, -0.028f, 0f);
            sello.transform.localScale = new Vector3(0.08f, 0.002f, 0.08f); sello.GetComponent<Renderer>().sharedMaterial = oro;
            l.Luz = new GameObject("Luz").AddComponent<Light>(); l.Luz.transform.SetParent(go.transform, false);
            l.Luz.transform.localPosition = Vector3.up * 0.15f;
            l.Luz.type = LightType.Point; l.Luz.color = new Color(1f, 0.8f, 0.45f); l.Luz.range = 1.2f; l.Luz.intensity = 0.25f; l.Luz.shadows = LightShadows.None;
            return l;
        }

        /// <summary>Crea una caja con el material indicado.</summary>
        private static void Caja(Transform padre, Vector3 pos, Vector3 tam, Material m)
        {
            var c = GameObject.CreatePrimitive(PrimitiveType.Cube); Destroy(c.GetComponent<Collider>());
            c.transform.SetParent(padre, false); c.transform.localPosition = pos; c.transform.localScale = tam;
            c.GetComponent<Renderer>().sharedMaterial = m;
        }

        /// <summary>Textura con los renglones de las hojas.</summary>
        private static Texture2D Renglones()
        {
            const int N = 128;
            var t = new Texture2D(N, N, TextureFormat.RGBA32, true) { name = "Hojas_Anuario" };
            for (int y = 0; y < N; y++)
                for (int x = 0; x < N; x++)
                {
                    float n = 0.93f + 0.07f * Mathf.PerlinNoise(x * 0.1f, y * 0.1f);
                    bool renglon = y % 9 == 0 && x > 10 && x < N - 10 && Mathf.PerlinNoise(x * 0.3f, y) > 0.25f;
                    t.SetPixel(x, y, renglon ? new Color(0.55f, 0.45f, 0.35f) : new Color(n, n, n));
                }
            t.Apply();
            return t;
        }
    }

    /// <summary>
    /// Animaciones del final: coger el anuario del atril (se cierra, sube girando, vuela hasta el jugador y desaparece en un
    /// destello dorado: <see cref="Progreso.EncontrarAnuario"/>) y coger la última página del cofre de las criptas (sube del
    /// cofre, vuela hasta el jugador y se une al libro: <see cref="Progreso.EncontrarUltimaPagina"/>; entonces Dobby aparece
    /// para abrir la salida).
    /// </summary>
    public class AnuarioPerdido : MonoBehaviour
    {
        private static bool enCurso;
        private LibroAnuario libro;
        private bool esPagina;
        private Vector3 inicio, arriba;
        private Quaternion rotInicio;
        private float t;
        private Light luz;
        private bool hecho;

        /// <summary>Limpia el estado estático al empezar a jugar.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.SubsystemRegistration)]
        private static void Reiniciar() => enCurso = false;

        public static bool EnCurso => enCurso;

        /// <summary>Coge el libro del atril.</summary>
        public static void DesdeAtril(LibroAnuario libro)
        {
            if (enCurso || Progreso.AnuarioEncontrado || libro == null) return;
            enCurso = true;
            libro.transform.SetParent(null, true);
            var a = libro.gameObject.AddComponent<AnuarioPerdido>();
            a.libro = libro; a.luz = libro.Luz;
        }

        /// <summary>La última página sale del cofre de las criptas.</summary>
        public static void UltimaPaginaDesde(Anuario.Interaccion.Cofre cofre)
        {
            if (enCurso || Progreso.UltimaPagina || cofre == null) return;
            enCurso = true;
            var caja = new Bounds(cofre.transform.position, Vector3.zero); bool hay = false;
            foreach (var r in cofre.GetComponentsInChildren<Renderer>())
            {
                if (r.transform.name == "Tapa") continue;
                if (!hay) { caja = r.bounds; hay = true; } else caja.Encapsulate(r.bounds);
            }
            var go = new GameObject("Ultima_Pagina");
            go.transform.position = hay ? new Vector3(caja.center.x, caja.min.y + caja.size.y * 0.6f, caja.center.z) : cofre.transform.position + Vector3.up * 0.3f;
            var hoja = GameObject.CreatePrimitive(PrimitiveType.Cube); Destroy(hoja.GetComponent<Collider>());
            hoja.transform.SetParent(go.transform, false); hoja.transform.localScale = new Vector3(0.2f, 0.004f, 0.28f);
            hoja.GetComponent<Renderer>().sharedMaterial = Efectos.Liso(new Color(0.85f, 0.76f, 0.56f), 0.1f);
            var a = go.AddComponent<AnuarioPerdido>(); a.esPagina = true;
            a.luz = new GameObject("Luz").AddComponent<Light>(); a.luz.transform.SetParent(go.transform, false);
            a.luz.type = LightType.Point; a.luz.color = new Color(1f, 0.85f, 0.55f); a.luz.range = 2.5f; a.luz.intensity = 0f; a.luz.shadows = LightShadows.None;
        }

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            inicio = transform.position; rotInicio = transform.rotation;
            arriba = inicio + Vector3.up * (esPagina ? 0.8f : 0.45f);
            Efectos.Chispas(inicio, new Color(1f, 0.8f, 0.45f), 30, 1f, 1.4f, 0.035f);
            Progreso.Avisar(esPagina ? Idioma.T("Una hoja dorada sale del cofre: la última página del anuario", "A golden leaf rises from the chest: the last page of the yearbook")
                                     : Idioma.T("El anuario se cierra solo y se levanta del atril, envuelto en polvo dorado", "The yearbook closes by itself and lifts off the lectern, wrapped in golden dust"));
        }

        /// <summary>Punto delante de la cámara donde se enseña el libro.</summary>
        private Vector3 Delante(Camera cam) =>
            cam.transform.position + cam.transform.forward * 0.55f - cam.transform.up * 0.06f + (esPagina ? Vector3.zero : cam.transform.right * 0.115f);
        /// <summary>Giro con el que el libro mira a la cámara.</summary>
        private static Quaternion HaciaCamara(Camera cam) => Quaternion.LookRotation(cam.transform.up, -cam.transform.forward);

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            t += Time.deltaTime;
            var cam = Camera.main;
            float t0 = esPagina ? 0f : 1f;   // el libro antes se cierra
            if (t < t0)
            {
                float u = Mathf.SmoothStep(0f, 1f, t / t0);
                libro.Abierto = 1f - u;
                if (luz != null) { luz.intensity = 0.25f + 1.2f * u; luz.range = 2.5f; }
            }
            else if (t < t0 + 1.6f)
            {
                // sube girando despacio
                float u = Mathf.SmoothStep(0f, 1f, (t - t0) / 1.6f);
                transform.position = Vector3.Lerp(inicio, arriba, u) + Vector3.up * 0.02f * Mathf.Sin(t * 4f);
                transform.rotation = Quaternion.Slerp(rotInicio, Quaternion.Euler(-20f, (t - t0) * 120f, 0f), u);
                if (luz != null) luz.intensity = Mathf.Max(luz.intensity, 1.4f * u);
            }
            else if (t < t0 + 2.8f && cam != null)
            {
                // vuela hasta delante del jugador, de cara a él
                float u = Mathf.SmoothStep(0f, 1f, (t - t0 - 1.6f) / 1.2f);
                transform.position = Vector3.Lerp(arriba, Delante(cam), u);
                transform.rotation = Quaternion.Slerp(transform.rotation, HaciaCamara(cam), u);
            }
            else if (t < t0 + 4.3f && cam != null)
            {
                // un momento delante: el libro se entreabre y las firmas brillan
                float u = (t - t0 - 2.8f) / 1.5f;
                transform.position = Delante(cam) + cam.transform.up * 0.01f * Mathf.Sin(t * 3f);
                transform.rotation = HaciaCamara(cam);
                if (libro != null) libro.Abierto = Mathf.Sin(u * Mathf.PI) * 0.18f;
                if (luz != null) luz.intensity = 1.4f + 0.6f * Mathf.Sin(u * Mathf.PI);
            }
            else if (!hecho)
            {
                hecho = true;
                Efectos.Chispas(transform.position, new Color(1f, 0.82f, 0.5f), 60, 1.4f, 1.2f, 0.03f);
                Efectos.Destello(transform.position, new Color(1f, 0.85f, 0.55f), 3f, 4f, 0.5f);
                enCurso = false;
                if (esPagina) Progreso.EncontrarUltimaPagina(); else Progreso.EncontrarAnuario();
                Destroy(gameObject);
            }
        }
    }
}
