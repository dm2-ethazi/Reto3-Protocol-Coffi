using UnityEngine;
using UnityEngine.InputSystem;

namespace Anuario.Jugador
{
    /// <summary>
    /// Entrada del juego. Todas las acciones están en Resources/Anuario.inputactions (Input System):
    /// mapa "Jugador" (Move, Look, Sprint, Jump, Interact, Close, Pause, Cast, NextSpell, PreviousSpell, Spell1-3,
    /// GraphicsPreset) y mapa "Menus" (Navigate, Submit, NextTab, PreviousTab, Apply, ResetDefaults).
    /// Las teclas y botones se cambian en ese asset, no aquí: este script solo lee las acciones por su nombre.
    /// Funciona con teclado y ratón o con mando (Xbox, PlayStation o cualquiera que reconozca el Input System),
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

        // ------------------------------------------------------------------ acciones
        private static InputActionAsset acciones;
        private static InputAction move, look, sprint, jump, interact, close, pause, cast, nextSpell, previousSpell,
                                   spell1, spell2, spell3, graphicsPreset;
        private static InputAction navigate, submit, nextTab, previousTab, apply, resetDefaults;

        /// <summary>Al entrar en juego (también sin recarga de dominio) se vuelven a cargar las acciones.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.SubsystemRegistration)]
        private static void Reiniciar()
        {
            InputSystem.onActionChange -= AlCambiarAccion;
            acciones = null;
            UsandoMando = false;
            frameVisto = -1;
        }

        /// <summary>Carga Anuario.inputactions la primera vez y activa sus dos mapas. Falso si falta el asset.</summary>
        private static bool Listo()
        {
            if (acciones != null) return true;
            acciones = Resources.Load<InputActionAsset>("Anuario");
            if (acciones == null)
            {
                Debug.LogError("Entrada: falta Assets/_Anuario/Resources/Anuario.inputactions; el juego no responde a la entrada.");
                return false;
            }
            var j = acciones.FindActionMap("Jugador", true);
            move = j.FindAction("Move", true);
            look = j.FindAction("Look", true);
            sprint = j.FindAction("Sprint", true);
            jump = j.FindAction("Jump", true);
            interact = j.FindAction("Interact", true);
            close = j.FindAction("Close", true);
            pause = j.FindAction("Pause", true);
            cast = j.FindAction("Cast", true);
            nextSpell = j.FindAction("NextSpell", true);
            previousSpell = j.FindAction("PreviousSpell", true);
            spell1 = j.FindAction("Spell1", true);
            spell2 = j.FindAction("Spell2", true);
            spell3 = j.FindAction("Spell3", true);
            graphicsPreset = j.FindAction("GraphicsPreset", true);
            var m = acciones.FindActionMap("Menus", true);
            navigate = m.FindAction("Navigate", true);
            submit = m.FindAction("Submit", true);
            nextTab = m.FindAction("NextTab", true);
            previousTab = m.FindAction("PreviousTab", true);
            apply = m.FindAction("Apply", true);
            resetDefaults = m.FindAction("ResetDefaults", true);
            acciones.Enable();
            InputSystem.onActionChange += AlCambiarAccion;
            return true;
        }

        /// <summary>Cada acción que se dispara dice con qué dispositivo se ha hecho (para los iconos de los avisos).</summary>
        private static void AlCambiarAccion(object obj, InputActionChange cambio)
        {
            if (cambio != InputActionChange.ActionPerformed || obj is not InputAction a || a.activeControl == null) return;
            var d = a.activeControl.device;
            if (d is Gamepad) UsandoMando = true;
            else if (d is Keyboard || d is Mouse) UsandoMando = false;
        }

        private static bool Pulsado(InputAction a) => Listo() && a.WasPressedThisFrame();
        private static bool Mantenido(InputAction a) => Listo() && a.IsPressed();
        private static bool DeMando(InputAction a) => a.activeControl != null && a.activeControl.device is Gamepad;

        // ------------------------------------------------------------------ juego
        public static Vector2 Mover()
        {
            if (!Listo()) return Vector2.zero;
            return Vector2.ClampMagnitude(move.ReadValue<Vector2>(), 1f);
        }

        /// <summary>Giro de cámara en "píxeles de ratón" (la sensibilidad del controlador lo pasa a grados).
        /// El stick derecho gira a velocidad constante, con curva para apuntar fino cerca del centro.</summary>
        public static Vector2 Mirar(bool cursorBloqueado)
        {
            if (!Listo()) return Vector2.zero;
            Vector2 v = look.ReadValue<Vector2>();
            if (DeMando(look))
            {
                v = v * v.magnitude;                                    // curva cuadrática
                return v * 1500f * Time.unscaledDeltaTime;              // ≈ 180 °/s con la sensibilidad por defecto
            }
            return cursorBloqueado ? v : Vector2.zero;                  // el ratón solo gira con el cursor capturado
        }

        public static bool Correr => Mantenido(sprint);
        public static bool Saltar => Pulsado(jump);
        public static bool Usar => Pulsado(interact);
        public static bool Volver => Pulsado(close);
        public static bool Pausa => Pulsado(pause);
        public static bool Lanzar(bool cursorBloqueado) => Pulsado(cast) && (cursorBloqueado || DeMando(cast));
        public static bool SiguientePreajuste => Pulsado(graphicsPreset);

        /// <summary>+1 siguiente hechizo, -1 anterior, 0 nada (rueda del ratón o RB/LB).</summary>
        public static int CambiarHechizo()
        {
            if (Pulsado(nextSpell)) return 1;
            if (Pulsado(previousSpell)) return -1;
            return 0;
        }

        /// <summary>Hechizo elegido directamente con 1, 2, 3 (-1 si nada).</summary>
        public static int HechizoDirecto()
        {
            if (Pulsado(spell1)) return 0;
            if (Pulsado(spell2)) return 1;
            if (Pulsado(spell3)) return 2;
            return -1;
        }

        // ------------------------------------------------------------------ menús
        /// <summary>Dirección de navegación en menús (cruceta, stick izquierdo o flechas), con repetición al mantener.</summary>
        public static Vector2Int Navegar()
        {
            if (!Listo()) return Vector2Int.zero;
            if (frameVisto == Time.frameCount) return Vector2Int.zero;   // una sola lectura por frame
            frameVisto = Time.frameCount;
            Vector2 v = navigate.ReadValue<Vector2>();
            var d = new Vector2Int(Mathf.Abs(v.x) > 0.5f ? (int)Mathf.Sign(v.x) : 0, Mathf.Abs(v.y) > 0.5f ? (int)Mathf.Sign(v.y) : 0);
            if (d.x != 0 && d.y != 0) { if (Mathf.Abs(v.x) > Mathf.Abs(v.y)) d.y = 0; else d.x = 0; }
            var anterior = navAnterior; navAnterior = d;
            if (d == Vector2Int.zero) return d;
            float ahora = Time.unscaledTime;
            if (d != new Vector2Int((int)anterior.x, (int)anterior.y)) { repetirEn = ahora + 0.4f; return d; }   // primera pulsación
            if (ahora >= repetirEn) { repetirEn = ahora + 0.12f; return d; }                                       // mantenida
            return Vector2Int.zero;
        }

        public static bool Aceptar => Pulsado(submit);
        public static bool PestanaSiguiente => Pulsado(nextTab);
        public static bool PestanaAnterior => Pulsado(previousTab);
        public static bool BotonAplicar => Pulsado(apply);          // Y / Triángulo
        public static bool BotonRestablecer => Pulsado(resetDefaults);   // X / Cuadrado

        /// <summary>El nombre del botón de "Usar" para los avisos ("E" o "X").</summary>
        public static string TeclaUsar => UsandoMando ? "X" : "E";
    }
}
