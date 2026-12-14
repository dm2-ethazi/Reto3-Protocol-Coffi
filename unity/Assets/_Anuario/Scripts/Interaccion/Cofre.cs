using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Cofre con la tapa separada (hijo "Tapa", cortado en Blender por la junta). Con E la tapa gira
    /// sobre la bisagra trasera con sonido de madera y herrajes; con E se vuelve a cerrar.
    /// La bisagra se calcula al arrancar: arista trasera (+Z local, el frente del prefab es -Z) y
    /// parte baja de la tapa.
    /// </summary>
    public class Cofre : Interactuable
    {
        [Header("Tapa")]
        [Tooltip("Parte del modelo que gira al abrir el cofre")]
        [SerializeField] private Transform tapa;
        [Tooltip("Ángulo que se abre la tapa, en grados")]
        [SerializeField] private float angulo = 100f;
        [Tooltip("Tiempo que tarda en abrirse o cerrarse, en segundos")]
        [SerializeField] private float duracion = 0.9f;
        [Header("Sonidos")]
        [Tooltip("Sonido al abrir")]
        [SerializeField] private AudioClip sonidoAbrir;
        [Tooltip("Sonido al cerrar")]
        [SerializeField] private AudioClip sonidoCerrar;

        private Vector3 bisagra, eje;            // en el espacio local del cofre
        private Vector3 tapaPos; private Quaternion tapaRot;
        private float k; private int sentido;
        private AudioSource fuente;

        // Cofre_Sellado_*: solo se abre con el hechizo Abrir. Cofre_Anuario: guarda el anuario perdido (final del juego)
        private bool sellado;
        public bool Abierto => k > 0.5f;
        // escombros rompibles encima (cofre oculto): mientras tapan, el cofre no se abre ni con E ni con magia.
        // Antes se podía abrir a través de las piedras y el emblema salía flotando dentro de ellas.
        private Rompible escombros;
        private bool Enterrado => escombros != null && escombros.Tapando;
        public override string Aviso => Enterrado ? escombros.Aviso : sellado && k < 0.5f ? "Sellado con magia" : (k > 0.5f ? "E - Cerrar cofre" : "E - Abrir cofre");
        public override bool Disponible => sentido == 0;   // enterrado también: así se ve el aviso de los escombros

        private void Awake()
        {
            sellado = name.Contains("Sellado");
            if (tapa == null) tapa = BuscarHijo(transform, "Tapa");
            if (tapa == null) { enabled = false; return; }
            tapaPos = tapa.localPosition; tapaRot = tapa.localRotation;

            // bisagra: arista trasera e inferior de la tapa, en el espacio del cofre
            var mf = tapa.GetComponentInChildren<MeshFilter>();
            var b = mf.sharedMesh.bounds;            // caja de la malla (no la del mundo, que con el giro del cofre crece)
            Vector3 min = Vector3.positiveInfinity, max = Vector3.negativeInfinity;
            for (int i = 0; i < 8; i++)
            {
                var p = transform.InverseTransformPoint(mf.transform.TransformPoint(new Vector3(i % 2 == 0 ? b.min.x : b.max.x, (i / 2) % 2 == 0 ? b.min.y : b.max.y, i / 4 == 0 ? b.min.z : b.max.z)));
                min = Vector3.Min(min, p); max = Vector3.Max(max, p);
            }
            bisagra = new Vector3(0f, min.y, max.z);
            eje = Vector3.right;
            // el sentido que levanta el frente de la tapa
            var frente = new Vector3(0f, min.y, min.z) - bisagra;
            if ((Quaternion.AngleAxis(30f, eje) * frente).y < 0f) eje = -eje;

            foreach (var r in FindObjectsByType<Rompible>(FindObjectsInactive.Exclude, FindObjectsSortMode.None))
                if (Vector3.Distance(r.transform.position, transform.position) < 1.2f) escombros = r;

            fuente = gameObject.AddComponent<AudioSource>();
            fuente.spatialBlend = 1f; fuente.minDistance = 1.5f; fuente.maxDistance = 12f; fuente.playOnAwake = false;
        }

        private static Transform BuscarHijo(Transform t, string nombre)
        {
            foreach (Transform h in t)
            {
                if (h.name == nombre) return h;
                var r = BuscarHijo(h, nombre); if (r != null) return r;
            }
            return null;
        }

        /// <summary>Lo llama el hechizo Abrir: rompe el sello y abre.</summary>
        public void AbrirConMagia(InteraccionJugador jugador)
        {
            if (Enterrado) { Anuario.Juego.Progreso.Avisar("Hay escombros encima: rómpelos primero con el Rayo"); return; }
            if (sellado) { sellado = false; Anuario.Juego.Progreso.Avisar("El sello del cofre se deshace"); }
            Interactuar(jugador);
        }

        public override void Interactuar(InteraccionJugador jugador)
        {
            if (sentido != 0) return;
            if (Enterrado) { escombros.Interactuar(jugador); return; }
            if (sellado && k < 0.5f) { Anuario.Juego.Progreso.Avisar("Está sellado con magia: prueba con el hechizo Abrir"); return; }
            if (k < 0.5f && name.Contains("Anuario"))
            {
                // el cofre de las criptas guarda la última página del anuario: se abre con el libro, que se coge del atril
                if (!Anuario.Juego.Progreso.AnuarioEncontrado) { Anuario.Juego.Progreso.Avisar("La cerradura tiene la forma de un libro: trae el anuario del atril del vestíbulo"); return; }
                Anuario.Juego.AnuarioPerdido.UltimaPaginaDesde(this);
            }
            sentido = k > 0.5f ? -1 : 1;
            var clip = sentido > 0 ? sonidoAbrir : sonidoCerrar;
            if (clip != null) { fuente.pitch = Random.Range(0.95f, 1.05f); fuente.PlayOneShot(clip); }
        }

        private void Update()
        {
            if (sentido == 0) return;
            k = Mathf.Clamp01(k + sentido * Time.deltaTime / duracion);
            // al abrir arranca despacio (pesa) y al cerrar cae
            float a = angulo * (sentido > 0 ? Mathf.SmoothStep(0f, 1f, k) : k * k);
            var giro = Quaternion.AngleAxis(a, eje);
            tapa.localPosition = bisagra + giro * (tapaPos - bisagra);
            tapa.localRotation = giro * tapaRot;
            if ((sentido > 0 && k >= 1f) || (sentido < 0 && k <= 0f)) sentido = 0;
        }
    }
}
