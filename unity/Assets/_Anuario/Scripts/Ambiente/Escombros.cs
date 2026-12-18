using System;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.Rendering;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Rocas, sillares y raíces de los derrumbes de una sala, dibujados con GPU instancing
    /// (Graphics.RenderMeshInstanced) en vez de ir horneados en la malla de la sala.
    /// Las piedras se agrupan en montones: cada montón se descarta si no está en el campo de visión,
    /// usa la malla LOD1 (~1/3 de caras) a partir de cierta distancia y desaparece de lejos
    /// (antes los montones pequeños). Las distancias las escala la "distancia de detalle" de los ajustes del juego.
    /// Al jugar crea una sola colisión con las mallas LOD1 (las raíces no chocan).
    /// Todos los montones, grandes y pequeños, se rompen con el Rayo: dejan de dibujarse, se rehace la colisión
    /// sin ellos y saltan pedazos con física como en <see cref="Anuario.Interaccion.Rompible"/>.
    /// Los datos los escribe Herramientas/modular.py.
    /// </summary>
    [ExecuteAlways]
    public class Escombros : MonoBehaviour
    {
        /// <summary>Una piedra: modelo, posición y tamaño.</summary>
        [Serializable]
        public struct Piedra
        {
            [Tooltip("Índice de la malla en las listas lod0 y lod1")]
            public int malla;
            [Tooltip("Índice del material en la lista de materiales")]
            public int mat;
            [Tooltip("Índice del montón al que pertenece la piedra")]
            public int monton;
            [Tooltip("Posición de la piedra, en metros locales")]
            public Vector3 pos;
            [Tooltip("Giro de la piedra")]
            public Quaternion rot;
            [Tooltip("Escala de la piedra")]
            public float esc;
        }

        /// <summary>Grupo de piedras que se rompe junto.</summary>
        [Serializable]
        public struct Monton
        {
            [Tooltip("Centro del montón, en metros locales")]
            public Vector3 centro;
            [Tooltip("Radio del montón, en metros")]
            public float radio;
        }

        [Header("Mallas")]
        [Tooltip("Modelos (OBJ importados) con la malla de cada roca/sillar/raíz, a detalle completo.")]
        [SerializeField] private GameObject[] lod0;
        [Tooltip("Los mismos modelos simplificados (Herramientas/lod.py), mismo orden.")]
        [SerializeField] private GameObject[] lod1;
        [Tooltip("Las mallas desde este índice son raíces: sin colisión.")]
        [SerializeField] private int primeraRaiz = 16;
        [Header("Datos generados (los escribe Herramientas/modular.py)")]
        [Tooltip("Materiales que usan las piedras (se elige por índice)")]
        [SerializeField] private Material[] materiales;
        [Tooltip("Una entrada por piedra: malla, material, montón y transformación")]
        [SerializeField] private Piedra[] piedras;
        [Tooltip("Grupos de piedras que se descartan, se dibujan y se rompen juntos")]
        [SerializeField] private Monton[] montones;

        [Header("Distancias (m, hasta el borde del montón)")]
        [Tooltip("Distancia desde la que se usa la malla simplificada (LOD1), en metros")]
        [SerializeField] private float distanciaLod1 = 9f;
        [Tooltip("Distancia a partir de la cual el montón deja de dibujarse, en metros")]
        [SerializeField] private float distanciaFin = 34f;
        [Tooltip("Los montones con radio menor que este desaparecen antes.")]
        [SerializeField] private float radioPequeno = 1.2f;
        [Tooltip("Distancia a partir de la cual dejan de dibujarse los montones pequeños, en metros")]
        [SerializeField] private float distanciaFinPequeno = 20f;

        // por montón: lista de (índice de lote, matriz) ya en coordenadas de mundo
        private List<int>[] lotesMonton;
        private List<Matrix4x4>[] matricesMonton;
        private Bounds[] cajas;
        private Mesh[] mallas0, mallas1;
        private List<Matrix4x4>[] lotes;           // [lod][malla][mat] aplanado
        private Bounds[] cajasLote;                // caja de los montones visibles de cada lote (para descartar sombras de luces lejanas)
        private readonly Plane[] planos = new Plane[6];
        private int nMallas, nMats;
        private bool listo;
        private float factor = 1f;
        private bool sinSombra;
        private bool[] roto;                       // montones rotos con el Rayo en esta partida
        private GameObject colision;

        /// <summary>Se activa y empieza a escuchar eventos.</summary>
        private void OnEnable()
        {
            Preparar();
            RenderPipelineManager.beginCameraRendering += Dibujar;
            AlCambiarCalidad(0, QualitySettings.GetQualityLevel());
            QualitySettings.activeQualityLevelChanged += AlCambiarCalidad;
            Anuario.Juego.AjustesJuego.Cambiado += AlCambiarAjustes;
        }

        /// <summary>Se detiene y deja de escuchar eventos.</summary>
        private void OnDisable()
        {
            RenderPipelineManager.beginCameraRendering -= Dibujar;
            QualitySettings.activeQualityLevelChanged -= AlCambiarCalidad;
            Anuario.Juego.AjustesJuego.Cambiado -= AlCambiarAjustes;
        }

        /// <summary>Responde a un cambio de ajustes.</summary>
        private void AlCambiarAjustes() => AlCambiarCalidad(0, QualitySettings.GetQualityLevel());

        /// <summary>Rehace el resultado al cambiar valores en el editor.</summary>
        private void OnValidate() { if (isActiveAndEnabled) Preparar(); }

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            if (Application.isPlaying) CrearColision();
        }

        /// <summary>Adapta el resultado al nivel de calidad.</summary>
        private void AlCambiarCalidad(int anterior, int nivel)
        {
            factor = Anuario.Juego.AjustesJuego.FactorDetalle;
            sinSombra = Anuario.Juego.AjustesJuego.Actual.sombras < 3;   // sombras de escombros solo en Alta y Ultra
        }

        /// <summary>Malla del modelo indicado.</summary>
        private static Mesh MallaDe(GameObject modelo)
        {
            if (modelo == null) return null;
            var mf = modelo.GetComponentInChildren<MeshFilter>(true);
            return mf != null ? mf.sharedMesh : null;
        }

        /// <summary>Calcula una vez las matrices de mundo y las cajas de los montones.</summary>
        private void Preparar()
        {
            listo = false;
            if (lod0 == null || lod1 == null || materiales == null || piedras == null || montones == null) return;
            if (lod0.Length != lod1.Length)
            {
                Debug.LogError($"Escombros en '{name}': lod0 y lod1 deben tener el mismo número de modelos.", this);
                return;
            }
            nMallas = lod0.Length; nMats = materiales.Length;
            mallas0 = new Mesh[nMallas]; mallas1 = new Mesh[nMallas];
            for (int i = 0; i < nMallas; i++)
            {
                mallas0[i] = MallaDe(lod0[i]); mallas1[i] = MallaDe(lod1[i]);
                if (mallas0[i] == null || mallas1[i] == null)
                {
                    Debug.LogError($"Escombros en '{name}': falta el modelo {i} (lod0 o lod1). Regenera con Herramientas/modular.py.", this);
                    return;
                }
            }
            foreach (var m in materiales)
            {
                if (m == null) { Debug.LogError($"Escombros en '{name}': hay un material sin asignar.", this); return; }
                if (!m.enableInstancing) Debug.LogWarning($"Escombros: el material '{m.name}' no tiene activado Enable GPU Instancing.", m);
            }

            int nm = montones.Length;
            lotesMonton = new List<int>[nm]; matricesMonton = new List<Matrix4x4>[nm]; cajas = new Bounds[nm];
            var mundo = transform.localToWorldMatrix;
            float esc = transform.lossyScale.x;
            for (int k = 0; k < nm; k++)
            {
                lotesMonton[k] = new List<int>(); matricesMonton[k] = new List<Matrix4x4>();
                float r = montones[k].radio * esc;
                cajas[k] = new Bounds(mundo.MultiplyPoint3x4(montones[k].centro), Vector3.one * (2f * r));
            }
            foreach (var p in piedras)
            {
                if (p.monton < 0 || p.monton >= nm || p.malla < 0 || p.malla >= nMallas || p.mat < 0 || p.mat >= nMats) continue;
                lotesMonton[p.monton].Add(p.malla * nMats + p.mat);
                matricesMonton[p.monton].Add(mundo * Matrix4x4.TRS(p.pos, p.rot, Vector3.one * p.esc));
            }
            lotes = new List<Matrix4x4>[2 * nMallas * nMats];
            for (int i = 0; i < lotes.Length; i++) lotes[i] = new List<Matrix4x4>(64);
            cajasLote = new Bounds[lotes.Length];
            if (roto == null || roto.Length != nm) roto = new bool[nm];
            listo = true;
        }

        /// <summary>Dibuja las piedras en la cámara indicada.</summary>
        private void Dibujar(ScriptableRenderContext ctx, Camera cam)
        {
            if (!listo || cam == null || cam.cameraType == CameraType.Preview) return;
            GeometryUtility.CalculateFrustumPlanes(cam, planos);
            Vector3 ojo = cam.transform.position;
            float d1 = distanciaLod1 * factor, dFin = distanciaFin * factor, dPeq = distanciaFinPequeno * factor;
            int mitad = nMallas * nMats;
            foreach (var l in lotes) l.Clear();
            for (int k = 0; k < cajas.Length; k++)
            {
                if (roto[k]) continue;
                float d = Mathf.Sqrt(cajas[k].SqrDistance(ojo));
                if (d > (montones[k].radio < radioPequeno ? dPeq : dFin)) continue;
                if (!GeometryUtility.TestPlanesAABB(planos, cajas[k])) continue;
                int base_ = d > d1 ? mitad : 0;
                var ids = lotesMonton[k]; var mats = matricesMonton[k];
                for (int i = 0; i < ids.Count; i++)
                {
                    int l = base_ + ids[i];
                    if (lotes[l].Count == 0) cajasLote[l] = cajas[k]; else cajasLote[l].Encapsulate(cajas[k]);
                    lotes[l].Add(mats[i]);
                }
            }
            for (int i = 0; i < lotes.Length; i++)
            {
                var lista = lotes[i];
                if (lista.Count == 0) continue;
                bool cerca = i < mitad; int j = cerca ? i : i - mitad;
                var rp = new RenderParams(materiales[j % nMats])
                {
                    camera = cam,
                    layer = gameObject.layer,
                    // sombras solo de cerca y con sombras altas: cada luz con sombra vuelve a dibujar todo lo que cae en su alcance
                    shadowCastingMode = cerca && !sinSombra ? ShadowCastingMode.On : ShadowCastingMode.Off,
                    receiveShadows = true,
                    worldBounds = cajasLote[i],
                };
                Graphics.RenderMeshInstanced(rp, cerca ? mallas0[j / nMats] : mallas1[j / nMats], 0, lista);
            }
        }

        /// <summary>
        /// Una roca o sillar al azar de los derrumbes de la sala (malla LOD1, legible, y su material), para los pedazos
        /// que saltan al romper escombros con el Rayo (Rompible). Devuelve false si no hay escombros preparados.
        /// </summary>
        public static bool PiedraSuelta(out Mesh malla, out Material mat)
        {
            malla = null; mat = null;
            foreach (var e in FindObjectsByType<Escombros>(FindObjectsSortMode.None))
            {
                if (!e.listo || e.piedras.Length == 0) continue;
                for (int intento = 0; intento < 8; intento++)
                {
                    var p = e.piedras[UnityEngine.Random.Range(0, e.piedras.Length)];
                    if (p.malla < 0 || p.malla >= e.primeraRaiz || p.malla >= e.nMallas || e.mallas1[p.malla] == null) continue;
                    malla = e.mallas1[p.malla];
                    mat = e.materiales[Mathf.Clamp(p.mat, 0, e.materiales.Length - 1)];
                    return true;
                }
            }
            return false;
        }

        /// <summary>Una sola MeshCollider con todas las piedras en LOD1 (las mallas LOD1 se importan legibles).</summary>
        private void CrearColision()
        {
            if (!listo) return;
            var partes = new List<CombineInstance>();
            foreach (var p in piedras)
            {
                if (p.malla < 0 || p.malla >= primeraRaiz || p.malla >= nMallas) continue;
                if (p.monton >= 0 && p.monton < roto.Length && roto[p.monton]) continue;
                partes.Add(new CombineInstance { mesh = mallas1[p.malla], transform = Matrix4x4.TRS(p.pos, p.rot, Vector3.one * p.esc) });
            }
            if (colision != null)
            {
                var vieja = colision.GetComponent<MeshCollider>();
                if (vieja != null && vieja.sharedMesh != null) Destroy(vieja.sharedMesh);
                Destroy(colision);
                colision = null;
            }
            if (partes.Count == 0) return;
            var malla = new Mesh { name = "Colision_Escombros", indexFormat = IndexFormat.UInt32 };
            malla.CombineMeshes(partes.ToArray(), true, true);
            var go = new GameObject("Colision_Escombros");
            go.transform.SetParent(transform, false);
            go.layer = gameObject.layer;
            go.AddComponent<MeshCollider>().sharedMesh = malla;
            colision = go;
        }

        /// <summary>
        /// Rompe el montón que haya donde ha pegado el Rayo (en cualquier sala). Devuelve true si ha roto alguno.
        /// Lo llama <see cref="Anuario.Magia.Hechizos"/> en cada impacto del Rayo.
        /// </summary>
        public static bool RomperEn(Vector3 impacto, float alcance = 1f)
        {
            Escombros mejorE = null; int mejorK = -1; float mejorD = float.MaxValue;
            foreach (var e in FindObjectsByType<Escombros>(FindObjectsSortMode.None))
            {
                if (!e.listo || e.roto == null) continue;
                for (int k = 0; k < e.cajas.Length; k++)
                {
                    if (e.roto[k]) continue;
                    if (e.cajas[k].SqrDistance(impacto) > alcance * alcance) continue;
                    float d = (e.cajas[k].center - impacto).sqrMagnitude;
                    if (d < mejorD) { mejorD = d; mejorE = e; mejorK = k; }
                }
            }
            if (mejorE == null) return false;
            mejorE.Romper(mejorK, impacto);
            return true;
        }

        /// <summary>Rompe un montón desde el punto del impacto.</summary>
        private void Romper(int k, Vector3 impacto)
        {
            // caja real del montón: posiciones de sus piedras (la de cajas[k] es un cubo de lado 2·radio)
            var mats = matricesMonton[k];
            var caja = cajas[k];
            if (mats.Count > 0)
            {
                caja = new Bounds(mats[0].GetColumn(3), Vector3.one * 0.3f);
                for (int i = 1; i < mats.Count; i++) caja.Encapsulate((Vector3)mats[i].GetColumn(3));
                caja.Expand(0.4f);
            }
            roto[k] = true;
            CrearColision();
            int n = Mathf.Clamp(Mathf.RoundToInt(montones[k].radio * 12f), 6, 40);
            Anuario.Interaccion.Rompible.Reventar(caja, impacto, n);
        }
    }
}
