using System.Collections.Generic;
using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// Jaula colgada de una cadena con el emblema de una casa dentro (el objeto se llama Jaula_&lt;Casa&gt;). Cuando se
    /// derriban todas las llaves aladas de la casa, la cadena se recoge hacia la bóveda y la jaula sube con ella; el
    /// emblema se queda flotando donde estaba (Emblema.cs lo enseña cuando <see cref="Abierta"/>).
    ///
    /// La cadena es una cuerda de Verlet (puntos unidos a distancia fija, como las cuerdas de los juegos): cada tramo
    /// lleva una pieza de eslabones del modelo de TRELLIS y la jaula cuelga del último punto con su propia inercia, así
    /// que cadena y jaula no se mueven a la vez: un empujón recorre la cadena con retraso y la jaula se balancea a su
    /// ritmo. Al subir, los eslabones de arriba se van metiendo en la bóveda (la cadena se acorta) y el resto ondula.
    ///
    /// Lleva un candado (modelo de TRELLIS) por cada llave alada de su casa: cada llave derribada vuela a su candado,
    /// que se suelta y cae al suelo (así se ve cuántas faltan).
    /// </summary>
    public class JaulaEmblema : MonoBehaviour
    {
        [Header("Subida")]
        [Tooltip("Metros que sube la jaula al abrirse")]
        [SerializeField] private float subida = 2.4f;
        [Tooltip("Segundos que tarda en subir")]
        [SerializeField] private float duracion = 2.6f;
        [Tooltip("Sonido de la cadena al recogerse")]
        [SerializeField] private AudioClip sonidoCadena;
        [Header("Modelos (TRELLIS)")]
        [Tooltip("Pieza de dos eslabones enlazados (Modelos/Mobiliario/eslabon)")]
        [SerializeField] private GameObject modeloEslabon;
        [Tooltip("Modelo del candado (Modelos/Mobiliario/candado)")]
        [SerializeField] private GameObject modeloCandado;
        [Tooltip("Lo que mide cada pieza de cadena a lo largo, en metros")]
        [SerializeField] private float largoEslabon = 0.1f;
        [Tooltip("Altura del candado, en metros")]
        [SerializeField] private float altoCandado = 0.1f;
        [Header("Balanceo")]
        [Tooltip("Corriente de aire de la cripta sobre la jaula, en m/s²")]
        [SerializeField] private float empujeAire = 0.25f;
        [Tooltip("Lo rápido que la jaula se endereza hacia su cadena")]
        [SerializeField] private float rigidezJaula = 6f;
        [Tooltip("Freno del balanceo de la cadena en cada paso (cerca de 1: se mece más tiempo)")]
        [SerializeField] private float amortiguacion = 0.985f;

        private Casa casa;
        private float k;             // 0 abajo (cerrada) .. 1 arriba
        private bool subiendo;
        private readonly List<Transform> candados = new List<Transform>();
        private int reservados;
        private float radioCandados = 0.34f, alturaCandados = 0.3f, altoJaula = 0.9f;

        // cuerda de Verlet: p[0] anclado en la bóveda, el último punto es la argolla de la jaula
        private readonly List<Vector3> p = new List<Vector3>(), previo = new List<Vector3>();
        private readonly List<Transform> eslabones = new List<Transform>();
        private float primerTramo;   // el tramo de arriba se acorta al recoger la cadena
        private Vector3 ancla, arribaJaula = Vector3.up, giroJaula;
        private float escalaEslabon = 1f, yaw, semilla;
        private CapsuleCollider colCadena;

        /// <summary>Ya ha subido lo bastante para coger el emblema.</summary>
        public bool Abierta => k > 0.7f;

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            Progreso.TryCasa(name, out casa);
            semilla = Random.value * 100f;
            yaw = transform.eulerAngles.y;
            MedirModelo();
            CrearColision();
            CrearCadena();
            if (Progreso.JaulaAbierta(casa)) { while (k < 1f) Recoger(largoEslabon); }
            Progreso.Cambio += Comprobar;
        }

        /// <summary>Libera lo creado y deja de escuchar eventos.</summary>
        private void OnDestroy() => Progreso.Cambio -= Comprobar;

        /// <summary>Abre la jaula si ya se ha superado la prueba.</summary>
        private void Comprobar()
        {
            if (subiendo || k >= 1f || !Progreso.JaulaAbierta(casa)) return;
            subiendo = true;
            if (sonidoCadena != null) AudioSource.PlayClipAtPoint(sonidoCadena, transform.position, 0.9f);
        }

        /// <summary>Alto de la jaula y radio de sus barrotes, para la argolla y los candados.</summary>
        private void MedirModelo()
        {
            var rs = GetComponentsInChildren<Renderer>();
            if (rs.Length == 0) { Debug.LogWarning($"{name}: la jaula no tiene modelo hijo"); return; }
            var b = rs[0].bounds;
            foreach (var r in rs) b.Encapsulate(r.bounds);
            altoJaula = b.max.y - transform.position.y;
            radioCandados = Mathf.Max(b.extents.x, b.extents.z) + 0.02f;
            alturaCandados = altoJaula * 0.35f;
        }

        /// <summary>
        /// Cápsula sólida del tamaño de la jaula para que el jugador no la atraviese. Se mueve con la jaula (balanceo y
        /// subida), por eso lleva un Rigidbody cinemático. No tapa el emblema: solo se puede coger con la jaula ya arriba.
        /// </summary>
        private void CrearColision()
        {
            float esc = Mathf.Max(1e-4f, transform.lossyScale.x);
            var col = gameObject.AddComponent<CapsuleCollider>();
            col.direction = 1;   // eje Y
            col.radius = Mathf.Max(0.05f, radioCandados - 0.02f) / esc;
            col.height = Mathf.Max(altoJaula, col.radius * 2f * esc) / esc;
            col.center = Vector3.up * altoJaula * 0.5f / esc;
            var rb = gameObject.AddComponent<Rigidbody>();
            rb.isKinematic = true; rb.useGravity = false;
            rb.interpolation = RigidbodyInterpolation.None;
        }

        /// <summary>Cadena desde la bóveda (rayo hacia arriba) hasta la argolla de la jaula.</summary>
        private void CrearCadena()
        {
            Vector3 argolla = transform.position + Vector3.up * altoJaula;
            ancla = Physics.Raycast(argolla + Vector3.up * 0.05f, Vector3.up, out var hit, 12f, ~0, QueryTriggerInteraction.Ignore)
                ? hit.point : argolla + Vector3.up * 4f;
            float largo = ancla.y - argolla.y;
            int n = Mathf.Max(2, Mathf.CeilToInt(largo / largoEslabon));
            primerTramo = largo - (n - 1) * largoEslabon;
            for (int i = 0; i <= n; i++)
            {
                float y = i == 0 ? ancla.y : ancla.y - primerTramo - (i - 1) * largoEslabon;
                var v = new Vector3(argolla.x, y, argolla.z);
                p.Add(v); previo.Add(v);
            }
            if (modeloEslabon == null) { Debug.LogWarning($"{name}: falta el modelo del eslabón"); return; }
            // el modelo mide ~1 m de alto: se escala al largo del tramo
            float alto = 1f;
            var mf = modeloEslabon.GetComponentInChildren<MeshFilter>();
            if (mf != null && mf.sharedMesh != null) alto = Mathf.Max(0.01f, mf.sharedMesh.bounds.size.y);
            escalaEslabon = largoEslabon / alto * 1.08f;   // un poco más largo para que las piezas se solapen y no se vean huecos
            var padre = new GameObject($"Cadena_{casa}").transform;   // fuera de la jaula: la cadena no gira con ella
            padre.SetParent(transform.parent, true);
            // colisión de la cadena: una cápsula fina de la argolla a la bóveda que se recoloca cada fotograma (Dibujar)
            var cc = new GameObject("Colision_Cadena");
            cc.transform.SetParent(padre, false);
            colCadena = cc.AddComponent<CapsuleCollider>(); colCadena.direction = 1; colCadena.radius = 0.06f;
            var rbc = cc.AddComponent<Rigidbody>(); rbc.isKinematic = true; rbc.useGravity = false;
            for (int i = 0; i < n; i++)
            {
                var e = Instantiate(modeloEslabon, padre).transform;
                e.name = "Eslabon_" + i; e.localScale = Vector3.one * escalaEslabon;
                foreach (var c in e.GetComponentsInChildren<Collider>()) Destroy(c);
                eslabones.Add(e);
            }
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            // un candado por llave (las llaves se apuntan en su Start, que puede ir después del de la jaula)
            if (!Progreso.JaulaAbierta(casa) && candados.Count < Progreso.LlavesTotal(casa) - Progreso.LlavesCaidas(casa) && Time.frameCount > 2)
                while (candados.Count < Progreso.LlavesTotal(casa) - Progreso.LlavesCaidas(casa)) CrearCandado(candados.Count);
            if (subiendo)
            {
                if (k < 0.01f) Empujar(Random.insideUnitSphere * 0.4f);   // el tirón del principio
                Recoger(subida * Time.deltaTime / duracion * Mathf.Lerp(0.6f, 1.4f, Mathf.Sin(k * Mathf.PI)));   // arranca y acaba despacio
                if (k >= 1f) subiendo = false;
            }
            Simular(Mathf.Min(Time.deltaTime, 1f / 30f));
            Dibujar();
        }

        /// <summary>Mete en la bóveda "metros" de cadena: se acorta el tramo de arriba y, al acabarse, se quita su punto.</summary>
        private void Recoger(float metros)
        {
            k = Mathf.Clamp01(k + metros / subida);
            primerTramo -= metros;
            while (primerTramo <= 0.001f && p.Count > 3)
            {
                p.RemoveAt(1); previo.RemoveAt(1);
                primerTramo += largoEslabon;
                if (eslabones.Count > 0) { Destroy(eslabones[0].gameObject); eslabones.RemoveAt(0); }
            }
        }

        /// <summary>Da un empujón a la jaula (en Verlet basta con mover su punto anterior).</summary>
        private void Empujar(Vector3 v)
        {
            int u = p.Count - 1;
            previo[u] -= v * 0.02f;
        }

        /// <summary>Calcula el movimiento de las cadenas.</summary>
        private void Simular(float dt)
        {
            int u = p.Count - 1;
            // corriente de aire suave y cambiante (ruido de Perlin): solo empuja la jaula; la cadena la sigue con retraso
            float t = Time.time * 0.35f + semilla;
            var aire = new Vector3(Mathf.PerlinNoise(t, 0f) - 0.5f, 0f, Mathf.PerlinNoise(0f, t) - 0.5f) * 2f * empujeAire;
            for (int i = 1; i <= u; i++)
            {
                var v = (p[i] - previo[i]) * amortiguacion;
                previo[i] = p[i];
                var a = Physics.gravity + (i == u ? aire : Vector3.zero);
                p[i] += v + a * dt * dt;
            }
            p[0] = ancla;
            // restricciones de distancia; la jaula pesa mucho más que un eslabón y apenas se deja arrastrar
            for (int it = 0; it < 12; it++)
            {
                for (int i = 0; i < u; i++)
                {
                    float largo = i == 0 ? Mathf.Max(0.001f, primerTramo) : largoEslabon;
                    var d = p[i + 1] - p[i];
                    float m = d.magnitude; if (m < 1e-6f) continue;
                    var corr = d * ((m - largo) / m);
                    float wa = i == 0 ? 0f : 1f, wb = i + 1 == u ? 0.25f : 1f;
                    float s = wa + wb;
                    p[i] += corr * (wa / s);
                    p[i + 1] -= corr * (wb / s);
                }
                p[0] = ancla;
            }
            // pasada final de arriba abajo ("sigue al líder"): una cadena no se estira, así que ningún tramo pasa de su largo
            for (int i = 0; i < u; i++)
            {
                float largo = i == 0 ? Mathf.Max(0.001f, primerTramo) : largoEslabon;
                var d = p[i + 1] - p[i];
                float m = d.magnitude;
                if (m > largo) { var nuevo = p[i] + d * (largo / m); previo[i + 1] += (nuevo - p[i + 1]) * 0.5f; p[i + 1] = nuevo; }
            }
        }

        /// <summary>Dibuja las cadenas en su posición actual.</summary>
        private void Dibujar()
        {
            int u = p.Count - 1;
            // la jaula se orienta hacia su cadena con un muelle propio: va por detrás del último tramo y se mece sola
            var haciaCadena = (p[u - 1] - p[u]).normalized;
            giroJaula += (haciaCadena - arribaJaula) * rigidezJaula * Time.deltaTime;
            giroJaula *= 0.9f;
            arribaJaula = (arribaJaula + giroJaula * Time.deltaTime * 10f).normalized;
            var rot = Quaternion.FromToRotation(Vector3.up, arribaJaula) * Quaternion.Euler(0f, yaw, 0f);
            transform.SetPositionAndRotation(p[u] - arribaJaula * altoJaula, rot);
            if (colCadena != null)
            {
                // la cadena casi siempre va recta: basta una cápsula de la argolla al ancla
                var tramo = p[0] - p[u]; float largo = tramo.magnitude;
                colCadena.transform.SetPositionAndRotation((p[0] + p[u]) * 0.5f,
                    Quaternion.FromToRotation(Vector3.up, largo < 1e-4f ? Vector3.up : tramo / largo));
                float esc = Mathf.Max(1e-4f, colCadena.transform.lossyScale.y);   // por si la sala va escalada
                colCadena.radius = 0.06f / esc;
                colCadena.height = largo / esc + colCadena.radius * 2f;
            }
            // cada pieza de cadena en su tramo, girada 90° respecto a la anterior como los eslabones de verdad
            for (int i = 0; i < eslabones.Count && i < u; i++)
            {
                var dir = p[i] - p[i + 1];
                float largo = dir.magnitude;
                dir = largo < 1e-4f ? Vector3.up : dir / largo;
                var e = eslabones[i];
                e.SetPositionAndRotation(p[i + 1], Quaternion.FromToRotation(Vector3.up, dir) * Quaternion.Euler(0f, (i % 2) * 90f, 0f));
                // el tramo de arriba se va metiendo en la bóveda: su pieza se encoge con él
                e.localScale = new Vector3(escalaEslabon, escalaEslabon * Mathf.Clamp01(largo / largoEslabon + 0.05f), escalaEslabon);
            }
        }

        /// <summary>El siguiente candado libre (al que vuela una llave derribada).</summary>
        public Transform ReservarCandado() => reservados < candados.Count ? candados[reservados++] : null;

        /// <summary>La llave ha llegado: el candado se suelta, cae al suelo y se apaga su brillo; la jaula se mece del golpe.</summary>
        public void AbrirCandado(Transform c)
        {
            if (c == null) return;
            c.SetParent(null, true);
            float esc = Mathf.Max(0.001f, c.lossyScale.x);
            var col = c.gameObject.AddComponent<BoxCollider>(); col.size = new Vector3(0.06f, 0.1f, 0.03f) / esc; col.center = Vector3.up * 0.05f / esc;
            var rb = c.gameObject.AddComponent<Rigidbody>(); rb.mass = 0.3f; rb.linearVelocity = Random.insideUnitSphere + Vector3.up;
            var luz = c.GetComponentInChildren<Light>(); if (luz != null) Destroy(luz.gameObject);
            Destroy(c.gameObject, 6f);
            Empujar((transform.position - c.position).normalized * 0.3f);
        }

        /// <summary>Candado (modelo de TRELLIS) colgado de los barrotes, mirando hacia fuera, con un brillo del color de la casa.</summary>
        private void CrearCandado(int i)
        {
            if (modeloCandado == null) { Debug.LogWarning($"{name}: falta el modelo del candado"); return; }
            float a = (i + 0.5f) * Mathf.PI * 2f / Mathf.Max(4, Progreso.LlavesTotal(casa)) + Mathf.PI * 0.5f;
            var c = Instantiate(modeloCandado, transform).transform;
            c.name = "Candado_" + i;
            c.localScale = Vector3.one * altoCandado;           // el modelo mide 1 m de alto
            c.localPosition = new Vector3(Mathf.Cos(a) * radioCandados, alturaCandados, Mathf.Sin(a) * radioCandados);
            c.localRotation = Quaternion.LookRotation(new Vector3(Mathf.Cos(a), 0f, Mathf.Sin(a)));
            foreach (var col in c.GetComponentsInChildren<Collider>()) Destroy(col);
            var luz = new GameObject("Brillo").AddComponent<Light>(); luz.transform.SetParent(c, false);
            luz.transform.localPosition = new Vector3(0f, 0.5f, 0.8f);   // delante del candado (en unidades del modelo)
            luz.type = LightType.Point; luz.range = 0.6f; luz.intensity = 0.8f; luz.shadows = LightShadows.None;
            luz.color = casa == Casa.Gryffindor ? new Color(1f, 0.35f, 0.2f) : casa == Casa.Hufflepuff ? new Color(1f, 0.85f, 0.3f) : casa == Casa.Ravenclaw ? new Color(0.4f, 0.6f, 1f) : new Color(0.35f, 1f, 0.5f);
            candados.Add(c);
        }
    }
}
