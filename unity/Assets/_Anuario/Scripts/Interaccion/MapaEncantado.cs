using System.Collections.Generic;
using Anuario.Juego;
using UnityEngine;
using Anuario.Interfaz;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Mapa encantado en el marco gótico de la galería (la sala que estaba vacía). Se pone solo al cargar la sala sobre el
    /// objeto Marco_Gotico_Galeria: dentro del marco aparece un pergamino con el plano de la mazmorra y una luz tenue.
    /// Con E la cámara se acerca y se abre el mapa en grande, que se dibuja con las salas de verdad (las cajas de las sondas
    /// de reflejos de cada sala) y marca dónde estás, el atril, la bola, el elfo, los cofres con páginas y cuántas llaves
    /// faltan en cada jaula. Durante la visión de la bola de cristal también marca cada llave que falta.
    /// </summary>
    public class MapaEncantado : InteractuableConFoco
    {
        private static readonly string[] Modulos = { "Vestibulo", "Claustro", "Galeria", "Gryffindor", "Hufflepuff", "Ravenclaw", "Slytherin", "SalaComun", "Criptas" };
        private static readonly Dictionary<string, string> Nombres = new Dictionary<string, string> {
            { "Vestibulo", "Vestíbulo" }, { "Claustro", "Claustro" }, { "Galeria", "Galería" }, { "Gryffindor", "Gryffindor" },
            { "Hufflepuff", "Hufflepuff" }, { "Ravenclaw", "Ravenclaw" }, { "Slytherin", "Slytherin" }, { "SalaComun", "Sala común" }, { "Criptas", "Criptas" } };
        private static readonly Dictionary<string, string> NombresIngles = new Dictionary<string, string> {
            { "Vestibulo", "Vestibule" }, { "Claustro", "Cloister" }, { "Galeria", "Gallery" }, { "Gryffindor", "Gryffindor" },
            { "Hufflepuff", "Hufflepuff" }, { "Ravenclaw", "Ravenclaw" }, { "Slytherin", "Slytherin" }, { "SalaComun", "Common room" }, { "Criptas", "Crypts" } };

        private Vector3 centro, frente;
        private float tam;
        private float k;
        private Texture2D fondo;
        private Rect mundo;                           // x, z del plano
        private readonly List<KeyValuePair<Rect, string>> salas = new List<KeyValuePair<Rect, string>>();
        private GUIStyle etiqueta, rotulo, leyenda;

        public override string Aviso => Idioma.T("E - Mirar el mapa encantado", "E - Look at the enchanted map");
        protected override Vector3 PuntoFoco => centro;
        protected override Vector3 PosicionCamara => centro + frente * Mathf.Clamp(tam * 1.6f, 1.1f, 2.4f);

        // ------------------------------------------------------------------ se pone solo en el marco de la galería
        /// <summary>Coloca el mapa al arrancar y cada vez que se carga una escena.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void AlCargar()
        {
            UnityEngine.SceneManagement.SceneManager.sceneLoaded -= AlCargarEscena;
            UnityEngine.SceneManagement.SceneManager.sceneLoaded += AlCargarEscena;
            Poner();
        }

        /// <summary>Prepara la escena recién cargada.</summary>
        private static void AlCargarEscena(UnityEngine.SceneManagement.Scene s, UnityEngine.SceneManagement.LoadSceneMode m) => Poner();

        /// <summary>Coloca el mapa en la escena si falta.</summary>
        private static void Poner()
        {
            var go = GameObject.Find("Marco_Gotico_Galeria");
            if (go != null && go.GetComponent<MapaEncantado>() == null) go.AddComponent<MapaEncantado>();
        }

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            // caja del marco y lado que da a la sala (el que tiene más sitio libre delante)
            var rs = GetComponentsInChildren<Renderer>();
            var b = rs.Length > 0 ? rs[0].bounds : new Bounds(transform.position, Vector3.one);
            foreach (var r in rs) b.Encapsulate(r.bounds);
            centro = b.center; tam = Mathf.Max(b.extents.x, b.extents.y, b.extents.z);
            float mejor = -1f; frente = -transform.forward;
            // el marco es plano en su eje Z local: el frente es +Z o -Z (el lado con sala delante, no la pared)
            var dirs = new[] { transform.forward, -transform.forward };
            foreach (var d0 in dirs)
            {
                var d = new Vector3(d0.x, 0f, d0.z).normalized; if (d.sqrMagnitude < 0.5f) continue;
                float libre = 12f;
                foreach (var h in Physics.RaycastAll(transform.TransformPoint(new Vector3(0f, 0.93f, -0.186f)), d, 12f, ~0, QueryTriggerInteraction.Ignore))
                    if (!h.transform.IsChildOf(transform) && h.distance < libre) libre = h.distance;
                if (libre > mejor) { mejor = libre; frente = d; }
            }
            var s = transform.lossyScale.x == 0f ? 1f : Mathf.Abs(transform.lossyScale.x);
            CrearVolumen(transform.InverseTransformPoint(centro), Vector3.one * tam * 2f / s);

            CrearPlano();
            // pergamino dentro del hueco del marco: en el modelo (KIT_Pieza_Marco_Gotico) el hueco rectangular va de
            // x -0.45 a 0.45 y de y 0.34 a 1.52, a media profundidad (z -0.186); el arco de arriba queda libre
            var hueco = transform.TransformPoint(new Vector3(0f, 0.93f, -0.186f));
            var esc3 = transform.lossyScale;
            float aw = 0.84f * Mathf.Abs(esc3.x), ah = 1.12f * Mathf.Abs(esc3.y);
            if (aw < 0.05f || ah < 0.05f) { hueco = centro; aw = ah = tam; }
            var q = GameObject.CreatePrimitive(PrimitiveType.Quad); DestroyImmediate(q.GetComponent<Collider>());
            q.name = "Pergamino_Mapa"; q.transform.SetParent(transform, true);
            q.transform.position = hueco; centro = hueco; tam = Mathf.Max(aw, ah) * 0.5f;
            // plano clásico: norte (+Z) arriba y este (+X) a la derecha, igual que el mapa grande en pantalla
            q.transform.rotation = Quaternion.LookRotation(-frente, Vector3.up);
            float aspecto = mundo.width / Mathf.Max(0.01f, mundo.height);   // ancho/alto de la textura
            float qw, qh;   // tamaño en la pared, encajado en el hueco sin deformar el plano
            if (aspecto > aw / ah) { qw = aw; qh = aw / aspecto; } else { qh = ah; qw = ah * aspecto; }
            q.transform.localScale = Vector3.one;
            var ls = q.transform.lossyScale;
            q.transform.localScale = new Vector3(qw / Mathf.Max(1e-4f, ls.x), qh / Mathf.Max(1e-4f, ls.y), 1f);
            var m = new Material(Anuario.Ambiente.ShadersJuego.Unlit);
            m.SetTexture("_BaseMap", fondo); m.SetColor("_BaseColor", new Color(0.8f, 0.74f, 0.64f));
            var qr = q.GetComponent<Renderer>(); qr.sharedMaterial = m; qr.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
            var luz = new GameObject("Luz_Mapa").AddComponent<Light>();
            luz.transform.SetParent(transform, true); luz.transform.position = centro + frente * 0.7f + Vector3.up * 0.3f;
            luz.type = LightType.Point; luz.color = new Color(1f, 0.78f, 0.5f); luz.range = 2.5f; luz.intensity = 0.7f; luz.shadows = LightShadows.None;
        }

        protected override void AlAvanzar(float v) => k = v;

        // ------------------------------------------------------------------ plano de la mazmorra
        /// <summary>Devuelve el módulo de la mazmorra al que pertenece un objeto.</summary>
        private static string ModuloDe(Transform t)
        {
            for (var p = t; p != null; p = p.parent)
                foreach (var m in Modulos) if (p.name == m || p.name.StartsWith("MOD_" + m)) return m;
            return null;
        }

        /// <summary>
        /// Plano visto desde arriba: la huella de las piezas de cada sala y de cada pasillo (objetos Sala_* y Pasillo_*),
        /// así se ven las uniones entre zonas. Se rellena una máscara del suelo y se entinta su borde.
        /// </summary>
        private void CrearPlano()
        {
            var piezas = new List<KeyValuePair<Bounds, string>>();
            foreach (var r in FindObjectsByType<Renderer>(FindObjectsSortMode.None))
            {
                // las salas y pasillos son modelos: el renderer es un hijo, el nombre Sala_*/Pasillo_* lo lleva un padre
                string n = null;
                for (var p = r.transform; p != null; p = p.parent)
                    if (p.name.StartsWith("Sala_") || p.name.StartsWith("Pasillo_")) { n = p.name; break; }
                if (n == null || n.Contains("SinSombra")) continue;
                var b = r.bounds;
                if (b.size.x * b.size.z < 0.5f) continue;
                piezas.Add(new KeyValuePair<Bounds, string>(b, ModuloDe(r.transform)));
            }
            if (piezas.Count == 0)   // sin piezas con nombre: las cajas de las sondas de reflejos
                foreach (var s in FindObjectsByType<ReflectionProbe>(FindObjectsSortMode.None))
                    piezas.Add(new KeyValuePair<Bounds, string>(new Bounds(s.transform.position + s.center, s.size), ModuloDe(s.transform)));
            bool hay = false; Rect total = default;
            var porModulo = new Dictionary<string, Rect>();
            foreach (var kv in piezas)
            {
                var b = kv.Key; var r = Rect.MinMaxRect(b.min.x, b.min.z, b.max.x, b.max.z);
                total = hay ? Unir(total, r) : r; hay = true;
                if (kv.Value != null) porModulo[kv.Value] = porModulo.TryGetValue(kv.Value, out var m) ? Unir(m, r) : r;
            }
            if (!hay) total = new Rect(transform.position.x - 20f, transform.position.z - 20f, 40f, 40f);
            mundo = new Rect(total.x - 2f, total.y - 2f, total.width + 4f, total.height + 4f);
            salas.Clear();
            foreach (var kv in porModulo) salas.Add(new KeyValuePair<Rect, string>(kv.Value, kv.Key));

            int W = 768, H = Mathf.Clamp(Mathf.RoundToInt(W * mundo.height / Mathf.Max(1f, mundo.width)), 192, 1280);
            var suelo = new bool[W * H];
            foreach (var kv in piezas)
            {
                var b = kv.Key;
                int x0 = Mathf.Clamp(Mathf.FloorToInt((b.min.x - mundo.x) / mundo.width * W), 0, W), x1 = Mathf.Clamp(Mathf.CeilToInt((b.max.x - mundo.x) / mundo.width * W), 0, W);
                int y0 = Mathf.Clamp(Mathf.FloorToInt((b.min.z - mundo.y) / mundo.height * H), 0, H), y1 = Mathf.Clamp(Mathf.CeilToInt((b.max.z - mundo.y) / mundo.height * H), 0, H);
                for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) suelo[y * W + x] = true;
            }
            fondo = new Texture2D(W, H, TextureFormat.RGBA32, true) { name = "Mapa_Mazmorra", wrapMode = TextureWrapMode.Clamp };
            var px = new Color[W * H];
            var papel = new Color(0.86f, 0.77f, 0.6f); var piso = new Color(0.7f, 0.58f, 0.4f); var tinta = new Color(0.22f, 0.13f, 0.06f);
            const int g = 2;   // grosor del muro en píxeles
            for (int y = 0; y < H; y++)
                for (int x = 0; x < W; x++)
                {
                    float n = Mathf.PerlinNoise(x * 0.025f, y * 0.025f) * 0.12f + Mathf.PerlinNoise(x * 0.18f, y * 0.18f) * 0.05f;
                    float bx = Mathf.Min(x, W - 1 - x) / (float)W, by = Mathf.Min(y, H - 1 - y) / (float)H;
                    float quemado = Mathf.Clamp01(1f - Mathf.Min(bx, by) * 16f);
                    var c = papel * (0.9f + n);
                    int i = y * W + x;
                    if (suelo[i])
                    {
                        bool borde = false;
                        for (int dy = -g; dy <= g && !borde; dy++)
                            for (int dx = -g; dx <= g && !borde; dx++)
                            {
                                int xx = x + dx, yy = y + dy;
                                if (xx < 0 || yy < 0 || xx >= W || yy >= H || !suelo[yy * W + xx]) borde = true;
                            }
                        // suelo con un rayado suave a 45° (como los planos antiguos)
                        float rayado = ((x + y) % 7 == 0) ? 0.93f : 1f;
                        c = borde ? tinta : piso * (0.92f + n) * rayado;
                    }
                    px[i] = Color.Lerp(c, new Color(0.28f, 0.17f, 0.08f), quemado * 0.75f);
                    px[i].a = 1f;
                }
            fondo.SetPixels(px); fondo.Apply();
        }

        /// <summary>Rectángulo que contiene a los dos indicados.</summary>
        private static Rect Unir(Rect a, Rect b) =>
            Rect.MinMaxRect(Mathf.Min(a.xMin, b.xMin), Mathf.Min(a.yMin, b.yMin), Mathf.Max(a.xMax, b.xMax), Mathf.Max(a.yMax, b.yMax));

        // ------------------------------------------------------------------ mapa en pantalla
        private Rect zona;
        /// <summary>Pasa un punto de la sala al mapa de la pantalla.</summary>
        private Vector2 APantalla(Vector3 p) =>
            new Vector2(zona.x + (p.x - mundo.x) / mundo.width * zona.width, zona.yMax - (p.z - mundo.y) / mundo.height * zona.height);

        /// <summary>Dibuja un punto en el mapa, con un texto opcional.</summary>
        private void Punto(Vector3 p, Color c, float tamano, string texto = null)
        {
            var s = APantalla(p);
            var col = GUI.color;
            GUI.color = new Color(c.r, c.g, c.b, c.a * k);
            GUI.DrawTexture(new Rect(s.x - tamano, s.y - tamano, tamano * 2f, tamano * 2f), Anuario.Ambiente.Efectos.Suave());
            GUI.DrawTexture(new Rect(s.x - tamano * 0.35f, s.y - tamano * 0.35f, tamano * 0.7f, tamano * 0.7f), Texture2D.whiteTexture);
            GUI.color = col;
            if (!string.IsNullOrEmpty(texto)) GUI.Label(new Rect(s.x - 90f, s.y + tamano * 0.6f, 180f, 26f), texto, etiqueta);
        }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            if (!Abierto || k < 0.02f || fondo == null) return;
            Anuario.Interfaz.EstiloUI.Empezar(Anuario.Interfaz.EstiloUI.Estilo.Pergamino);
            int h = Screen.height;
            if (etiqueta == null)
            {
                etiqueta = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.UpperCenter, fontSize = Mathf.Max(13, Mathf.RoundToInt(h * 0.017f)), richText = true };
                etiqueta.normal.textColor = new Color(0.22f, 0.12f, 0.05f);
                rotulo = new GUIStyle(etiqueta) { font = Anuario.Interfaz.EstiloUI.Cinzel, alignment = TextAnchor.MiddleCenter, fontSize = Mathf.Max(14, Mathf.RoundToInt(h * 0.022f)), fontStyle = FontStyle.Bold };
                rotulo.normal.textColor = new Color(0.3f, 0.17f, 0.07f, 0.85f);
                leyenda = new GUIStyle(etiqueta) { alignment = TextAnchor.MiddleCenter, wordWrap = true };
            }
            float maxW = Screen.width * 0.8f, maxH = h * 0.78f;
            float aspecto = mundo.width / Mathf.Max(1f, mundo.height);
            float w = Mathf.Min(maxW, maxH * aspecto), hh = w / aspecto;
            zona = new Rect((Screen.width - w) / 2f, h * 0.06f + (maxH - hh) / 2f, w, hh);
            var col = GUI.color;
            GUI.color = new Color(1f, 1f, 1f, k);
            Anuario.Interfaz.EstiloUI.Panel(new Rect(zona.x - 14, zona.y - 14, zona.width + 28, zona.height + 28), k);
            GUI.DrawTexture(zona, fondo);

            // nombres: uno por sala, en la más grande de cada módulo
            var mayor = new Dictionary<string, Rect>();
            foreach (var kv in salas)
                if (kv.Value != null && (!mayor.TryGetValue(kv.Value, out var r) || kv.Key.width * kv.Key.height > r.width * r.height)) mayor[kv.Value] = kv.Key;
            foreach (var kv in mayor)
            {
                var c = APantalla(new Vector3(kv.Value.center.x, 0f, kv.Value.center.y));
                GUI.Label(new Rect(c.x - 120f, c.y - 14f, 240f, 28f), (Idioma.Ingles ? NombresIngles : Nombres).TryGetValue(kv.Key, out var nom) ? nom : kv.Key, rotulo);
            }

            // rejas: las uniones entre alas; cerradas en rojo, abiertas en verde
            foreach (var rj in FindObjectsByType<Reja>(FindObjectsSortMode.None))
            {
                string nr = rj.name.StartsWith("Reja_") ? rj.name.Substring(5) : rj.name;
                bool ab = Progreso.RejaAbierta(nr);
                var s = APantalla(rj.transform.position);
                var colr = GUI.color;
                GUI.color = ab ? new Color(0.25f, 0.5f, 0.2f, 0.9f * k) : new Color(0.6f, 0.08f, 0.05f, 0.95f * k);
                GUI.DrawTexture(new Rect(s.x - 7f, s.y - 7f, 14f, 14f), Texture2D.whiteTexture);
                GUI.color = colr;
                if (!ab) GUI.Label(new Rect(s.x - 70f, s.y + 6f, 140f, 22f), Idioma.T("reja", "portcullis"), etiqueta);
            }

            var atril = FindAnyObjectByType<Atril>(); if (atril != null) Punto(atril.transform.position, new Color(0.75f, 0.55f, 0.2f), 9f, Idioma.T("Atril", "Lectern"));
            var bola = FindAnyObjectByType<BolaCristal>(); if (bola != null) Punto(bola.transform.position, new Color(0.3f, 0.5f, 0.95f), 9f, Idioma.T("Bola", "Ball"));
            Punto(transform.position, new Color(0.45f, 0.3f, 0.15f), 7f, Idioma.T("Mapa", "Map"));
            var elfo = FindAnyObjectByType<ElfoEncadenado>();
            if (elfo != null && Progreso.CadenasElfo > 0) Punto(elfo.transform.position, new Color(0.3f, 0.6f, 0.3f), 9f, Idioma.T($"Dobby ({Progreso.CadenasElfo} cadenas)", $"Dobby ({Progreso.CadenasElfo} chains)"));
            foreach (var p in FindObjectsByType<PaginaAnuario>(FindObjectsSortMode.None))
                if (p.Pendiente) Punto(p.transform.position, new Color(0.9f, 0.85f, 0.7f), 7f, Idioma.T("Página", "Page"));
            foreach (var j in FindObjectsByType<JaulaEmblema>(FindObjectsSortMode.None))
            {
                if (!Progreso.TryCasa(j.name, out var c) || Progreso.Colocado(c)) continue;
                string t = Progreso.EnMano(c) ? "" : Progreso.JaulaAbierta(c) ? Idioma.T("¡Emblema!", "Emblem!") : Idioma.T($"Llaves {Progreso.LlavesCaidas(c)}/{Progreso.LlavesTotal(c)}", $"Keys {Progreso.LlavesCaidas(c)}/{Progreso.LlavesTotal(c)}");
                if (t != "") Punto(j.transform.position, new Color(0.85f, 0.65f, 0.25f), 8f, t);
            }
            if (Progreso.Vision)
                foreach (var l in LlaveAlada.Todas)
                    if (l != null && l.Pendiente) Punto(l.transform.position, new Color(0.4f, 0.6f, 1f, 0.9f), 6f);

            // el jugador: punto rojo y hacia dónde mira
            var cam = Camera.main;
            var jug = FindAnyObjectByType<Anuario.Jugador.ControladorPrimeraPersona>();
            if (jug != null)
            {
                var fw = jug.transform.forward; fw.y = 0f;
                for (int i = 1; i <= 3; i++) Punto(jug.transform.position + fw.normalized * i * 1.2f, new Color(0.7f, 0.1f, 0.08f, 0.6f), 3f);
                Punto(jug.transform.position, new Color(0.75f, 0.1f, 0.08f), 8f, Idioma.T("Tú", "You"));
            }

            GUI.color = new Color(1f, 1f, 1f, k);
            string ley = Progreso.Vision
                ? Idioma.T($"<i>La visión de la bola señala las llaves que faltan ({Mathf.CeilToInt(Progreso.VisionQueda)} s).</i>   ·   E / Esc cerrar", $"<i>The ball's vision points out the missing keys ({Mathf.CeilToInt(Progreso.VisionQueda)} s).</i>   ·   E / Esc close")
                : Idioma.T("<i>Mira la bola de cristal de la torre y el mapa marcará cada llave.</i>   ·   E / Esc cerrar", "<i>Look into the crystal ball in the tower and the map will mark every key.</i>   ·   E / Esc close");
            GUI.Label(new Rect(zona.x, zona.yMax + 16, zona.width, 30f), ley, leyenda);
            GUI.color = col;
        }
    }
}
