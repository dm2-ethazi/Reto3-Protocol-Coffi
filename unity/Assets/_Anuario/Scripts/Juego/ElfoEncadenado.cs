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
    /// El prefab mira hacia -Z (la sala) con el muro detrás, en +Z. Las cadenas son piezas del modelo de eslabones de TRELLIS
    /// (Modelos/Mobiliario/eslabon, el mismo de las jaulas) colocadas a lo largo de una curva que cuelga.
    /// </summary>
    public class ElfoEncadenado : Interactuable
    {
        [SerializeField] private GameObject modeloEslabon;   // pieza de dos eslabones (pivote abajo, a lo largo de +Y)
        [SerializeField] private float largoEslabon = 0.07f;  // lo que mide cada pieza a lo largo de la cadena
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
        private float escalaEslabon = 0.07f;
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
                    lista[k].SetPositionAndRotation(p, Pieza(p, q, k));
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
        /// <summary>Giro de la pieza que va de p a q: su +Y apunta a q y cada pieza gira 90° respecto a la anterior.</summary>
        private static Quaternion Pieza(Vector3 p, Vector3 q, int k)
        {
            var d = q - p;
            return Quaternion.FromToRotation(Vector3.up, d.sqrMagnitude < 1e-8f ? Vector3.up : d) * Quaternion.Euler(0f, k % 2 == 0 ? 0f : 90f, 0f);
        }

        private void CrearCadena(int i)
        {
            var a = transform.TransformPoint(argollas[i]); argollaMundo[i] = a;
            if (modeloEslabon == null) { Debug.LogWarning($"{name}: falta el modelo del eslabón"); return; }
            var mf = modeloEslabon.GetComponentInChildren<MeshFilter>();
            float altoMalla = mf != null && mf.sharedMesh != null ? Mathf.Max(0.01f, mf.sharedMesh.bounds.size.y) : 1f;
            escalaEslabon = largoEslabon / altoMalla * 1.08f;   // algo más larga para que las piezas se solapen
            var b = modelo != null ? modelo.TransformPoint(grilleteModelo[i]) : transform.TransformPoint(grilletes[i] * alto / 0.9f);
            float largo = Vector3.Distance(a, b);
            int n = Mathf.Max(4, Mathf.CeilToInt(largo * 1.06f / largoEslabon));   // la comba alarga un poco la cadena
            for (int k = 0; k <= n; k++)
            {
                var e = Instantiate(modeloEslabon, transform).transform;
                e.name = $"Eslabon_{i}_{k}";
                e.localScale = Vector3.one * escalaEslabon;
                cadenas[i].Add(e);
            }
            // argolla del muro: una pieza más gruesa, de pie contra la pared
            var ar = Instantiate(modeloEslabon, transform).transform; ar.name = $"Argolla_{i}";
            ar.position = a + Vector3.down * largoEslabon; ar.rotation = transform.rotation; ar.localScale = Vector3.one * escalaEslabon * 1.6f;
        }

        private void Romper(int i, bool animar)
        {
            rotas[i] = true;
            if (!animar) { foreach (var e in cadenas[i]) Destroy(e.gameObject); cadenas[i].Clear(); return; }
            if (sonidoRomper != null) AudioSource.PlayClipAtPoint(sonidoRomper, transform.position, 1f);
            foreach (var e in cadenas[i])
            {
                e.SetParent(null, true);
                var col = e.gameObject.AddComponent<BoxCollider>(); col.center = new Vector3(0f, 0.48f, 0f); col.size = new Vector3(0.45f, 0.95f, 0.45f);   // en unidades del modelo (va escalado)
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
    }
}
