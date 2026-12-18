using UnityEngine;
using UnityEngine.Rendering;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Cortina de terciopelo de dos paños colgada de una barra (la barra es SM_Velo, de Herramientas/velo.py).
    /// La malla se hace por código: cada paño tiene una cantidad fija de tela y, al recogerse hacia su lado,
    /// la misma tela cabe en menos ancho, así que los pliegues se hacen más hondos (como una cortina de verdad,
    /// no un plano que se encoge). La parte de abajo va con retraso y se balancea un poco al pararse.
    /// <see cref="Apertura"/>: 0 cerrada, 1 recogida a los lados (la mueve Interaccion.Retrato).
    /// Coordenadas locales del marco del retrato: muro en z = 0, la sala hacia -Z.
    /// Se dibuja con Graphics.RenderMesh (como Escombros): no necesita MeshFilter ni toca la escena en el editor.
    /// </summary>
    [ExecuteAlways]
    public class CortinaTerciopelo : MonoBehaviour
    {
        [Tooltip("Material de la tela de la cortina")]
        [SerializeField] private Material material;
        [Header("Medidas (m)")]
        [Tooltip("Media anchura de la barra: cada paño cuelga de 0 a este valor")]
        [SerializeField] private float medioAncho = 0.87f;
        [Tooltip("Altura del borde de arriba de la tela, en metros locales del marco")]
        [SerializeField] private float arriba = 1.27f;
        [Tooltip("Altura del borde de abajo de la tela, en metros locales del marco (negativa: por debajo del origen)")]
        [SerializeField] private float abajo = -1.1f;
        [Tooltip("Distancia de la tela al muro")]
        [SerializeField] private float fondo = 0.27f;
        [Tooltip("Tela de cada paño / su ancho cerrado: más, pliegues más hondos")]
        [SerializeField] private float plenitud = 1.7f;
        [Tooltip("Número de pliegues de cada paño")]
        [SerializeField] private int pliegues = 7;
        [Tooltip("Ancho que ocupa cada paño recogido")]
        [SerializeField] private float anchoRecogido = 0.17f;
        [Tooltip("Profundidad máxima de un pliegue con la cortina recogida, en metros")]
        [SerializeField] private float pliegueMaximo = 0.075f;
        [Tooltip("Metros por unidad de UV: 2, como las mallas de la sala (el material escala a la medida real de la tela)")]
        [SerializeField] private float tamTextura = 2f;
        [Header("Movimiento")]
        [Tooltip("Rigidez con la que la parte de abajo sigue a la apertura (más: la sigue antes)")]
        [SerializeField] private float rigidez = 40f;
        [Tooltip("Amortiguación del balanceo de la parte de abajo (más: se para antes)")]
        [SerializeField] private float amortiguacion = 7f;

        // 6 columnas por pliegue bastan para la onda; en vertical la tela es casi recta (antes 56 x 18: 4.300 vértices
        // por cortina, ahora unos 1.500)
        private const int Columnas = 42, Filas = 8;
        private Mesh malla;
        private Vector3[] vertices;
        private float apertura, aperturaAbajo, velocidadAbajo;
        private bool sucio = true;
        private float[] ruidoPliegue;

        /// <summary>0 cerrada, 1 recogida.</summary>
        public float Apertura
        {
            get => apertura;
            set { value = Mathf.Clamp01(value); if (!Mathf.Approximately(value, apertura)) { apertura = value; sucio = true; } }
        }

        /// <summary>Se activa y empieza a escuchar eventos.</summary>
        private void OnEnable()
        {
            Crear();
            aperturaAbajo = apertura; velocidadAbajo = 0f;
            Deformar();
            RenderPipelineManager.beginCameraRendering += Dibujar;
        }

        /// <summary>Se detiene y deja de escuchar eventos.</summary>
        private void OnDisable()
        {
            RenderPipelineManager.beginCameraRendering -= Dibujar;
            if (malla != null) { if (Application.isPlaying) Destroy(malla); else DestroyImmediate(malla); }
            malla = null;
        }

        /// <summary>Rehace el resultado al cambiar valores en el editor.</summary>
        private void OnValidate() { if (isActiveAndEnabled) { Crear(); Deformar(); } }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            if (malla == null) return;
            if (!Application.isPlaying) { aperturaAbajo = apertura; if (sucio) Deformar(); return; }
            // el bajo de la tela sigue a la barra con un muelle: se queda atrás al tirar y se balancea al pararse
            float dt = Mathf.Min(Time.deltaTime, 1f / 30f);
            velocidadAbajo += ((apertura - aperturaAbajo) * rigidez - velocidadAbajo * amortiguacion) * dt;
            aperturaAbajo += velocidadAbajo * dt;
            bool quieto = Mathf.Abs(apertura - aperturaAbajo) < 1e-4f && Mathf.Abs(velocidadAbajo) < 1e-4f;
            if (sucio || !quieto) Deformar();
        }

        /// <summary>Dibuja la cortina en la cámara indicada.</summary>
        private void Dibujar(ScriptableRenderContext contexto, Camera cam)
        {
            if (malla == null || material == null) return;
            var rp = new RenderParams(material)
            {
                camera = cam, layer = gameObject.layer, shadowCastingMode = ShadowCastingMode.On, receiveShadows = true,
                worldBounds = TransformarCaja(malla.bounds)
            };
            Graphics.RenderMesh(rp, malla, 0, transform.localToWorldMatrix);
        }

        /// <summary>Pasa la caja de la cortina a coordenadas de la escena.</summary>
        private Bounds TransformarCaja(Bounds b)
        {
            var c = transform.TransformPoint(b.center);
            var e = b.extents; var m = transform.localToWorldMatrix;
            var ex = new Vector3(
                Mathf.Abs(m.m00) * e.x + Mathf.Abs(m.m01) * e.y + Mathf.Abs(m.m02) * e.z,
                Mathf.Abs(m.m10) * e.x + Mathf.Abs(m.m11) * e.y + Mathf.Abs(m.m12) * e.z,
                Mathf.Abs(m.m20) * e.x + Mathf.Abs(m.m21) * e.y + Mathf.Abs(m.m22) * e.z);
            return new Bounds(c, ex * 2f);
        }

        // ------------------------------------------------------------------ malla
        /// <summary>Crea la malla de la cortina.</summary>
        private void Crear()
        {
            if (malla == null)
            {
                malla = new Mesh { name = "Cortina_Terciopelo", hideFlags = HideFlags.DontSave };
                malla.MarkDynamic();
            }

            // pliegues algo irregulares: cada uno con su hondura (fijo, para que no tiemble)
            var r = new System.Random(17);
            ruidoPliegue = new float[pliegues * 2 + 2];
            for (int i = 0; i < ruidoPliegue.Length; i++) ruidoPliegue[i] = 0.8f + 0.4f * (float)r.NextDouble();

            // dos paños, cada uno con su cara de delante y la de detrás (el forro, un pelo más atrás)
            int porCara = (Columnas + 1) * (Filas + 1);
            vertices = new Vector3[porCara * 4];
            var uv = new Vector2[vertices.Length];
            var tris = new int[Columnas * Filas * 6 * 4];
            int t = 0;
            float largoTela = medioAncho * plenitud;
            for (int cara = 0; cara < 4; cara++)
            {
                int b = cara * porCara;
                bool detras = cara % 2 == 1;
                for (int j = 0; j <= Filas; j++)
                    for (int i = 0; i <= Columnas; i++)
                        uv[b + j * (Columnas + 1) + i] = new Vector2((float)i / Columnas * largoTela / tamTextura, Mathf.Lerp(abajo, arriba, (float)j / Filas) / tamTextura);
                for (int j = 0; j < Filas; j++)
                    for (int i = 0; i < Columnas; i++)
                    {
                        int a = b + j * (Columnas + 1) + i, c = a + Columnas + 1;
                        // el paño derecho (cara 2 y 3) va espejado: se invierte el giro de sus triángulos
                        bool invertir = detras ^ (cara >= 2);
                        if (!invertir) { tris[t++] = a; tris[t++] = c; tris[t++] = a + 1; tris[t++] = a + 1; tris[t++] = c; tris[t++] = c + 1; }
                        else { tris[t++] = a; tris[t++] = a + 1; tris[t++] = c; tris[t++] = a + 1; tris[t++] = c + 1; tris[t++] = c; }
                    }
            }
            malla.Clear();
            malla.vertices = vertices;
            malla.uv = uv;
            malla.triangles = tris;
            sucio = true;
        }

        /// <summary>Hondura de los pliegues para que una tela de largo L quepa en un ancho w (pliegue senoidal).</summary>
        private float Hondura(float w, float n)
        {
            float l = medioAncho * plenitud;
            float r = Mathf.Max(l / Mathf.Max(w, 0.01f), 1f);
            return Mathf.Min(w / (Mathf.PI * n) * Mathf.Sqrt((r * r - 1f) * 0.5f), pliegueMaximo);
        }

        /// <summary>Mueve los vértices para formar los pliegues.</summary>
        private void Deformar()
        {
            if (malla == null || vertices == null) return;
            sucio = false;
            int porCara = (Columnas + 1) * (Filas + 1);
            for (int panel = 0; panel < 2; panel++)
            {
                float lado = panel == 0 ? -1f : 1f;             // paño izquierdo (-X) y derecho (+X)
                for (int j = 0; j <= Filas; j++)
                {
                    float v = (float)j / Filas;                  // 0 abajo, 1 arriba
                    float y = Mathf.Lerp(abajo, arriba, v);
                    // arriba manda la barra; abajo, el muelle (con retraso)
                    float peso = Mathf.Pow(1f - v, 1.6f);
                    float k = Mathf.Lerp(apertura, aperturaAbajo, peso);
                    float w = Mathf.Lerp(medioAncho, anchoRecogido, Mathf.SmoothStep(0f, 1f, k));
                    // recogida, la tela se abre un poco hacia abajo (cuelga en abanico desde la barra)
                    w *= 1f + (1f - v) * 0.35f * k;
                    float hondura = Hondura(w, pliegues) * (0.85f + 0.3f * (1f - v));
                    for (int i = 0; i <= Columnas; i++)
                    {
                        float u = (float)i / Columnas;           // 0 en el lado de fuera, 1 en el borde del centro
                        float x = lado * (medioAncho - u * w);
                        float fase = u * pliegues * Mathf.PI * 2f;
                        int p = Mathf.Min((int)(u * pliegues * 2f), ruidoPliegue.Length - 1);
                        float z = -fondo + hondura * ruidoPliegue[p] * (Mathf.Sin(fase) + 0.12f * Mathf.Sin(fase * 2f + 1.3f));
                        // el dobladillo no es recto: cae un poco más en los valles
                        float yy = j == 0 ? y - 0.02f * (1f + Mathf.Sin(fase + 0.6f)) * (0.4f + k) : y;
                        int idx = j * (Columnas + 1) + i;
                        vertices[panel * 2 * porCara + idx] = new Vector3(x, yy, z);
                        vertices[(panel * 2 + 1) * porCara + idx] = new Vector3(x, yy, z + 0.004f);
                    }
                }
            }
            malla.vertices = vertices;
            malla.RecalculateNormals();
            malla.RecalculateTangents();
            malla.RecalculateBounds();
        }
    }
}
