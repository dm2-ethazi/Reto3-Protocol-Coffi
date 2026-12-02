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
        [SerializeField] private Transform camara;

        [Header("Movimiento")]
        [SerializeField] private float velocidadAndar = 2.5f;
        [SerializeField] private float velocidadCorrer = 4.5f;
        [SerializeField] private float gravedad = -15f;
        [Tooltip("Altura del salto en metros")]
        [SerializeField] private float alturaSalto = 1.0f;
        [Tooltip("Margen tras dejar el suelo en el que aún se puede saltar (bordes de escalones)")]
        [SerializeField] private float margenSalto = 0.12f;

        [Header("Cámara")]
        [SerializeField] private float sensibilidadRaton = 0.12f;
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

        private void Awake()
        {
            controlador = GetComponent<CharacterController>();
            if (camara == null && Camera.main != null) camara = Camera.main.transform;
        }

        private void Start()
        {
            BloquearCursor(true);
            AlCambiarAjustes();
            Anuario.Juego.AjustesJuego.Cambiado += AlCambiarAjustes;
        }

        private void OnDestroy() => Anuario.Juego.AjustesJuego.Cambiado -= AlCambiarAjustes;

        // campo de visión y antialiasing de la cámara del jugador (menú de ajustes)
        private void AlCambiarAjustes() => Anuario.Juego.AjustesJuego.AplicarCamara(camara != null ? camara.GetComponent<Camera>() : Camera.main, Anuario.Juego.AjustesJuego.Actual);

        private void Update()
        {
            var teclado = Keyboard.current;
            var raton = Mouse.current;
            if (teclado == null || raton == null || Bloqueado) return;

            if (teclado.escapeKey.wasPressedThisFrame) BloquearCursor(false);
            else if (!cursorBloqueado && raton.leftButton.wasPressedThisFrame) BloquearCursor(true);

            if (cursorBloqueado) Mirar(raton.delta.ReadValue());
            Mover(teclado);
        }

        private void Mirar(Vector2 delta)
        {
            var a = Anuario.Juego.AjustesJuego.Actual;
            float s = sensibilidadRaton * a.sensibilidad;
            transform.Rotate(Vector3.up, delta.x * s);
            pitch = Mathf.Clamp(pitch - delta.y * s * (a.invertirY ? -1f : 1f), -limiteVertical, limiteVertical);
            if (camara != null) camara.localRotation = Quaternion.Euler(pitch, 0f, 0f);
        }

        private void Mover(Keyboard teclado)
        {
            Vector2 entrada = Vector2.zero;
            if (teclado.wKey.isPressed || teclado.upArrowKey.isPressed) entrada.y += 1;
            if (teclado.sKey.isPressed || teclado.downArrowKey.isPressed) entrada.y -= 1;
            if (teclado.dKey.isPressed || teclado.rightArrowKey.isPressed) entrada.x += 1;
            if (teclado.aKey.isPressed || teclado.leftArrowKey.isPressed) entrada.x -= 1;
            entrada = Vector2.ClampMagnitude(entrada, 1f);

            float velocidad = teclado.leftShiftKey.isPressed ? velocidadCorrer : velocidadAndar;
            Vector3 horizontal = (transform.right * entrada.x + transform.forward * entrada.y) * velocidad;

            if (controlador.isGrounded) { ultimoEnSuelo = Time.time; if (velocidadVertical < 0f) velocidadVertical = -2f; }

            // salto: v = raíz(2·g·h); vale en el suelo o justo después de dejarlo
            if (teclado.spaceKey.wasPressedThisFrame && Time.time - ultimoEnSuelo <= margenSalto && velocidadVertical <= 0f)
            {
                velocidadVertical = Mathf.Sqrt(2f * -gravedad * alturaSalto);
                ultimoEnSuelo = -1f;
            }
            velocidadVertical += gravedad * Time.deltaTime;

            var choques = controlador.Move((horizontal + Vector3.up * velocidadVertical) * Time.deltaTime);
            if ((choques & CollisionFlags.Above) != 0 && velocidadVertical > 0f) velocidadVertical = 0f;   // cabeza contra el techo
        }

        public void BloquearCursor(bool bloquear)
        {
            cursorBloqueado = bloquear;
            Cursor.lockState = bloquear ? CursorLockMode.Locked : CursorLockMode.None;
            Cursor.visible = !bloquear;
        }
    }
}
