using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// Jaula colgada de una cadena con el emblema de una casa dentro (el objeto se llama Jaula_&lt;Casa&gt;). Cuando se
    /// derriban todas las llaves aladas de la casa, la jaula sube hasta la bóveda tirada por su cadena y deja el emblema
    /// flotando donde estaba (Emblema.cs lo enseña cuando <see cref="Abierta"/>).
    /// Lleva un candado por cada llave alada de su casa: cada llave derribada vuela a su candado y lo abre (así se ve cuántas
    /// faltan). Si no tiene modelo hijo, se hace una jaula de barrotes por código.
    /// </summary>
    public class JaulaEmblema : MonoBehaviour
    {
        [SerializeField] private float subida = 2.4f;
        [SerializeField] private float duracion = 2.6f;
        [SerializeField] private Material materialBarrotes;
        [SerializeField] private AudioClip sonidoCadena;

        private Casa casa;
        private Vector3 inicio;
        private float k;             // 0 abajo (cerrada) .. 1 arriba
        private bool subiendo;
        private readonly System.Collections.Generic.List<Transform> candados = new System.Collections.Generic.List<Transform>();
        private int reservados;

        /// <summary>Ya ha subido lo bastante para coger el emblema.</summary>
        public bool Abierta => k > 0.7f;

        private void Start()
        {
            Progreso.TryCasa(name, out casa);
            inicio = transform.position;
            if (transform.childCount == 0) CrearBarrotes();
            if (Progreso.JaulaAbierta(casa)) { k = 1f; Colocar(); }
            Progreso.Cambio += Comprobar;
        }

        private void OnDestroy() => Progreso.Cambio -= Comprobar;

        private void Comprobar()
        {
            if (subiendo || k >= 1f || !Progreso.JaulaAbierta(casa)) return;
            subiendo = true;
            if (sonidoCadena != null) AudioSource.PlayClipAtPoint(sonidoCadena, transform.position, 0.9f);
        }

        private void Update()
        {
            // un candado por llave (las llaves se apuntan en su Start, que puede ir después del de la jaula)
            if (!Progreso.JaulaAbierta(casa) && candados.Count < Progreso.LlavesTotal(casa) - Progreso.LlavesCaidas(casa) && Time.frameCount > 2)
                while (candados.Count < Progreso.LlavesTotal(casa) - Progreso.LlavesCaidas(casa)) CrearCandado(candados.Count);
            if (!subiendo) { if (k < 1f) Balancear(); return; }
            k = Mathf.MoveTowards(k, 1f, Time.deltaTime / duracion);
            Colocar();
            if (k >= 1f) subiendo = false;
        }

        // cerrada, se mece un poco colgada de su cadena
        private void Balancear() => transform.rotation = Quaternion.Euler(Mathf.Sin(Time.time * 0.9f) * 1.5f, transform.eulerAngles.y, Mathf.Sin(Time.time * 0.7f + 1f) * 1.5f);

        private void Colocar()
        {
            // arranca despacio, con un tirón al principio
            float s = Mathf.SmoothStep(0f, 1f, k);
            transform.position = inicio + Vector3.up * subida * s;
        }

        /// <summary>El siguiente candado libre (al que vuela una llave derribada).</summary>
        public Transform ReservarCandado() => reservados < candados.Count ? candados[reservados++] : null;

        /// <summary>La llave ha llegado: el candado se abre, cae al suelo y se apaga su brillo.</summary>
        public void AbrirCandado(Transform c)
        {
            if (c == null) return;
            c.SetParent(null, true);
            var arco = c.Find("Arco"); if (arco != null) arco.localRotation = Quaternion.Euler(0f, 70f, 0f);
            var col = c.gameObject.AddComponent<BoxCollider>(); col.size = new Vector3(0.07f, 0.09f, 0.04f);
            var rb = c.gameObject.AddComponent<Rigidbody>(); rb.mass = 0.3f; rb.linearVelocity = Random.insideUnitSphere + Vector3.up;
            var luz = c.GetComponentInChildren<Light>(); if (luz != null) Destroy(luz.gameObject);
            Destroy(c.gameObject, 6f);
        }

        /// <summary>Candado de hierro colgado del aro de en medio, con un brillo del color de la casa.</summary>
        private void CrearCandado(int i)
        {
            const float r = 0.34f;
            float a = (i + 0.5f) * Mathf.PI * 2f / Mathf.Max(4, Progreso.LlavesTotal(casa)) + Mathf.PI * 0.5f;
            var c = new GameObject("Candado_" + i).transform; c.SetParent(transform, false);
            c.localPosition = new Vector3(Mathf.Cos(a) * r, 0.3f, Mathf.Sin(a) * r);
            c.localRotation = Quaternion.LookRotation(new Vector3(Mathf.Cos(a), 0f, Mathf.Sin(a)));
            var cuerpo = GameObject.CreatePrimitive(PrimitiveType.Cube); Destroy(cuerpo.GetComponent<Collider>());
            cuerpo.transform.SetParent(c, false); cuerpo.transform.localScale = new Vector3(0.07f, 0.06f, 0.03f);
            var arco = GameObject.CreatePrimitive(PrimitiveType.Cylinder); Destroy(arco.GetComponent<Collider>());
            var piv = new GameObject("Arco").transform; piv.SetParent(c, false); piv.localPosition = new Vector3(-0.022f, 0.03f, 0f);
            arco.transform.SetParent(piv, false); arco.transform.localPosition = new Vector3(0.022f, 0.03f, 0f); arco.transform.localScale = new Vector3(0.045f, 0.03f, 0.012f);
            if (materialBarrotes != null) { cuerpo.GetComponent<Renderer>().sharedMaterial = materialBarrotes; arco.GetComponent<Renderer>().sharedMaterial = materialBarrotes; }
            var luz = new GameObject("Brillo").AddComponent<Light>(); luz.transform.SetParent(c, false); luz.transform.localPosition = Vector3.forward * 0.08f;
            luz.type = LightType.Point; luz.range = 0.6f; luz.intensity = 0.8f; luz.shadows = LightShadows.None;
            luz.color = casa == Casa.Gryffindor ? new Color(1f, 0.35f, 0.2f) : casa == Casa.Hufflepuff ? new Color(1f, 0.85f, 0.3f) : casa == Casa.Ravenclaw ? new Color(0.4f, 0.6f, 1f) : new Color(0.35f, 1f, 0.5f);
            candados.Add(c);
        }

        /// <summary>Jaula redonda de barrotes de hierro con aros, techo y argolla (si el prefab no trae modelo).</summary>
        private void CrearBarrotes()
        {
            const float r = 0.32f, alto = 0.75f; const int n = 14;
            var mat = materialBarrotes;
            GameObject Pieza(PrimitiveType tipo, Vector3 pos, Vector3 esc, Quaternion rot)
            {
                var g = GameObject.CreatePrimitive(tipo);
                Destroy(g.GetComponent<Collider>());
                g.transform.SetParent(transform, false);
                g.transform.localPosition = pos; g.transform.localScale = esc; g.transform.localRotation = rot;
                if (mat != null) g.GetComponent<Renderer>().sharedMaterial = mat;
                return g;
            }
            for (int i = 0; i < n; i++)
            {
                float a = i * Mathf.PI * 2f / n;
                Pieza(PrimitiveType.Cylinder, new Vector3(Mathf.Cos(a) * r, alto * 0.5f, Mathf.Sin(a) * r), new Vector3(0.022f, alto * 0.5f, 0.022f), Quaternion.identity);
            }
            foreach (float y in new[] { 0.02f, alto * 0.5f, alto })
                for (int i = 0; i < n; i++)
                {
                    float a0 = i * Mathf.PI * 2f / n, a1 = (i + 1) * Mathf.PI * 2f / n;
                    var p0 = new Vector3(Mathf.Cos(a0) * r, y, Mathf.Sin(a0) * r); var p1 = new Vector3(Mathf.Cos(a1) * r, y, Mathf.Sin(a1) * r);
                    Pieza(PrimitiveType.Cylinder, (p0 + p1) / 2f, new Vector3(0.03f, (p1 - p0).magnitude * 0.5f, 0.03f), Quaternion.FromToRotation(Vector3.up, p1 - p0));
                }
            Pieza(PrimitiveType.Cylinder, new Vector3(0, 0.01f, 0), new Vector3(r * 2f, 0.015f, r * 2f), Quaternion.identity);   // fondo
            Pieza(PrimitiveType.Sphere, new Vector3(0, alto, 0), new Vector3(r * 2f, 0.28f, r * 2f), Quaternion.identity);       // cúpula
            Pieza(PrimitiveType.Cylinder, new Vector3(0, alto + 0.12f + 2.5f, 0), new Vector3(0.025f, 2.5f, 0.025f), Quaternion.identity);   // cadena hasta arriba
        }
    }
}
