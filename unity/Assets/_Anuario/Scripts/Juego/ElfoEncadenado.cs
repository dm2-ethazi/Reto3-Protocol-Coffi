using System.Collections.Generic;
using Anuario.Interaccion;
using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// Elfo doméstico encadenado en la sala común (criatura original). Tiene cuatro cadenas, una por casa, que van de
    /// argollas del muro a sus muñecas y tobillos: cada emblema colocado en el atril rompe la suya. Con E habla y da
    /// una pista según lo que falte. Con las cuatro rotas da las gracias, desaparece con un chasquido y abre la salida
    /// de las criptas (eso lo decide <see cref="Progreso.ElfoLibre"/>).
    /// El prefab mira hacia -Z (la sala) con el muro detrás, en +Z. Las cadenas se hacen por código (eslabones).
    /// </summary>
    public class ElfoEncadenado : Interactuable
    {
        [SerializeField] private Material hierro;
        [SerializeField] private float alto = 0.9f;
        [SerializeField] private AudioClip sonidoRomper;
        [SerializeField] private AudioClip sonidoDesaparecer;
        [Tooltip("Muñecas y tobillos, en metros locales (Gryffindor, Hufflepuff, Ravenclaw, Slytherin)")]
        [SerializeField] private Vector3[] grilletes = { new Vector3(-0.18f, 0.43f, 0f), new Vector3(0.18f, 0.43f, 0f), new Vector3(-0.08f, 0.05f, 0.02f), new Vector3(0.08f, 0.05f, 0.02f) };
        [Tooltip("Argollas del muro, en metros locales")]
        [SerializeField] private Vector3[] argollas = { new Vector3(-0.75f, 1.35f, 0.55f), new Vector3(0.75f, 1.35f, 0.55f), new Vector3(-0.6f, 0.12f, 0.55f), new Vector3(0.6f, 0.12f, 0.55f) };

        private readonly List<Transform>[] cadenas = { new List<Transform>(), new List<Transform>(), new List<Transform>(), new List<Transform>() };
        private readonly bool[] rotas = new bool[4];
        private Transform modelo;
        private bool libre, despidiendose;
        private float tDespedida;
        private Vector3 escalaModelo;
        private Quaternion giroModelo;   // el giro que trae del prefab (el modelo de TRELLIS va girado 180°)
        private static Mesh eslabon;
        private readonly Vector3[] grilleteModelo = new Vector3[4];   // muñecas y tobillos en el espacio del modelo: siguen al cuerpo
        private readonly Vector3[] argollaMundo = new Vector3[4];
        private float proximoTiron, tTiron = -1f;
        private float giroMirada;

        public override string Aviso => libre ? "" : "E - Hablar con el elfo";
        public override bool Disponible => !libre && !despidiendose;

        private void Start()
        {
            modelo = transform.childCount > 0 ? transform.GetChild(0) : null;
            if (modelo != null) { escalaModelo = modelo.localScale; giroModelo = modelo.localRotation; }
            var caja = gameObject.AddComponent<BoxCollider>();
            caja.isTrigger = true; caja.center = new Vector3(0f, alto * 0.5f, 0f); caja.size = new Vector3(0.8f, alto, 0.6f);
            DetectarGrilletes();
            proximoTiron = Time.time + Random.Range(4f, 8f);
            for (int i = 0; i < 4; i++) CrearCadena(i);
            if (Progreso.ElfoLibre) { libre = true; gameObject.SetActive(false); return; }
            for (int i = 0; i < 4; i++) if (Progreso.Colocado(Progreso.Orden[i])) Romper(i, false);
            Progreso.Cambio += Comprobar;
        }

        private void OnDestroy() => Progreso.Cambio -= Comprobar;

        private void Comprobar()
        {
            for (int i = 0; i < 4; i++) if (!rotas[i] && Progreso.Colocado(Progreso.Orden[i])) Romper(i, true);
            if (Progreso.ElfoLibre && !despidiendose && !libre) { despidiendose = true; tDespedida = 0f; }
        }

        public override void Interactuar(InteraccionJugador jugador)
        {
            int quedan = Progreso.CadenasElfo;
            Casa? siguiente = null;
            foreach (var c in Progreso.Orden) if (!Progreso.Colocado(c)) { siguiente = c; break; }
            string pista = !siguiente.HasValue ? "" :
                Progreso.EnMano(siguiente.Value) ? $"¡Lleva el emblema de {siguiente} al atril del vestíbulo!" :
                Progreso.JaulaAbierta(siguiente.Value) ? $"La jaula de {siguiente} ya está abierta: coge su emblema." :
                siguiente == Casa.Ravenclaw ? "Las llaves de Ravenclaw solo se ven con Lumos (tecla 2)..." :
                siguiente == Casa.Hufflepuff ? "Una llave de Hufflepuff está encerrada en un cofre sellado: ábrelo con el hechizo Abrir (tecla 3)." :
                siguiente == Casa.Slytherin ? "Una llave de Slytherin duerme bajo el sello del sarcófago. Rómpelo con el Rayo." :
                $"Derriba con el Rayo (tecla 1) las llaves aladas de {siguiente}: abren la jaula de su emblema.";
            Subtitulos.Decir("Elfo", quedan == 4 ? $"Cuatro cadenas atan a este pobre elfo... una por casa. {pista}" : $"Quedan {quedan} cadenas. {pista}", 0f, new Color(0.7f, 0.85f, 0.6f));
        }

        private void Update()
        {
            if (libre) return;
            if (modelo != null)
            {
                // respira y tiembla un poco; al despedirse se inclina y se desvanece
                float t = Time.time;
                if (!despidiendose) Animar(t);
                else
                {
                    tDespedida += Time.deltaTime;
                    if (tDespedida < 0.1f) Subtitulos.Decir("Elfo", "¡Libre! ¡El elfo es libre! Gracias... La salida de las criptas ya está abierta.", 0f, new Color(0.7f, 0.85f, 0.6f));
                    modelo.localRotation = Quaternion.Euler(Mathf.Min(tDespedida, 1.2f) * 30f, 0f, 0f) * giroModelo;   // reverencia
                    if (tDespedida > 3f) Desaparecer();
                }
            }
            else if (despidiendose && (tDespedida += Time.deltaTime) > 3f) Desaparecer();
            ColocarCadenas();
        }

        /// <summary>No está quieto: respira, cambia el peso de pie, mira al jugador cuando se acerca y de vez en cuando
        /// da un tirón de las cadenas (se inclina hacia delante, las cadenas se tensan y suenan).</summary>
        private void Animar(float t)
        {
            var cam = Camera.main;
            float objetivo = 0f;
            if (cam != null)
            {
                var d = transform.InverseTransformPoint(cam.transform.position); d.y = 0;
                if (d.magnitude < 6f && d.z < 0f) objetivo = Mathf.Clamp(Mathf.Atan2(-d.x, -d.z) * Mathf.Rad2Deg, -35f, 35f);   // el frente mira a -Z
            }
            giroMirada = Mathf.MoveTowards(giroMirada, objetivo, 60f * Time.deltaTime);
            if (tTiron < 0f && Time.time > proximoTiron) { tTiron = 0f; if (sonidoRomper != null) AudioSource.PlayClipAtPoint(sonidoRomper, transform.position, 0.25f); }
            float tiron = 0f;
            if (tTiron >= 0f)
            {
                tTiron += Time.deltaTime;
                tiron = Mathf.Sin(Mathf.Clamp01(tTiron / 1.3f) * Mathf.PI);              // sube y baja en 1,3 s
                if (tTiron > 1.3f) { tTiron = -1f; proximoTiron = Time.time + Random.Range(6f, 11f); }
            }
            float respira = Mathf.Sin(t * 2.1f), peso = Mathf.Sin(t * 0.45f);
            modelo.localScale = new Vector3(escalaModelo.x * (1f + 0.006f * respira), escalaModelo.y * (1f + 0.014f * respira), escalaModelo.z * (1f + 0.01f * respira));
            modelo.localPosition = new Vector3(peso * 0.025f, 0f, -tiron * 0.05f);
            modelo.localRotation = Quaternion.Euler(Mathf.Sin(t * 0.8f) * 1.5f + tiron * 9f, giroMirada + Mathf.Sin(t * 0.37f) * 3f, peso * 2.5f + Mathf.Sin(t * 11f) * 0.3f * (1f - tiron)) * giroModelo;
            tension = Mathf.Max(tiron, 0f);
        }

        private float tension;

        /// <summary>Muñecas y tobillos sacados de la malla: lo más a los lados a media altura (manos) y lo más bajo de cada pie.</summary>
        private void DetectarGrilletes()
        {
            var mf = modelo != null ? modelo.GetComponentInChildren<MeshFilter>() : null;
            for (int i = 0; i < 4; i++) grilleteModelo[i] = modelo != null ? modelo.InverseTransformPoint(transform.TransformPoint(grilletes[i] * alto / 0.9f)) : grilletes[i];
            if (mf == null || mf.sharedMesh == null || !mf.sharedMesh.isReadable) return;
            var v = mf.sharedMesh.vertices;
            Vector3 manoI = Vector3.zero, manoD = Vector3.zero, pieI = Vector3.zero, pieD = Vector3.zero; float xi = 0f, xd = 0f; int ni = 0, nd = 0;
            var loc = new Vector3[v.Length];
            for (int k = 0; k < v.Length; k++) loc[k] = transform.InverseTransformPoint(mf.transform.TransformPoint(v[k]));
            foreach (var p in loc)
            {
                if (p.y > alto * 0.3f && p.y < alto * 0.55f) { if (p.x < xi) { xi = p.x; manoI = p; } if (p.x > xd) { xd = p.x; manoD = p; } }
            }
            float bajo = float.MaxValue; foreach (var p in loc) bajo = Mathf.Min(bajo, p.y);
            foreach (var p in loc)
                if (p.y < bajo + alto * 0.07f) { if (p.x < 0f) { pieI += p; ni++; } else { pieD += p; nd++; } }
            if (ni > 0) pieI /= ni; if (nd > 0) pieD /= nd;
            // la muñeca está un poco por encima de la punta de la mano; el tobillo, por encima de la planta
            Vector3[] w = { manoI + new Vector3(0.015f, alto * 0.06f, 0f), manoD + new Vector3(-0.015f, alto * 0.06f, 0f), pieI + Vector3.up * alto * 0.06f, pieD + Vector3.up * alto * 0.06f };
            for (int i = 0; i < 4; i++) grilleteModelo[i] = modelo.InverseTransformPoint(transform.TransformPoint(w[i]));
        }

        /// <summary>Cada eslabón entre la argolla del muro y el grillete (que se mueve con el cuerpo); con el tirón se tensan.</summary>
        private void ColocarCadenas()
        {
            float t = Time.time;
            for (int i = 0; i < 4; i++)
            {
                var lista = cadenas[i]; if (lista.Count == 0) continue;
                var a = argollaMundo[i]; var b = modelo != null ? modelo.TransformPoint(grilleteModelo[i]) : transform.TransformPoint(grilletes[i]);
                float largo = Vector3.Distance(a, b);
                float comba = largo * Mathf.Lerp(0.12f + 0.015f * Mathf.Sin(t * 1.7f + i), 0.02f, tension);
                int n = lista.Count - 1;
                for (int k = 0; k <= n; k++)
                {
                    float u = (float)k / n, u2 = Mathf.Min(1f, u + 1f / n);
                    var p = Vector3.Lerp(a, b, u) + Vector3.down * Mathf.Sin(u * Mathf.PI) * comba;
                    var q = Vector3.Lerp(a, b, u2) + Vector3.down * Mathf.Sin(u2 * Mathf.PI) * comba;
                    if (k == n) q = p + (b - a).normalized * 0.01f;
                    lista[k].position = p;
                    lista[k].rotation = Quaternion.LookRotation(q - p + Vector3.up * 0.0001f) * Quaternion.Euler(0f, 0f, k % 2 == 0 ? 0f : 90f);
                }
            }
        }

        private void Desaparecer()
        {
            libre = true;
            if (sonidoDesaparecer != null) AudioSource.PlayClipAtPoint(sonidoDesaparecer, transform.position, 1f);
            var luz = new GameObject("Chasquido").AddComponent<Light>();
            luz.transform.position = transform.position + Vector3.up * alto * 0.6f;
            luz.type = LightType.Point; luz.color = new Color(1f, 0.9f, 0.7f); luz.range = 5f; luz.intensity = 6f;
            Destroy(luz.gameObject, 0.25f);
            gameObject.SetActive(false);
        }

        // ------------------------------------------------------------------ cadenas
        private void CrearCadena(int i)
        {
            if (eslabon == null) eslabon = Eslabon(0.035f, 0.022f, 0.007f);
            var a = transform.TransformPoint(argollas[i]); argollaMundo[i] = a;
            var b = modelo != null ? modelo.TransformPoint(grilleteModelo[i]) : transform.TransformPoint(grilletes[i] * alto / 0.9f);
            float largo = Vector3.Distance(a, b);
            int n = Mathf.Max(4, Mathf.CeilToInt(largo / 0.055f));
            for (int k = 0; k <= n; k++)
            {
                float t = (float)k / n;
                var p = Vector3.Lerp(a, b, t) + Vector3.down * Mathf.Sin(t * Mathf.PI) * largo * 0.12f;   // cuelga un poco
                var t2 = Mathf.Min(1f, t + 1f / n);
                var q = Vector3.Lerp(a, b, t2) + Vector3.down * Mathf.Sin(t2 * Mathf.PI) * largo * 0.12f;
                var go = new GameObject($"Eslabon_{i}_{k}");
                go.transform.SetParent(transform, true);
                go.transform.position = p;
                go.transform.rotation = Quaternion.LookRotation(q - p + Vector3.up * 0.0001f) * Quaternion.Euler(0f, 0f, k % 2 == 0 ? 0f : 90f);
                go.AddComponent<MeshFilter>().sharedMesh = eslabon;
                var mr = go.AddComponent<MeshRenderer>(); if (hierro != null) mr.sharedMaterial = hierro;
                cadenas[i].Add(go.transform);
            }
            // argolla del muro: un eslabón grande
            var ar = new GameObject($"Argolla_{i}"); ar.transform.SetParent(transform, true); ar.transform.position = a;
            ar.transform.rotation = transform.rotation; ar.transform.localScale = Vector3.one * 2.2f;
            ar.AddComponent<MeshFilter>().sharedMesh = eslabon; var mra = ar.AddComponent<MeshRenderer>(); if (hierro != null) mra.sharedMaterial = hierro;
        }

        private void Romper(int i, bool animar)
        {
            rotas[i] = true;
            if (!animar) { foreach (var e in cadenas[i]) Destroy(e.gameObject); cadenas[i].Clear(); return; }
            if (sonidoRomper != null) AudioSource.PlayClipAtPoint(sonidoRomper, transform.position, 1f);
            foreach (var e in cadenas[i])
            {
                e.SetParent(null, true);
                var col = e.gameObject.AddComponent<BoxCollider>(); col.size = new Vector3(0.03f, 0.05f, 0.07f);
                var rb = e.gameObject.AddComponent<Rigidbody>(); rb.mass = 0.05f;
                rb.linearVelocity = Random.insideUnitSphere * 1.5f + Vector3.up; rb.angularVelocity = Random.insideUnitSphere * 10f;
                Destroy(e.gameObject, 5f + Random.value * 2f);
            }
            cadenas[i].Clear();
            var luz = new GameObject("Chispa").AddComponent<Light>();
            luz.transform.position = modelo != null ? modelo.TransformPoint(grilleteModelo[i]) : transform.TransformPoint(grilletes[i]); luz.type = LightType.Point;
            luz.color = new Color(1f, 0.85f, 0.5f); luz.range = 3f; luz.intensity = 4f;
            Destroy(luz.gameObject, 0.3f);
        }

        /// <summary>Eslabón ovalado (toro estirado), con el largo en Z.</summary>
        private static Mesh Eslabon(float largo, float ancho, float grosor)
        {
            const int nu = 16, nv = 6;
            var v = new List<Vector3>(); var nrm = new List<Vector3>(); var tri = new List<int>();
            for (int i = 0; i <= nu; i++)
            {
                float a = i * Mathf.PI * 2f / nu;
                var c = new Vector3(Mathf.Cos(a) * ancho, 0f, Mathf.Sin(a) * largo);
                var radial = new Vector3(Mathf.Cos(a), 0f, Mathf.Sin(a));
                for (int j = 0; j <= nv; j++)
                {
                    float b = j * Mathf.PI * 2f / nv;
                    var n = radial * Mathf.Cos(b) + Vector3.up * Mathf.Sin(b);
                    v.Add(c + n * grosor); nrm.Add(n);
                }
            }
            for (int i = 0; i < nu; i++)
                for (int j = 0; j < nv; j++)
                {
                    int a0 = i * (nv + 1) + j, a1 = a0 + nv + 1;
                    tri.AddRange(new[] { a0, a0 + 1, a1, a1, a0 + 1, a1 + 1 });
                }
            var m = new Mesh { name = "Eslabon" };
            m.SetVertices(v); m.SetNormals(nrm); m.SetTriangles(tri, 0); m.RecalculateBounds();
            return m;
        }
    }
}
