using UnityEngine;
using Anuario.Interfaz;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Reja levadiza. Con E sube en unos 2 s con sonido metálico y deja pasar; con E baja,
    /// pero solo si no hay nadie debajo. Se mueve el hijo "Modelo"; el hijo "Colision"
    /// se queda en su sitio y pasa a ser trigger mientras está subida (así se puede apuntar
    /// a ella para bajarla sin que bloquee el paso).
    /// </summary>
    public class Reja : Interactuable
    {
        // candado magico: el progreso decide si se puede abrir (nombre del objeto: Reja_<Casa>)
        private string Candado => name.StartsWith("Reja_") ? name.Substring(5) : name;
        private bool Cerrada => !Anuario.Juego.Progreso.RejaAbierta(Candado);
        private bool estabaCerrada;
        [Header("Modelo")]
        [Tooltip("Parte del modelo que sube al abrirse. Vacío: el hijo \"Modelo\"")]
        [SerializeField] private Transform modelo;
        [Tooltip("Collider que cierra el paso. Vacío: el del primer hijo que tenga uno")]
        [SerializeField] private BoxCollider colision;
        [Tooltip("Cuánto sube, en metros")]
        [SerializeField] private float altura = 2.6f;
        [Header("Movimiento")]
        [Tooltip("Tiempo que tarda en subir, en segundos")]
        [SerializeField] private float duracion = 2f;
        [Header("Sonidos")]
        [Tooltip("Sonido mientras sube")]
        [SerializeField] private AudioClip sonidoSubir;
        [Tooltip("Sonido del golpe al terminar de subir o bajar")]
        [SerializeField] private AudioClip sonidoGolpe;

        private float k;              // 0 = bajada, 1 = subida
        private int sentido;          // +1 subiendo, -1 bajando, 0 quieta
        private Vector3 posBase;
        private AudioSource fuente;
        private float avisoOcupada;

        public override string Aviso =>
            Cerrada ? Idioma.T("Un candado mágico la mantiene cerrada", "A magic padlock keeps it shut") :
            Time.time < avisoOcupada ? Idioma.T("Hay alguien debajo", "Someone is underneath") : (k > 0.5f ? Idioma.T("E - Bajar reja", "E - Lower portcullis") : Idioma.T("E - Abrir reja", "E - Open portcullis"));
        public override bool Disponible => sentido == 0;
        /// <summary>Subida (abierta): el hechizo Abrir la bajaría.</summary>
        public bool Abierta => k > 0.5f;

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            if (modelo == null) modelo = transform.Find("Modelo");
            if (colision == null)
            {
                var c = transform.Find("Colision");
                if (c != null) colision = c.GetComponent<BoxCollider>();
            }
            if (modelo != null) posBase = modelo.localPosition;

            fuente = gameObject.AddComponent<AudioSource>();
            fuente.spatialBlend = 1f;
            fuente.rolloffMode = AudioRolloffMode.Linear;
            fuente.minDistance = 2f;
            fuente.maxDistance = 22f;
            fuente.playOnAwake = false;
            estabaCerrada = Cerrada;
            Anuario.Juego.Progreso.Cambio += AlCambiar;
        }

        /// <summary>Libera lo creado y deja de escuchar eventos.</summary>
        private void OnDestroy() => Anuario.Juego.Progreso.Cambio -= AlCambiar;

        // al colocar el emblema en el atril, la reja que se desbloquea sube sola
        /// <summary>Sube sola la reja cuando el progreso la desbloquea.</summary>
        private void AlCambiar()
        {
            bool cerrada = Cerrada;
            if (estabaCerrada && !cerrada && k < 0.5f && sentido == 0) Interactuar(null);
            estabaCerrada = cerrada;
        }

        public override void Interactuar(InteraccionJugador jugador)
        {
            if (sentido != 0) return;
            if (Cerrada) { Anuario.Juego.Progreso.Avisar(Idioma.T("Un candado mágico la mantiene cerrada", "A magic padlock keeps it shut")); return; }
            if (k > 0.5f)
            {
                if (HayAlguienDebajo()) { avisoOcupada = Time.time + 1.5f; return; }
                sentido = -1;
                if (colision != null) colision.isTrigger = false;   // vuelve a cerrar el paso desde que empieza a bajar
            }
            else sentido = 1;

            if (sonidoSubir != null) { fuente.pitch = sentido > 0 ? 1f : 1.08f; fuente.PlayOneShot(sonidoSubir); }
        }

        /// <summary>Indica si hay alguien bajo la reja, para no cerrarla encima.</summary>
        private bool HayAlguienDebajo()
        {
            if (colision == null) return false;
            var b = colision.bounds;
            foreach (var c in Physics.OverlapBox(b.center, b.extents * 1.05f + new Vector3(0.1f, 0f, 0.1f), Quaternion.identity, ~0, QueryTriggerInteraction.Ignore))
                if (c is CharacterController) return true;
            return false;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            if (sentido == 0) return;
            k = Mathf.Clamp01(k + sentido * Time.deltaTime / duracion);

            // sube con inercia (arranque lento) y baja más deprisa al final, como por su peso
            float y = sentido > 0 ? Mathf.SmoothStep(0f, 1f, k) : k * k;
            if (modelo != null)
                modelo.localPosition = posBase + Vector3.up * (altura * y / Mathf.Max(0.001f, transform.lossyScale.y));

            if (sentido > 0 && k >= 1f)
            {
                sentido = 0;
                if (colision != null) colision.isTrigger = true;
            }
            else if (sentido < 0 && k <= 0f)
            {
                sentido = 0;
                if (sonidoGolpe != null) fuente.PlayOneShot(sonidoGolpe);
            }
        }
    }
}
