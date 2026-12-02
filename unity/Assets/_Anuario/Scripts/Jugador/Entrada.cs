using UnityEngine;
using UnityEngine.InputSystem;

namespace Anuario.Jugador
{
    /// <summary>
    /// Entrada del juego con teclado y ratón o con mando (Xbox, PlayStation o cualquiera que reconozca el Input System),
    /// a la vez y sin configurar nada: se juega con lo que se toque.
    ///
    ///  Acción              Teclado y ratón          Mando
    ///  Moverse             WASD / flechas           stick izquierdo
    ///  Mirar               ratón                    stick derecho
    ///  Correr              Mayúsculas               pulsar el stick izquierdo (L3)
    ///  Saltar              Espacio                  A / Cruz
    ///  Usar                E                        X / Cuadrado
    ///  Volver              Esc                      B / Círculo
    ///  Lanzar hechizo      clic izquierdo           gatillo derecho (RT / R2)
    ///  Hechizo siguiente   rueda / 1 2 3            RB / R1 (LB / L1 el anterior)
    ///  Pausa               Esc                      Start / Options
    ///  Preajuste gráfico   F1                       Select / Share
    ///  En los menús: cruceta o stick para moverse, A para aceptar, B para volver, LB/RB para cambiar de pestaña.
    /// </summary>
    public static class Entrada
    {
        /// <summary>Lo último que se ha tocado es el mando (para enseñar sus botones en los avisos).</summary>
        public static bool UsandoMando { get; private set; }

        private static int frameVisto = -1;
        private static Vector2 navAnterior;
        private static float repetirEn;

        private static Gamepad M => Gamepad.current;
        private static Keyboard T => Keyboard.current;
        private static Mouse R => Mouse.current;

        /// <summary>Se llama al principio de cada consulta: decide si se está usando el mando.</summary>
        private static void Mirar_dispositivo()
        {
            if (frameVisto == Time.frameCount) return;
            frameVisto = Time.frameCount;
            var m = M;
            if (m != null && (m.leftStick.ReadValue().sqrMagnitude > 0.04f || m.rightStick.ReadValue().sqrMagnitude > 0.04f ||
                              m.buttonSouth.isPressed || m.buttonWest.isPressed || m.buttonEast.isPressed || m.buttonNorth.isPressed ||
                              m.startButton.isPressed || m.rightTrigger.ReadValue() > 0.3f || m.dpad.ReadValue().sqrMagnitude > 0.1f))
                UsandoMando = true;
            else if ((T != null && T.anyKey.isPressed) || (R != null && (R.delta.ReadValue().sqrMagnitude > 4f || R.leftButton.isPressed)))
                UsandoMando = false;
        }

        private static Vector2 ZonaMuerta(Vector2 v, float muerta = 0.18f)
        {
            float l = v.magnitude;
            if (l < muerta) return Vector2.zero;
            return v / l * Mathf.Min(1f, (l - muerta) / (1f - muerta));
        }

        // ------------------------------------------------------------------ juego
        public static Vector2 Mover()
        {
            Mirar_dispositivo();
            Vector2 v = Vector2.zero;
            if (T != null)
            {
                if (T.wKey.isPressed || T.upArrowKey.isPressed) v.y += 1;
                if (T.sKey.isPressed || T.downArrowKey.isPressed) v.y -= 1;
                if (T.dKey.isPressed || T.rightArrowKey.isPressed) v.x += 1;
                if (T.aKey.isPressed || T.leftArrowKey.isPressed) v.x -= 1;
            }
            if (M != null) v += ZonaMuerta(M.leftStick.ReadValue());
            return Vector2.ClampMagnitude(v, 1f);
        }

        /// <summary>Giro de cámara en "píxeles de ratón" (la sensibilidad del controlador lo pasa a grados).
        /// El stick derecho gira a velocidad constante, con curva para apuntar fino cerca del centro.</summary>
        public static Vector2 Mirar(bool cursorBloqueado)
        {
            Mirar_dispositivo();
            Vector2 d = cursorBloqueado && R != null ? R.delta.ReadValue() : Vector2.zero;
            if (M != null)
            {
                var s = ZonaMuerta(M.rightStick.ReadValue(), 0.12f);
                s = s * s.magnitude;                                    // curva cuadrática
                d += s * 1500f * Time.unscaledDeltaTime;                // ≈ 180 °/s con la sensibilidad por defecto
            }
            return d;
        }

        public static bool Correr => (T != null && T.leftShiftKey.isPressed) || (M != null && M.leftStickButton.isPressed);
        public static bool Saltar => (T != null && T.spaceKey.wasPressedThisFrame) || (M != null && M.buttonSouth.wasPressedThisFrame);
        public static bool Usar => (T != null && T.eKey.wasPressedThisFrame) || (M != null && M.buttonWest.wasPressedThisFrame);
        public static bool Volver => (T != null && T.escapeKey.wasPressedThisFrame) || (M != null && M.buttonEast.wasPressedThisFrame);
        public static bool Pausa => (T != null && T.escapeKey.wasPressedThisFrame) || (M != null && M.startButton.wasPressedThisFrame);
        public static bool Lanzar(bool cursorBloqueado) => (cursorBloqueado && R != null && R.leftButton.wasPressedThisFrame) || (M != null && M.rightTrigger.wasPressedThisFrame);
        public static bool SiguientePreajuste => (T != null && T.f1Key.wasPressedThisFrame) || (M != null && M.selectButton.wasPressedThisFrame);

        /// <summary>+1 siguiente hechizo, -1 anterior, 0 nada (rueda del ratón o RB/LB).</summary>
        public static int CambiarHechizo()
        {
            int c = 0;
            if (R != null) { float r = R.scroll.ReadValue().y; if (r > 0.1f) c = -1; else if (r < -0.1f) c = 1; }
            if (M != null) { if (M.rightShoulder.wasPressedThisFrame) c = 1; else if (M.leftShoulder.wasPressedThisFrame) c = -1; }
            return c;
        }

        /// <summary>Hechizo elegido directamente con 1, 2, 3 (-1 si nada).</summary>
        public static int HechizoDirecto()
        {
            if (T == null) return -1;
            if (T.digit1Key.wasPressedThisFrame) return 0;
            if (T.digit2Key.wasPressedThisFrame) return 1;
            if (T.digit3Key.wasPressedThisFrame) return 2;
            return -1;
        }

        // ------------------------------------------------------------------ menús
        /// <summary>Dirección de navegación en menús (cruceta, stick izquierdo o flechas), con repetición al mantener.</summary>
        public static Vector2Int Navegar()
        {
            Mirar_dispositivo();
            Vector2 v = Vector2.zero;
            if (M != null) { v = M.dpad.ReadValue(); if (v.sqrMagnitude < 0.1f) v = ZonaMuerta(M.leftStick.ReadValue(), 0.5f); }
            if (T != null)
            {
                if (T.upArrowKey.isPressed) v.y = 1; else if (T.downArrowKey.isPressed) v.y = -1;
                if (T.rightArrowKey.isPressed) v.x = 1; else if (T.leftArrowKey.isPressed) v.x = -1;
            }
            var d = new Vector2Int(Mathf.Abs(v.x) > 0.5f ? (int)Mathf.Sign(v.x) : 0, Mathf.Abs(v.y) > 0.5f ? (int)Mathf.Sign(v.y) : 0);
            if (d.x != 0 && d.y != 0) { if (Mathf.Abs(v.x) > Mathf.Abs(v.y)) d.y = 0; else d.x = 0; }
            var anterior = navAnterior; navAnterior = d;
            if (d == Vector2Int.zero) return d;
            float ahora = Time.unscaledTime;
            if (d != new Vector2Int((int)anterior.x, (int)anterior.y)) { repetirEn = ahora + 0.4f; return d; }   // primera pulsación
            if (ahora >= repetirEn) { repetirEn = ahora + 0.12f; return d; }                                       // mantenida
            return Vector2Int.zero;
        }

        public static bool Aceptar => (M != null && M.buttonSouth.wasPressedThisFrame) || (T != null && (T.enterKey.wasPressedThisFrame || T.numpadEnterKey.wasPressedThisFrame));
        public static bool PestanaSiguiente => (M != null && M.rightShoulder.wasPressedThisFrame) || (T != null && T.eKey.wasPressedThisFrame);
        public static bool PestanaAnterior => (M != null && M.leftShoulder.wasPressedThisFrame) || (T != null && T.qKey.wasPressedThisFrame);
        public static bool BotonAplicar => M != null && M.buttonNorth.wasPressedThisFrame;      // Y / Triángulo
        public static bool BotonRestablecer => M != null && M.buttonWest.wasPressedThisFrame;   // X / Cuadrado

        /// <summary>El nombre del botón de "Usar" para los avisos ("E" o "X").</summary>
        public static string TeclaUsar => UsandoMando ? "X" : "E";
    }
}
