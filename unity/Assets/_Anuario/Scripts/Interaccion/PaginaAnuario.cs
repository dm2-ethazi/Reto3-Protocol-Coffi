using Anuario.Juego;
using UnityEngine;
using Anuario.Interfaz;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Página suelta del anuario (el objeto se llama Pagina_&lt;n&gt;), guardada en un cofre: aparece flotando encima al
    /// abrirlo y con E se recoge. Las encontradas se ven en el libro del atril, con las fotos de la clase que lleva cada una
    /// (<see cref="DatosAnuario"/>; hoy del asset local, luego de la API). Coleccionable: no hace falta para acabar.
    /// La hoja es el pergamino de TRELLIS de la nota del inicio (Modelos/Decoracion/nota), puesto de pie; si no hay modelo,
    /// una hoja hecha con una caja fina.
    /// Ningún cofre se queda vacío: al cargar la sala, cada cofre (menos el del anuario) recibe una página
    /// (<see cref="RellenarCofres"/>). Lo que cuenta cada página está en <see cref="Recuerdos"/>.
    /// </summary>
    public class PaginaAnuario : Interactuable
    {
        [Tooltip("Modelo del pergamino tumbado (Y arriba), el mismo de la nota")]
        [SerializeField] private GameObject modeloHoja;
        [Tooltip("Tamaño de la hoja (su lado largo), en metros")]
        [SerializeField] private float altoHoja = 0.28f;
        private int numero;
        private Cofre cofre;
        private Renderer[] renders;
        private Collider[] colisiones;
        private Light brillo;
        private Vector3 basePos;
        private float aparicion;

        public override string Aviso => Idioma.T("E - Coger la página del anuario", "E - Take the yearbook page");
        public override bool Disponible => Visible;
        /// <summary>Aún no recogida (para el mapa de la galería).</summary>
        public bool Pendiente => !Progreso.PaginaEncontrada(numero);
        private bool Visible => !Progreso.PaginaEncontrada(numero) && (cofre == null || cofre.Abierto);

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            int.TryParse(name.Substring(name.LastIndexOf('_') + 1), out numero);
            Progreso.RegistrarPagina(numero);
            if (Progreso.PaginaEncontrada(numero)) { gameObject.SetActive(false); return; }
            foreach (var c in FindObjectsByType<Cofre>(FindObjectsSortMode.None))
                if (Vector3.Distance(c.transform.position, transform.position) < 1.2f) cofre = c;
            if (transform.childCount == 0) CrearHoja();
            renders = GetComponentsInChildren<Renderer>();
            colisiones = GetComponentsInChildren<Collider>();
            if (colisiones.Length == 0) { var b = gameObject.AddComponent<BoxCollider>(); b.isTrigger = true; b.size = new Vector3(0.3f, 0.35f, 0.1f); b.center = Vector3.up * 0.15f; colisiones = new Collider[] { b }; }
            foreach (var c in colisiones) c.isTrigger = true;
            brillo = new GameObject("Brillo").AddComponent<Light>(); brillo.transform.SetParent(transform, false);
            brillo.transform.localPosition = Vector3.up * 0.15f; brillo.type = LightType.Point; brillo.range = 1.8f; brillo.color = new Color(1f, 0.9f, 0.7f); brillo.shadows = LightShadows.None;
            basePos = transform.position;
            Mostrar(0f);
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            aparicion = Mathf.MoveTowards(aparicion, Visible ? 1f : 0f, Time.deltaTime * 1.2f);
            Mostrar(aparicion);
            // visión de la bola: la página aún no encontrada brilla en azul, aunque siga dentro del cofre cerrado
            if (brillo != null && Progreso.Vision && !Progreso.PaginaEncontrada(numero))
            {
                brillo.color = new Color(0.45f, 0.65f, 1f); brillo.range = 3f;
                brillo.intensity = Mathf.Max(brillo.intensity, 1.1f + 0.4f * Mathf.Sin(Time.time * 3f));
            }
            else if (brillo != null) { brillo.color = new Color(1f, 0.9f, 0.7f); brillo.range = 1.8f; }
            if (aparicion <= 0f) return;
            float sube = cofre != null ? 0.5f * Mathf.SmoothStep(0, 1, aparicion) : 0f;
            transform.position = basePos + Vector3.up * (sube + 0.04f * Mathf.Sin(Time.time * 1.7f));
            transform.Rotate(0f, 30f * Time.deltaTime, 0f, Space.World);
        }

        /// <summary>Muestra la página con el avance indicado, de 0 a 1.</summary>
        private void Mostrar(float k)
        {
            bool ver = k > 0.02f;
            foreach (var r in renders) r.enabled = ver;
            foreach (var c in colisiones) c.enabled = ver;
            if (brillo != null) brillo.intensity = 0.6f * k;
        }

        public override void Interactuar(InteraccionJugador jugador)
        {
            if (!Visible) return;
            Progreso.EncontrarPagina(numero);
            gameObject.SetActive(false);
        }

        private static Material matHoja;
        /// <summary>Material compartido de las hojas.</summary>
        private static Material MaterialHoja() => matHoja != null ? matHoja : (matHoja = Anuario.Ambiente.Efectos.Liso(new Color(0.78f, 0.68f, 0.5f), 0.15f));

        // ------------------------------------------------------------------ una página en cada cofre
        /// <summary>Reparte las páginas en los cofres al arrancar y cada vez que se carga una escena.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void AlCargar()
        {
            UnityEngine.SceneManagement.SceneManager.sceneLoaded -= AlCargarEscena;
            UnityEngine.SceneManagement.SceneManager.sceneLoaded += AlCargarEscena;
            RellenarCofres();
        }

        /// <summary>Prepara la escena recién cargada.</summary>
        private static void AlCargarEscena(UnityEngine.SceneManagement.Scene s, UnityEngine.SceneManagement.LoadSceneMode m) => RellenarCofres();

        /// <summary>Pone una página suelta en cada cofre que no tenga ya una (el del anuario no: ese guarda el libro).</summary>
        public static void RellenarCofres()
        {
            var cofres = FindObjectsByType<Cofre>(FindObjectsSortMode.None);
            System.Array.Sort(cofres, (x, y) => string.CompareOrdinal(x.name, y.name));
            var paginas = FindObjectsByType<PaginaAnuario>(FindObjectsInactive.Include, FindObjectsSortMode.None);
            int n = 0;
            foreach (var p in paginas) { int.TryParse(p.name.Substring(p.name.LastIndexOf('_') + 1), out int k); n = Mathf.Max(n, k + 1); }
            foreach (var c in cofres)
            {
                if (c.name.Contains("Anuario")) continue;
                bool tiene = false;
                foreach (var p in paginas) if (p != null && Vector3.Distance(p.transform.position, c.transform.position) < 1.2f) tiene = true;
                if (tiene) continue;
                var go = new GameObject($"Pagina_{n++}");
                go.transform.position = c.transform.position + Vector3.up * 0.25f;
                go.transform.rotation = c.transform.rotation;
                go.AddComponent<PaginaAnuario>();
            }
        }

        /// <summary>Pone de pie el pergamino de TRELLIS: su largo (Z) pasa a ser el alto y flota algo por encima del pivote.</summary>
        private void CrearHoja()
        {
            if (modeloHoja == null)
            {
                // sin modelo: una hoja de pergamino con una caja muy fina
                var hoja = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroyImmediate(hoja.GetComponent<Collider>());
                hoja.name = "Hoja"; hoja.transform.SetParent(transform, false);
                hoja.transform.localScale = new Vector3(altoHoja * 0.72f, altoHoja, 0.004f);
                hoja.transform.localPosition = new Vector3(0f, 0.04f + altoHoja * 0.5f, 0f);
                hoja.GetComponent<Renderer>().sharedMaterial = MaterialHoja();
                return;
            }
            var h = Instantiate(modeloHoja, transform).transform; h.name = "Hoja";
            var mf = h.GetComponentInChildren<MeshFilter>();
            float largo = mf != null && mf.sharedMesh != null ? Mathf.Max(0.01f, mf.sharedMesh.bounds.size.z) : 1f;
            float s = altoHoja / largo;
            h.localScale = Vector3.one * s;
            h.localRotation = Quaternion.Euler(-90f, 0f, 0f);
            h.localPosition = new Vector3(0f, 0.04f + altoHoja * 0.5f, 0f);
        }
    }
}
