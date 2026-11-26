using UnityEngine;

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
        [SerializeField] private Transform modelo;
        [SerializeField] private BoxCollider colision;
        [Tooltip("Cuánto sube, en metros")]
        [SerializeField] private float altura = 2.6f;
        [SerializeField] private float duracion = 2f;
        [SerializeField] private AudioClip sonidoSubir;
        [SerializeField] private AudioClip sonidoGolpe;

        private float k;              // 0 = bajada, 1 = subida
        private int sentido;          // +1 subiendo, -1 bajando, 0 quieta
        private Vector3 posBase;
        private AudioSource fuente;
        private float avisoOcupada;

        public override string Aviso =>
            Time.time < avisoOcupada ? "Hay alguien debajo" : (k > 0.5f ? "E - Bajar reja" : "E - Abrir reja");
        public override bool Disponible => sentido == 0;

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
        }

        public override void Interactuar(InteraccionJugador jugador)
        {
            if (sentido != 0) return;
            if (k > 0.5f)
            {
                if (HayAlguienDebajo()) { avisoOcupada = Time.time + 1.5f; return; }
                sentido = -1;
                if (colision != null) colision.isTrigger = false;   // vuelve a cerrar el paso desde que empieza a bajar
            }
            else sentido = 1;

            if (sonidoSubir != null) { fuente.pitch = sentido > 0 ? 1f : 1.08f; fuente.PlayOneShot(sonidoSubir); }
        }

        private bool HayAlguienDebajo()
        {
            if (colision == null) return false;
            var b = colision.bounds;
            foreach (var c in Physics.OverlapBox(b.center, b.extents * 1.05f + new Vector3(0.1f, 0f, 0.1f), Quaternion.identity, ~0, QueryTriggerInteraction.Ignore))
                if (c is CharacterController) return true;
            return false;
        }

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
