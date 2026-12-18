using UnityEngine;
using UnityEngine.InputSystem;

namespace Anuario.Jugador
{
    /// <summary>
    /// Movimiento en primera persona para recorrer la sala.
    /// WASD o flechas para andar, ratón para mirar, Shift para ir más rápido, Espacio para saltar.
    /// Esc libera el cursor (y MenuPausa abre la pausa); clic izquierdo lo vuelve a capturar.
    /// Usa CharacterController, así que los muros y columnas bloquean el paso.
    /// </summary>
    [RequireComponent(typeof(CharacterController))]
    public class ControladorPrimeraPersona : MonoBehaviour
    {
        [Header("Referencias")]
        [Tooltip("Cámara en primera persona (hija del jugador); gira arriba y abajo con el ratón")]
        [SerializeField] private Transform camara;

        [Header("Movimiento")]
        [Tooltip("Velocidad al andar, en m/s")]
        [SerializeField] private float velocidadAndar = 2.5f;
        [Tooltip("Velocidad al correr, en m/s")]
        [SerializeField] private float velocidadCorrer = 4.5f;
        [Tooltip("Mando: a partir de esta inclinación del stick (0-1) se pasa de andar a correr")]
        [SerializeField, Range(0.5f, 0.95f)] private float inclinacionAndar = 0.75f;
        [Tooltip("Gravedad, en m/s² (negativa: hacia abajo)")]
        [SerializeField] private float gravedad = -15f;
        [Tooltip("Altura del salto en metros")]
        [SerializeField] private float alturaSalto = 1.0f;
        [Tooltip("Margen tras dejar el suelo en el que aún se puede saltar (bordes de escalones)")]
        [SerializeField] private float margenSalto = 0.12f;

        [Header("Cámara")]
        [Tooltip("Sensibilidad base del ratón, en grados por unidad de movimiento (se multiplica por la de los ajustes)")]
        [SerializeField] private float sensibilidadRaton = 0.12f;
        [Tooltip("Máximo que se puede mirar arriba o abajo, en grados")]
        [SerializeField] private float limiteVertical = 80f;

        private CharacterController controlador;
        private float pitch;
        private float velocidadVertical;
        private bool cursorBloqueado;
        private float ultimoEnSuelo = -1f;

        /// <summary>
        /// Mientras es verdadero el jugador no se mueve ni mira (p. ej. al contemplar un retrato
        /// o con el menú abierto). Esc tampoco suelta el cursor: lo gestiona quien bloquea.
        /// </summary>
        public bool Bloqueado { get; set; }

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            controlador = GetComponent<CharacterController>();
            if (camara == null && Camera.main != null) camara = Camera.main.transform;
        }

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            BloquearCursor(true);
            AlCambiarAjustes();
            Anuario.Juego.AjustesJuego.Cambiado += AlCambiarAjustes;
        }

        /// <summary>Libera lo creado y deja de escuchar eventos.</summary>
        private void OnDestroy() => Anuario.Juego.AjustesJuego.Cambiado -= AlCambiarAjustes;

        // campo de visión y antialiasing de la cámara del jugador (menú de ajustes)
        private void AlCambiarAjustes() => Anuario.Juego.AjustesJuego.AplicarCamara(camara != null ? camara.GetComponent<Camera>() : Camera.main, Anuario.Juego.AjustesJuego.Actual);

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            if (Bloqueado) return;
            var teclado = Keyboard.current;
            var raton = Mouse.current;
            if (teclado != null && teclado.escapeKey.wasPressedThisFrame) BloquearCursor(false);
            else if (!cursorBloqueado && ((raton != null && raton.leftButton.wasPressedThisFrame) || Entrada.UsandoMando)) BloquearCursor(true);

            // teclado y ratón o mando (Entrada.cs)
            if (cursorBloqueado) Mirar(Entrada.Mirar(true));
            Mover();
        }

        /// <summary>Gira la cámara y el cuerpo.</summary>
        private void Mirar(Vector2 delta)
        {
            var a = Anuario.Juego.AjustesJuego.Actual;
            float s = sensibilidadRaton * a.sensibilidad;
            transform.Rotate(Vector3.up, delta.x * s);
            pitch = Mathf.Clamp(pitch - delta.y * s * (a.invertirY ? -1f : 1f), -limiteVertical, limiteVertical);
            if (camara != null) camara.localRotation = Quaternion.Euler(pitch, 0f, 0f);
        }

        /// <summary>Mueve a la persona jugadora y aplica la gravedad.</summary>
        private void Mover()
        {
            Vector2 entrada = Entrada.Mover();
            float velocidad = Entrada.Correr ? velocidadCorrer : velocidadAndar;
            if (Entrada.UsandoMando && !Entrada.Correr)
            {
                // con el stick la velocidad sigue a cuánto se inclina: poco = paso lento, hasta 3/4 = andar, a tope = correr
                float m = entrada.magnitude;
                velocidad = m <= inclinacionAndar
                    ? velocidadAndar * m / inclinacionAndar
                    : Mathf.Lerp(velocidadAndar, velocidadCorrer, (m - inclinacionAndar) / (1f - inclinacionAndar));
                if (m > 1e-4f) entrada /= m;   // la magnitud ya va en la velocidad: aquí solo la dirección
            }
            Vector3 horizontal = (transform.right * entrada.x + transform.forward * entrada.y) * velocidad;

            if (controlador.isGrounded) { ultimoEnSuelo = Time.time; if (velocidadVertical < 0f) velocidadVertical = -2f; }

            // salto: v = raíz(2·g·h); vale en el suelo o justo después de dejarlo
            if (Entrada.Saltar && Time.time - ultimoEnSuelo <= margenSalto && velocidadVertical <= 0f)
            {
                velocidadVertical = Mathf.Sqrt(2f * -gravedad * alturaSalto);
                ultimoEnSuelo = -1f;
            }
            velocidadVertical += gravedad * Time.deltaTime;

            var choques = controlador.Move((horizontal + Vector3.up * velocidadVertical) * Time.deltaTime);
            if ((choques & CollisionFlags.Above) != 0 && velocidadVertical > 0f) velocidadVertical = 0f;   // cabeza contra el techo
        }

        /// <summary>Bloquea u oculta el cursor, o lo libera.</summary>
        public void BloquearCursor(bool bloquear)
        {
            cursorBloqueado = bloquear;
            Cursor.lockState = bloquear ? CursorLockMode.Locked : CursorLockMode.None;
            Cursor.visible = !bloquear;
        }
    }
}
