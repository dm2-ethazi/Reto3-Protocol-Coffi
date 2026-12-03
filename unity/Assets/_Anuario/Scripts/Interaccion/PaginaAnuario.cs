using Anuario.Juego;
using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Página suelta del anuario (el objeto se llama Pagina_&lt;n&gt;), guardada en un cofre: aparece flotando encima al
    /// abrirlo y con E se recoge. Las encontradas se ven en el libro del atril, con las fotos de la clase que lleva cada una
    /// (<see cref="DatosAnuario"/>; hoy del asset local, luego de la API). Coleccionable: no hace falta para acabar.
    /// La hoja se hace por código (pergamino curvado que brilla un poco).
    /// </summary>
    public class PaginaAnuario : Interactuable
    {
        private int numero;
        private Cofre cofre;
        private Renderer[] renders;
        private Collider[] colisiones;
        private Light brillo;
        private Vector3 basePos;
        private float aparicion;

        public override string Aviso => "E - Coger la página del anuario";
        public override bool Disponible => Visible;
        private bool Visible => !Progreso.PaginaEncontrada(numero) && (cofre == null || cofre.Abierto);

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

        private void Update()
        {
            aparicion = Mathf.MoveTowards(aparicion, Visible ? 1f : 0f, Time.deltaTime * 1.2f);
            Mostrar(aparicion);
            if (aparicion <= 0f) return;
            float sube = cofre != null ? 0.5f * Mathf.SmoothStep(0, 1, aparicion) : 0f;
            transform.position = basePos + Vector3.up * (sube + 0.04f * Mathf.Sin(Time.time * 1.7f));
            transform.Rotate(0f, 30f * Time.deltaTime, 0f, Space.World);
        }

        private void Mostrar(float k)
        {
            bool ver = k > 0.02f;
            foreach (var r in renders) r.enabled = ver;
            foreach (var c in colisiones) c.enabled = ver;
            if (brillo != null) brillo.intensity = 1.2f * k;
        }

        public override void Interactuar(InteraccionJugador jugador)
        {
            if (!Visible) return;
            Progreso.EncontrarPagina(numero);
            gameObject.SetActive(false);
        }

        /// <summary>Hoja de pergamino de 21 x 28 cm algo curvada, con líneas de texto y un recuadro de foto.</summary>
        private void CrearHoja()
        {
            const int n = 8; float w = 0.21f, h = 0.28f;
            var v = new Vector3[(n + 1) * 2 * 2]; var uv = new Vector2[v.Length]; var t = new int[n * 12];
            for (int cara = 0; cara < 2; cara++)
                for (int i = 0; i <= n; i++)
                    for (int j = 0; j < 2; j++)
                    {
                        float u = (float)i / n; int k = cara * (n + 1) * 2 + i * 2 + j;
                        v[k] = new Vector3((u - 0.5f) * w, 0.04f + j * h, Mathf.Sin(u * Mathf.PI) * 0.025f + (cara == 1 ? 0.001f : 0f));
                        uv[k] = new Vector2(u, j);
                    }
            int q = 0;
            for (int cara = 0; cara < 2; cara++)
                for (int i = 0; i < n; i++)
                {
                    int a = cara * (n + 1) * 2 + i * 2;
                    if (cara == 0) { t[q++] = a; t[q++] = a + 1; t[q++] = a + 2; t[q++] = a + 2; t[q++] = a + 1; t[q++] = a + 3; }
                    else { t[q++] = a; t[q++] = a + 2; t[q++] = a + 1; t[q++] = a + 2; t[q++] = a + 3; t[q++] = a + 1; }
                }
            var m = new Mesh { name = "Pagina" }; m.vertices = v; m.uv = uv; m.triangles = t; m.RecalculateNormals(); m.RecalculateBounds();
            var go = new GameObject("Hoja"); go.transform.SetParent(transform, false);
            go.AddComponent<MeshFilter>().sharedMesh = m;
            var mr = go.AddComponent<MeshRenderer>();
            var sh = Shader.Find("Universal Render Pipeline/Lit");
            var mat = new Material(sh); mat.SetTexture("_BaseMap", TexturaHoja()); mat.SetFloat("_Smoothness", 0.1f);
            mat.SetColor("_EmissionColor", new Color(0.25f, 0.2f, 0.12f)); mat.EnableKeyword("_EMISSION");
            mr.sharedMaterial = mat;
        }

        private static Texture2D textura;
        private static Texture2D TexturaHoja()
        {
            if (textura != null) return textura;
            const int W = 128, H = 170; textura = new Texture2D(W, H);
            for (int y = 0; y < H; y++)
                for (int x = 0; x < W; x++)
                {
                    float borde = Mathf.Clamp01(Mathf.Max(Mathf.Abs(x - W / 2f) / (W / 2f), Mathf.Abs(y - H / 2f) / (H / 2f)) * 1.4f - 0.85f);
                    var c = Color.Lerp(new Color(0.88f, 0.8f, 0.62f), new Color(0.55f, 0.42f, 0.25f), borde + Mathf.PerlinNoise(x * 0.1f, y * 0.1f) * 0.1f);
                    bool foto = x > 18 && x < 58 && y > 95 && y < 145;                    // recuadro de foto
                    bool linea = x > 66 && x < 112 && (y % 12) < 2 && y > 60 && y < 150;    // renglones
                    bool linea2 = x > 18 && x < 112 && (y % 12) < 2 && y > 15 && y < 85;
                    if (foto) c = Color.Lerp(c, new Color(0.35f, 0.28f, 0.2f), 0.6f);
                    if (linea || linea2) c *= 0.7f;
                    textura.SetPixel(x, y, c);
                }
            textura.Apply();
            return textura;
        }
    }
}
