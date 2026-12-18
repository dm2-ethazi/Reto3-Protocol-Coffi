using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text;
using Anuario.Jugador;
using UnityEditor;
using UnityEngine;

namespace Anuario.Herramientas
{
    /// <summary>
    /// Comprobaciones de la escena Sala (menú Anuario):
    ///  - Comprobar apoyos: mide con raycasts contra las colisiones reales la distancia de cada objeto del decorado
    ///    a la superficie donde se apoya (muro, suelo o techo). Lanza rayos desde los vértices más traseros
    ///    (o más bajos/altos) de sus mallas, lo apunta en la consola y selecciona los que flotan o se hunden
    ///    más de 2 cm para recolocarlos a mano.
    ///  - Preparar escena: marca la arquitectura como estática y hornea la oclusión. Pásalo después de mover
    ///    muros o salas a mano.
    ///  - Medir rendimiento (en Play): recorre las salas con la cámara del jugador con el preajuste Media,
    ///    apunta triángulos, batches y FPS desde varios puntos y direcciones, y guarda informe y capturas en _capturas.
    /// </summary>
    public static class ComprobacionesSala
    {
        private const float Tolerancia = 0.02f;   // 2 cm
        private static readonly CultureInfo Inv = CultureInfo.InvariantCulture;

        private static string Raiz => Path.GetFullPath(Path.Combine(Application.dataPath, ".."));
        private static string Capturas => Path.Combine(Raiz, "_capturas");

        // nombre del objeto -> dónde se apoya. Lo que no está aquí se apoya en el suelo.
        private static readonly string[] Pared = { "Antorcha", "Retrato", "Estandarte", "Emblema", "Tapiz", "Estanteria", "Estante" };
        private static readonly string[] Techo = { "Cadenas" };
        private static readonly string[] ParedYSuelo = { "Estanteria", "Estante", "Armero", "Alacena" };   // muebles de pie contra el muro
        private static readonly string[] SinMedir = { "Candelabro_Central", "Candelabro_Torre", "Reja", "Fuego", "Chimenea", "Armero", "Utensilios", "Emblema", "Sello", "Escombros_Rompibles", "Raices", "Marco_Gotico", "Alacena", "Estante_Venenos", "Llave_", "Jaula_", "Elfo", "Salida_Cripta", "Pagina_" };   // cuelgan de una cadena / va en su hueco / sin malla / chimenea y armero: su base hueca da lecturas falsas / alacena y estante de venenos: la mediana mezcla zócalo y muro (comprobados a mano) / utensilios: colgados del muro

        /// <summary>Superficie en la que se apoya un objeto.</summary>
        private enum Apoyo { Suelo, Pared, Techo }

        /// <summary>Resultado de medir un objeto de la sala.</summary>
        private struct Medida
        {
            public string zona, nombre; public Apoyo apoyo; public float hueco; public int rayos, aciertos; public GameObject go;
        }

        // ------------------------------------------------------------------ preparar escena
        private const string RutaSala = "Assets/_Anuario/Escenas/Sala.unity";

        /// <summary>Marca como estática la arquitectura (los hijos de cada "Arquitectura"), quita la sombra a las
        /// mallas *_SinSombra y hornea la oclusión (Umbra) para que no se dibujen las salas tapadas por los muros.
        /// Trabaja sobre Sala.unity (la abre si no lo está, preguntando antes por los cambios sin guardar) y la guarda.</summary>
        [MenuItem("Anuario/Preparar escena (estáticos y oclusión)")]
        public static void PrepararEscena()
        {
            var escena = UnityEngine.SceneManagement.SceneManager.GetActiveScene();
            if (escena.path != RutaSala)
            {
                if (!UnityEditor.SceneManagement.EditorSceneManager.SaveCurrentModifiedScenesIfUserWantsTo()) return;
                escena = UnityEditor.SceneManagement.EditorSceneManager.OpenScene(RutaSala);
            }
            int n = 0;
            const StaticEditorFlags estatico = StaticEditorFlags.OccluderStatic | StaticEditorFlags.OccludeeStatic |
                                               StaticEditorFlags.BatchingStatic | StaticEditorFlags.ReflectionProbeStatic;
            foreach (var arq in Object.FindObjectsByType<Transform>(FindObjectsSortMode.None).Where(t => t.name == "Arquitectura"))
                foreach (var r in arq.GetComponentsInChildren<MeshRenderer>(true))
                {
                    // la suciedad y el agua son transparentes: no tapan nada
                    bool tapa = !r.name.StartsWith("SM_Suciedad") && !r.name.StartsWith("SM_Agua") && !r.name.StartsWith("SM_Charcos");
                    GameObjectUtility.SetStaticEditorFlags(r.gameObject, tapa ? estatico : estatico & ~StaticEditorFlags.OccluderStatic);
                    // bóvedas y suelos (mallas *_SinSombra): reciben sombras pero no las proyectan
                    if (r.name.Contains("_SinSombra")) r.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
                    n++;
                }
            StaticOcclusionCulling.smallestOccluder = 1.0f;
            StaticOcclusionCulling.smallestHole = 0.2f;
            StaticOcclusionCulling.backfaceThreshold = 100f;
            bool ok = StaticOcclusionCulling.Compute();
            UnityEditor.SceneManagement.EditorSceneManager.SaveScene(escena);
            Debug.Log($"[Sala] {n} mallas de arquitectura estáticas; oclusión {(ok ? "horneada" : "NO horneada")}.");
        }

        // ------------------------------------------------------------------ apoyos
        /// <summary>Mide los apoyos de los objetos de la sala e informa de los que flotan o se hunden.</summary>
        [MenuItem("Anuario/Comprobar apoyos")]
        public static void ComprobarApoyos()
        {
            Physics.SyncTransforms();
            var medidas = new List<Medida>();
            foreach (var deco in Object.FindObjectsByType<Transform>(FindObjectsSortMode.None).Where(t => t.name == "Decorado"))
            {
                string zona = deco.parent != null ? deco.parent.name : "?";
                foreach (Transform hijo in deco)
                {
                    if (SinMedir.Any(s => hijo.name.StartsWith(s))) continue;
                    foreach (var apoyo in TiposDe(hijo.name))
                    {
                        var m = Medir(hijo.gameObject, zona, apoyo);
                        if (m.rayos > 0) medidas.Add(m);
                    }
                }
            }
            medidas.Sort((a, b) => Mathf.Abs(b.hueco).CompareTo(Mathf.Abs(a.hueco)));

            var informe = new StringBuilder();
            int malos = 0;
            var seleccion = new List<Object>();
            for (int i = 0; i < medidas.Count; i++)
            {
                var m = medidas[i];
                bool brota = m.nombre.StartsWith("Cristales") || m.nombre.StartsWith("Hongos");   // salen del suelo a propósito
                bool mal = !brota && (m.aciertos == 0 || Mathf.Abs(m.hueco) > Tolerancia);
                if (mal) { malos++; seleccion.Add(m.go); }
                if (mal) informe.AppendLine($"{m.zona}/{m.nombre} ({m.apoyo}): " +
                    (m.aciertos == 0 ? "sin superficie detrás (no toca nada en 0,6 m)" : $"hueco {m.hueco * 100f:0.0} cm"));
            }
            Selection.objects = seleccion.ToArray();   // los que hay que recolocar, ya seleccionados en la jerarquía
            Debug.Log($"[Apoyos] {medidas.Count} objetos medidos, {malos} fuera de ±{Tolerancia * 100f:0} cm (quedan seleccionados).\n{informe}");

            // capturas de cerca de los peores y de algunas antorchas
            string dir = Path.Combine(Capturas, "apoyos"); Directory.CreateDirectory(dir);
            foreach (var m in medidas.Take(6).Concat(medidas.Where(x => x.nombre.StartsWith("Antorcha")).Take(3)).Distinct())
                CapturarCerca(m, Path.Combine(dir, $"{m.zona}_{m.nombre}.png"));
        }

        /// <summary>Superficies admitidas para un objeto según su nombre.</summary>
        private static IEnumerable<Apoyo> TiposDe(string nombre)
        {
            if (nombre.Contains("Volcada")) yield return Apoyo.Suelo;   // estanteria tirada en el suelo
            else if (ParedYSuelo.Any(p => nombre.StartsWith(p))) { yield return Apoyo.Pared; yield return Apoyo.Suelo; }
            else if (Pared.Any(p => nombre.StartsWith(p))) yield return Apoyo.Pared;
            else if (Techo.Any(p => nombre.StartsWith(p))) yield return Apoyo.Techo;
            else yield return Apoyo.Suelo;
        }

        /// <summary>
        /// Hueco = distancia mediana, a lo largo de la dirección de apoyo, entre los vértices del objeto y la primera
        /// colisión que no es suya. Positivo: flota/está separado. Negativo: se mete en la superficie.
        /// </summary>
        private static Medida Medir(GameObject go, string zona, Apoyo apoyo)
        {
            var m = new Medida { zona = zona, nombre = go.name, apoyo = apoyo, hueco = float.MaxValue, go = go };
            Vector3 dir = m.apoyo == Apoyo.Pared ? go.transform.forward : m.apoyo == Apoyo.Techo ? Vector3.up : Vector3.down;
            var propios = new HashSet<Collider>(go.GetComponentsInChildren<Collider>(true));
            var verts = new List<Vector3>();
            foreach (var mf in go.GetComponentsInChildren<MeshFilter>())
            {
                var r = mf.GetComponent<MeshRenderer>();
                if (mf.sharedMesh == null || r == null || !r.enabled || mf.name == "Colision") continue;
                var mt = mf.transform.localToWorldMatrix;
                foreach (var v in mf.sharedMesh.vertices) verts.Add(mt.MultiplyPoint3x4(v));
            }
            if (verts.Count == 0) return m;
            // los 5 % de vértices más avanzados hacia la superficie (mínimo 40): son los que pueden tocarla
            var orden = verts.OrderByDescending(v => Vector3.Dot(v, dir)).Take(Mathf.Max(40, verts.Count / 20)).ToList();
            const float atras = 0.3f, alcance = 0.6f;
            var hits = new RaycastHit[16];
            var huecos = new List<float>();
            foreach (var v in orden)
            {
                m.rayos++;
                int n = Physics.RaycastNonAlloc(v - dir * atras, dir, hits, atras + alcance, ~0, QueryTriggerInteraction.Ignore);
                float mejor = float.MaxValue;
                for (int i = 0; i < n; i++)
                    if (!propios.Contains(hits[i].collider) && hits[i].distance < mejor) mejor = hits[i].distance;
                if (mejor == float.MaxValue) continue;
                m.aciertos++;
                huecos.Add(mejor - atras);
            }
            // mediana y no minimo: un mueble pegado al muro pisa el zocalo con la trasera; con el minimo parecia
            // hundido 30 cm, se subia y quedaba flotando por delante
            if (m.aciertos == 0) m.hueco = 0f;
            else { huecos.Sort(); m.hueco = huecos[huecos.Count / 2]; }
            return m;
        }

        /// <summary>Guarda una imagen de cerca del objeto medido.</summary>
        private static void CapturarCerca(Medida m, string ruta)
        {
            var b = new Bounds(m.go.transform.position, Vector3.zero);
            foreach (var r in m.go.GetComponentsInChildren<Renderer>()) b.Encapsulate(r.bounds);
            Vector3 frente = m.apoyo == Apoyo.Pared ? -m.go.transform.forward : (m.go.transform.forward * -1f + Vector3.up * 0.3f).normalized;
            // de lado (45°) para que se vea el hueco con el muro o el suelo
            Vector3 vista = Quaternion.AngleAxis(50f, Vector3.up) * frente;
            float dist = Mathf.Max(1.2f, b.extents.magnitude * 2.2f);
            Capturar(b.center + vista * dist + Vector3.up * 0.15f, Quaternion.LookRotation(b.center - (b.center + vista * dist), Vector3.up), ruta, 50f);
        }

        /// <summary>Guarda una captura de la escena desde la posición indicada.</summary>
        private static void Capturar(Vector3 pos, Quaternion rot, string ruta, float fov = 60f, bool luz = false)
        {
            var go = new GameObject("CamaraCaptura") { hideFlags = HideFlags.HideAndDontSave };
            var cam = go.AddComponent<Camera>();
            var principal = Camera.main;
            if (principal != null) cam.CopyFrom(principal);
            cam.transform.SetPositionAndRotation(pos, rot);
            cam.fieldOfView = fov; cam.nearClipPlane = 0.03f;
            if (luz)   // luz de relleno para ver el modelo en la penumbra de la mazmorra
            {
                var l = go.AddComponent<Light>(); l.type = LightType.Point; l.range = 12f; l.intensity = 3f; l.color = new Color(1f, 0.92f, 0.82f);
            }
            var rt = RenderTexture.GetTemporary(1600, 900, 24);
            cam.targetTexture = rt;
            cam.Render();
            var prev = RenderTexture.active; RenderTexture.active = rt;
            var tex = new Texture2D(rt.width, rt.height, TextureFormat.RGB24, false);
            tex.ReadPixels(new Rect(0, 0, rt.width, rt.height), 0, 0); tex.Apply();
            RenderTexture.active = prev;
            File.WriteAllBytes(ruta, tex.EncodeToPNG());
            cam.targetTexture = null; RenderTexture.ReleaseTemporary(rt);
            Object.DestroyImmediate(tex); Object.DestroyImmediate(go);
        }

        // ------------------------------------------------------------------ fichas de modelos
        /// <summary>Una captura de frente de cada tipo de objeto del decorado (el primero de cada prefab), en
        /// _capturas/modelos, para revisar escala y estilo.</summary>
        [MenuItem("Anuario/Fichas de modelos")]
        public static void FichasModelos()
        {
            string dir = Path.Combine(Capturas, "modelos"); Directory.CreateDirectory(dir);
            var vistos = new HashSet<string>();
            foreach (var deco in Object.FindObjectsByType<Transform>(FindObjectsSortMode.None).Where(t => t.name == "Decorado"))
                foreach (Transform hijo in deco)
                {
                    var origen = PrefabUtility.GetCorrespondingObjectFromSource(hijo.gameObject);
                    string clave = origen != null ? origen.name : hijo.name;
                    if (!vistos.Add(clave)) continue;
                    var b = new Bounds(hijo.position, Vector3.zero);
                    foreach (var r in hijo.GetComponentsInChildren<Renderer>()) if (!(r is ParticleSystemRenderer)) b.Encapsulate(r.bounds);
                    Vector3 frente = -hijo.forward;
                    float dist = Mathf.Max(1.5f, b.extents.magnitude * 2.4f);
                    Vector3 pos = b.center + (Quaternion.AngleAxis(25f, Vector3.up) * frente) * dist + Vector3.up * (0.25f * dist);
                    Capturar(pos, Quaternion.LookRotation(b.center - pos, Vector3.up), Path.Combine(dir, $"{clave}__{b.size.x:0.00}x{b.size.y:0.00}x{b.size.z:0.00}.png"), 45f, true);
                }
            Debug.Log($"[Fichas] {vistos.Count} capturas en {dir}");
        }

        // ------------------------------------------------------------------ rendimiento
        /// <summary>Punto de la sala desde el que se mide el rendimiento o se toma una captura.</summary>
        private class Muestra { public string sala; public Vector3 pos; public float yaw, pitch; public bool fps, captura; }
        private static List<Muestra> muestras;
        private static int paso, esperaHasta, framesFps;
        private static float tiempoFps, peorFrame;
        // tiempo de GPU por frame: no depende de que Unity tenga el foco (el editor sin foco se ralentiza y falsea los FPS)
        private static double gpuSuma; private static int gpuN; private static float gpuPeor;
        private static readonly FrameTiming[] tiempos = new FrameTiming[1];
        private static StringBuilder csv;
        private static string carpeta;
        private static ControladorPrimeraPersona jugador;
        private static CharacterController cc;
        private static Transform camara;
        private static Anuario.Juego.AjustesJuego.Valores calidadAnterior;
        private static bool fondoAnterior;
        private static readonly Dictionary<string, (int maxTri, string donde, float peorFps, float sumaFps, int nFps, float sumaGpu, float peorGpu)> resumen = new();

        /// <summary>Mide el rendimiento de la sala desde varios puntos.</summary>
        [MenuItem("Anuario/Medir rendimiento (Play)")]
        public static void MedirRendimiento()
        {
            if (!EditorApplication.isPlaying) { Debug.LogError("[Rendimiento] Entra en Play antes de medir."); return; }
            jugador = Object.FindFirstObjectByType<ControladorPrimeraPersona>();
            if (jugador == null || Camera.main == null) { Debug.LogError("[Rendimiento] No encuentro el Jugador o la cámara principal."); return; }
            cc = jugador.GetComponent<CharacterController>(); camara = Camera.main.transform;
            jugador.Bloqueado = true; cc.enabled = false;
            calidadAnterior = Anuario.Juego.AjustesJuego.Actual.Copia();
            // sin esto el juego se pausa cuando Unity no tiene el foco (Run In Background está desactivado en el proyecto)
            fondoAnterior = Application.runInBackground; Application.runInBackground = true;
            // se mide con el preajuste Media (el de los PCs del aula), sin guardarlo en los ajustes del jugador
            var media = Anuario.Juego.AjustesJuego.DePreajuste(Anuario.Juego.AjustesJuego.Preajuste.Media, Anuario.Juego.AjustesJuego.Actual);
            media.vsync = false; media.limiteFps = Anuario.Juego.AjustesJuego.LimitesFps.Length - 1;   // sin límite de FPS: si no, todo sale a 60
            Anuario.Juego.AjustesJuego.Aplicar(media, guardar: false);

            muestras = new List<Muestra>();
            foreach (var sonda in Object.FindObjectsByType<ReflectionProbe>(FindObjectsSortMode.None).OrderBy(s => s.name + s.transform.position.x))
            {
                string sala = sonda.transform.parent != null && sonda.transform.parent.parent != null ? sonda.transform.parent.parent.name : sonda.name;
                Vector3 c = sonda.transform.position; Vector3 t = sonda.size * 0.5f;
                var puntos = new List<Vector3> { c };
                foreach (var (sx, sz) in new[] { (-0.6f, -0.6f), (0.6f, -0.6f), (0.6f, 0.6f), (-0.6f, 0.6f) })
                    puntos.Add(c + new Vector3(t.x * sx, 0f, t.z * sz));
                bool primero = true;
                for (int k = 0; k < puntos.Count; k++)
                {
                    // suelo bajo el punto (salta los que caen dentro de un pilar o de un derrumbe)
                    if (!Physics.Raycast(puntos[k] + Vector3.up * 2f, Vector3.down, out var h, 12f, ~0, QueryTriggerInteraction.Ignore)) continue;
                    if (Physics.CheckCapsule(h.point + Vector3.up * 0.4f, h.point + Vector3.up * 1.6f, 0.3f, ~0, QueryTriggerInteraction.Ignore)) continue;
                    Vector3 ojo = h.point + Vector3.up * 1.65f;
                    for (int a = 0; a < 8; a++)
                        foreach (float p in new[] { 0f, -25f })
                            muestras.Add(new Muestra { sala = sala, pos = ojo, yaw = a * 45f, pitch = p, fps = primero && p == 0f, captura = primero && p == 0f && a % 4 == 1 });
                    primero = false;   // FPS y capturas en el primer punto libre de la sala (el centro si no está ocupado)
                }
            }
            carpeta = Path.Combine(Capturas, "rendimiento_" + System.DateTime.Now.ToString("yyyyMMdd_HHmm"));
            Directory.CreateDirectory(carpeta);
            csv = new StringBuilder("sala;x;y;z;yaw;pitch;triangulos;vertices;batches;setpass;fps_medio;fps_peor;gpu_ms\n");
            resumen.Clear();
            paso = -1; Siguiente();
            EditorApplication.update += Avanzar;
            Debug.Log($"[Rendimiento] {muestras.Count} vistas con gráficos {Anuario.Juego.AjustesJuego.Actual.preajuste}…");
        }

        /// <summary>Pasa al siguiente punto de medida.</summary>
        private static void Siguiente()
        {
            paso++;
            if (paso >= muestras.Count) { Terminar(); return; }
            var s = muestras[paso];
            jugador.transform.SetPositionAndRotation(s.pos - Vector3.up * 1.65f, Quaternion.Euler(0f, s.yaw, 0f));
            camara.localRotation = Quaternion.Euler(s.pitch, 0f, 0f);
            esperaHasta = Time.frameCount + 3; framesFps = 0; tiempoFps = 0f; peorFrame = 0f; gpuSuma = 0; gpuN = 0; gpuPeor = 0f;
        }

        /// <summary>Avanza la medición en cada paso del editor.</summary>
        private static void Avanzar()
        {
            if (!EditorApplication.isPlaying) { EditorApplication.update -= Avanzar; Application.runInBackground = fondoAnterior; return; }
            if (Time.frameCount < esperaHasta) return;
            var s = muestras[paso];
            if (s.fps && framesFps < 60)
            {
                if (Time.frameCount > esperaHasta + framesFps) {
                    framesFps++; tiempoFps += Time.unscaledDeltaTime; peorFrame = Mathf.Max(peorFrame, Time.unscaledDeltaTime);
                    FrameTimingManager.CaptureFrameTimings();
                    if (FrameTimingManager.GetLatestTimings(1, tiempos) > 0 && tiempos[0].gpuFrameTime > 0.5)
                    { gpuSuma += tiempos[0].gpuFrameTime; gpuN++; gpuPeor = Mathf.Max(gpuPeor, (float)tiempos[0].gpuFrameTime); }
                }
                return;
            }
            int tri = UnityStats.triangles, ver = UnityStats.vertices, bat = UnityStats.batches, sp = UnityStats.setPassCalls;
            float fpsMedio = framesFps > 0 ? framesFps / tiempoFps : 0f, fpsPeor = peorFrame > 0 ? 1f / peorFrame : 0f;
            float gpuMedio = gpuN > 0 ? (float)(gpuSuma / gpuN) : 0f;
            csv.Append(string.Join(";", s.sala, s.pos.x.ToString("0.0", Inv), s.pos.y.ToString("0.0", Inv), s.pos.z.ToString("0.0", Inv),
                s.yaw.ToString(Inv), s.pitch.ToString(Inv), tri, ver, bat, sp, fpsMedio.ToString("0.0", Inv), fpsPeor.ToString("0.0", Inv), gpuMedio.ToString("0.0", Inv))).Append('\n');
            resumen.TryGetValue(s.sala, out var r);
            if (tri > r.maxTri) { r.maxTri = tri; r.donde = $"({s.pos.x:0.0}, {s.pos.z:0.0}) yaw {s.yaw} pitch {s.pitch}"; }
            if (s.fps) { r.peorFps = r.nFps == 0 ? fpsMedio : Mathf.Min(r.peorFps, fpsMedio); r.sumaFps += fpsMedio; r.nFps++; r.sumaGpu += gpuMedio; r.peorGpu = Mathf.Max(r.peorGpu, gpuMedio); }
            resumen[s.sala] = r;
            if (s.captura) ScreenCapture.CaptureScreenshot(Path.Combine(carpeta, $"{s.sala}_yaw{s.yaw:0}.png"));
            Siguiente();
        }

        /// <summary>Cierra la medición y muestra los resultados.</summary>
        private static void Terminar()
        {
            EditorApplication.update -= Avanzar;
            var txt = new StringBuilder($"Gráficos: {Anuario.Juego.AjustesJuego.Actual.preajuste}  ({muestras.Count} vistas)\n");
            foreach (var kv in resumen.OrderBy(k => k.Key))
                txt.AppendLine($"{kv.Key}: máx {kv.Value.maxTri:N0} triángulos en {kv.Value.donde}; FPS medio {(kv.Value.nFps > 0 ? kv.Value.sumaFps / kv.Value.nFps : 0):0} (peor dirección {kv.Value.peorFps:0}); GPU medio {(kv.Value.nFps > 0 ? kv.Value.sumaGpu / kv.Value.nFps : 0):0.0} ms (peor {kv.Value.peorGpu:0.0} ms)");
            File.WriteAllText(Path.Combine(carpeta, "rendimiento.csv"), csv.ToString());
            File.WriteAllText(Path.Combine(carpeta, "resumen.txt"), txt.ToString());
            Anuario.Juego.AjustesJuego.Aplicar(calidadAnterior, guardar: false);
            Application.runInBackground = fondoAnterior;
            cc.enabled = true; jugador.Bloqueado = false;
            Debug.Log("[Rendimiento] Terminado: " + carpeta + "\n" + txt);
        }
    }
}
