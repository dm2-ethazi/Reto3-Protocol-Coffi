using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Base de lo que se "contempla": al pulsar E la cámara deja al jugador y se acerca a un punto
    /// (retrato, libro del atril, bola de cristal); con E o Esc vuelve a su sitio.
    /// Las clases hijas animan lo suyo en AlAvanzar(k), con k de 0 (cerrado) a 1 (mirando).
    /// </summary>
    public abstract class InteractuableConFoco : Interactuable
    {
        [Header("Foco de cámara")]
        [Tooltip("Segundos que tarda la cámara en acercarse al objeto")]
        [SerializeField] protected float duracionCamara = 1.1f;
        [Tooltip("Duración total de la animación (cámara + lo propio de cada objeto)")]
        [SerializeField] protected float duracion = 1.4f;

        /// <summary>Momento del acercamiento al objeto.</summary>
        private enum Estado { Cerrado, Entrando, Mirando, Saliendo }
        private Estado estado = Estado.Cerrado;
        private float t;
        private InteraccionJugador jugador;
        private Transform camara;
        private Vector3 camLocalPos, desdePos;
        private Quaternion camLocalRot, desdeRot;

        public override bool Disponible => estado == Estado.Cerrado || estado == Estado.Mirando;
        /// <summary>Verdadero mientras la cámara está (o va) en el objeto.</summary>
        protected bool Abierto => estado != Estado.Cerrado;
        protected bool Mirando => estado == Estado.Mirando;
        protected float Escala => transform.lossyScale.y;

        /// <summary>Punto que se mira (mundo).</summary>
        protected abstract Vector3 PuntoFoco { get; }
        /// <summary>Dónde se coloca la cámara (mundo).</summary>
        protected abstract Vector3 PosicionCamara { get; }
        /// <summary>Animación propia; k suavizado de 0 a 1 (va por detrás de la cámara al entrar).</summary>
        protected virtual void AlAvanzar(float k) { }
        /// <summary>Se llama al empezar a mirar el objeto.</summary>
        protected virtual void AlEmpezar() { }
        /// <summary>Se llama al dejar de mirarlo.</summary>
        protected virtual void AlTerminar() { }

        public override void Interactuar(InteraccionJugador j)
        {
            if (estado != Estado.Cerrado) return;
            jugador = j;
            camara = j.Camara;
            camLocalPos = camara.localPosition;
            camLocalRot = camara.localRotation;
            desdePos = camara.position;
            desdeRot = camara.rotation;
            jugador.EmpezarFoco(this);
            AlEmpezar();
            estado = Estado.Entrando;
        }

        public override void Salir()
        {
            if (estado == Estado.Mirando) estado = Estado.Saliendo;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        protected virtual void Update()
        {
            if (estado == Estado.Cerrado || estado == Estado.Mirando) return;

            float paso = Time.deltaTime / Mathf.Max(duracionCamara, duracion);
            t = Mathf.Clamp01(t + (estado == Estado.Entrando ? paso : -paso));

            float total = Mathf.Max(duracionCamara, duracion);
            float kCam = Mathf.SmoothStep(0f, 1f, Mathf.Clamp01(t * total / duracionCamara));
            float kObj = Mathf.SmoothStep(0f, 1f, Mathf.Clamp01((t * total - (total - duracion)) / duracion));
            var hasta = PosicionCamara;
            camara.SetPositionAndRotation(Vector3.Lerp(desdePos, hasta, kCam),
                Quaternion.Slerp(desdeRot, Quaternion.LookRotation(PuntoFoco - hasta), kCam));
            AlAvanzar(kObj);

            if (estado == Estado.Entrando && t >= 1f) estado = Estado.Mirando;
            else if (estado == Estado.Saliendo && t <= 0f)
            {
                // la cámara vuelve exactamente a su sitio en el jugador
                camara.localPosition = camLocalPos;
                camara.localRotation = camLocalRot;
                estado = Estado.Cerrado;
                AlTerminar();
                jugador.TerminarFoco(this);
            }
        }

        /// <summary>Volumen trigger para que el rayo del jugador lo encuentre (no bloquea el paso).</summary>
        protected void CrearVolumen(Vector3 centro, Vector3 tamano)
        {
            var caja = gameObject.AddComponent<BoxCollider>();
            caja.isTrigger = true;
            caja.center = centro;
            caja.size = tamano;
        }
    }
}
