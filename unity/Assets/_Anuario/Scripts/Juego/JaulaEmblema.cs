using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// Jaula colgada de una cadena con el emblema de una casa dentro (el objeto se llama Jaula_&lt;Casa&gt;). Cuando se
    /// derriban todas las llaves aladas de la casa, la jaula sube hasta la bóveda tirada por su cadena y deja el emblema
    /// flotando donde estaba (Emblema.cs lo enseña cuando <see cref="Abierta"/>).
    /// Si no tiene modelo hijo, se hace una jaula de barrotes por código.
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
