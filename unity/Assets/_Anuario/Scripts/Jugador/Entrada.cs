using Anuario.Interfaz;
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
    ///  Correr              Mayúsculas               stick izquierdo a tope (o mantener L3); con poca inclinación, más despacio
    ///  Saltar              Espacio                  A / Cruz
    ///  Usar                E                        X / Cuadrado
    ///  Volver              Esc                      B / Círculo
    ///  Lanzar hechizo      clic izquierdo           (cada hechizo tiene su botón, abajo)
    ///  Elegir hechizo      rueda / 1 2 3            -
    ///  Rayo                1 + clic                 gatillo derecho (RT / R2)
    ///  Lumos               2 + clic                 Y / Triángulo
    ///  Abrir               3 + clic                 gatillo izquierdo (LT / L2)
    ///  Pausa               Esc                      Start / Options
    ///  Preajuste gráfico   F1                       Select / Share
    ///  En los menús: cruceta o stick para moverse, A para aceptar, B para volver, LB/RB para cambiar de pestaña.
    /// </summary>
    public static class Entrada
    {
        /// <summary>Lo último que se ha tocado es el mando (para enseñar sus botones en los avisos).</summary>
        public static bool UsandoMando { get; private set; }

        /// <summary>Familias de mando: cambian los nombres e iconos de los botones (y el dibujo de Ajustes).</summary>
        public enum TipoMando { Xbox, PlayStation, Switch }

        private static InputDevice ultimoMando;

        /// <summary>Tipo del último mando usado (o del conectado). Sin mando, Xbox, que es el que sale en los mandos genéricos.</summary>
        public static TipoMando Familia => FamiliaDe(ultimoMando != null && ultimoMando.added ? ultimoMando : Gamepad.current);

        /// <summary>Hay algún mando conectado.</summary>
        public static bool HayMando => Gamepad.all.Count > 0;

        /// <summary>Nombre del mando para enseñarlo ("Mando de PlayStation"...).</summary>
        public static string NombreFamilia(TipoMando t) => t switch
        {
            TipoMando.PlayStation => "PlayStation (DualShock / DualSense)", TipoMando.Switch => "Nintendo Switch Pro", _ => Idioma.T("Xbox (y genéricos)", "Xbox (and generic)")
        };

        /// <summary>Familia del mando conectado.</summary>
        private static TipoMando FamiliaDe(InputDevice d)
        {
            if (d == null) return TipoMando.Xbox;
            string s = (d.layout + " " + d.GetType().Name + " " + d.description.manufacturer + " " + d.description.product).ToLowerInvariant();
            if (s.Contains("dualshock") || s.Contains("dualsense") || s.Contains("sony") || s.Contains("playstation")) return TipoMando.PlayStation;
            if (s.Contains("switch") || s.Contains("nintendo")) return TipoMando.Switch;
            return TipoMando.Xbox;
        }

        /// <summary>
        /// Nombre del botón en la familia de mando dada. Claves (por posición, como el Input System): sur, este, oeste, norte,
        /// start, select, lb, rb, lt, rt, stick_l, stick_r, l3, r3, cruceta.
        /// </summary>
        public static string Boton(string clave, TipoMando t)
        {
            switch (t)
            {
                case TipoMando.PlayStation:
                    switch (clave)
                    {
                        case "sur": return Idioma.T("Cruz", "Cross"); case "este": return Idioma.T("Círculo", "Circle"); case "oeste": return Idioma.T("Cuadrado", "Square"); case "norte": return Idioma.T("Triángulo", "Triangle");
                        case "start": return "Options"; case "select": return "Create"; case "lb": return "L1"; case "rb": return "R1";
                        case "lt": return "L2"; case "rt": return "R2"; case "l3": return "L3"; case "r3": return "R3";
                    }
                    break;
                case TipoMando.Switch:
                    switch (clave)
                    {
                        // en Switch la B está abajo y la A a la derecha (al revés que en Xbox)
                        case "sur": return "B"; case "este": return "A"; case "oeste": return "Y"; case "norte": return "X";
                        case "start": return Idioma.T("Botón +", "+ Button"); case "select": return Idioma.T("Botón −", "− Button"); case "lb": return "L"; case "rb": return "R";
                        case "lt": return "ZL"; case "rt": return "ZR"; case "l3": return Idioma.T("Pulsar stick izquierdo", "Press left stick"); case "r3": return Idioma.T("Pulsar stick derecho", "Press right stick");
                    }
                    break;
                default:
                    switch (clave)
                    {
                        case "sur": return "A"; case "este": return "B"; case "oeste": return "X"; case "norte": return "Y";
                        case "start": return Idioma.T("Menú", "Menu"); case "select": return Idioma.T("Vista", "View"); case "lb": return "LB"; case "rb": return "RB";
                        case "lt": return "LT"; case "rt": return "RT"; case "l3": return "L3"; case "r3": return "R3";
                    }
                    break;
            }
            return clave switch { "stick_l" => Idioma.T("Stick izquierdo", "Left stick"), "stick_r" => Idioma.T("Stick derecho", "Right stick"), "cruceta" => Idioma.T("Cruceta", "D-pad"), _ => clave };
        }

        /// <summary>Nombre del botón en el mando que se está usando.</summary>
        public static string Boton(string clave) => Boton(clave, Familia);

        /// <summary>Clave de posición de un control del mando ("&lt;Gamepad&gt;/buttonSouth" -> "sur"), o null si no es del mando.</summary>
        public static string ClaveMando(string ruta) => ruta switch
        {
            "<Gamepad>/buttonSouth" => "sur", "<Gamepad>/buttonEast" => "este", "<Gamepad>/buttonWest" => "oeste", "<Gamepad>/buttonNorth" => "norte",
            "<Gamepad>/start" => "start", "<Gamepad>/select" => "select", "<Gamepad>/leftShoulder" => "lb", "<Gamepad>/rightShoulder" => "rb",
            "<Gamepad>/leftTrigger" => "lt", "<Gamepad>/rightTrigger" => "rt", "<Gamepad>/leftStick" => "stick_l", "<Gamepad>/rightStick" => "stick_r",
            "<Gamepad>/leftStickPress" => "l3", "<Gamepad>/rightStickPress" => "r3", "<Gamepad>/dpad" => "cruceta", _ => null
        };

        /// <summary>Acciones (nombre del Input System) que usan cada botón del mando, para el dibujo de Ajustes: clave -> acciones.</summary>
        public static System.Collections.Generic.Dictionary<string, System.Collections.Generic.List<(string mapa, string accion)>> AccionesDelMando()
        {
            var r = new System.Collections.Generic.Dictionary<string, System.Collections.Generic.List<(string, string)>>();
            if (!Listo()) return r;
            foreach (var mapa in acciones.actionMaps)
                foreach (var a in mapa.actions)
                    foreach (var b in a.bindings)
                    {
                        var k = ClaveMando(b.effectivePath);
                        if (k == null) continue;
                        if (!r.TryGetValue(k, out var l)) r[k] = l = new System.Collections.Generic.List<(string, string)>();
                        if (!l.Contains((mapa.name, a.name))) l.Add((mapa.name, a.name));
                    }
            return r;
        }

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
            ultimoMando = null;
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
            if (d is Gamepad) { UsandoMando = true; ultimoMando = d; }
            else if (d is Keyboard || d is Mouse) UsandoMando = false;
        }

        /// <summary>
        /// Teclas o botones de una acción, leídos de Anuario.inputactions (así la lista de controles de Ajustes no se
        /// desfasa si se cambian): "WASD / Flechas", "Clic izquierdo", "A"... mando = solo los del mando.
        /// </summary>
        public static string Controles(string mapa, string accion, bool mando) => Controles(mapa, accion, mando, Familia);

        /// <summary>Igual, con los nombres de los botones de una familia de mando concreta.</summary>
        public static string Controles(string mapa, string accion, bool mando, TipoMando familia)
        {
            if (!Listo()) return "";
            var a = acciones.FindActionMap(mapa)?.FindAction(accion);
            if (a == null) return "";
            var nombres = new System.Collections.Generic.List<string>();
            var b = a.bindings;
            for (int i = 0; i < b.Count; i++)
            {
                string n;
                if (b[i].isComposite)
                {
                    // compuesto (WASD o flechas): se nombra entero con sus partes
                    var partes = new System.Collections.Generic.List<string>();
                    int k = i + 1;
                    for (; k < b.Count && b[k].isPartOfComposite; k++) partes.Add(b[k].effectivePath);
                    i = k - 1;
                    if (partes.Count == 0 || partes[0].StartsWith("<Gamepad>") != mando) continue;
                    n = partes[0].EndsWith("Arrow") ? Idioma.T("Flechas", "Arrows") : string.Concat(partes.ConvertAll(p => p.Substring(p.LastIndexOf('/') + 1).ToUpperInvariant()));
                    if (n.Length == 4 && n.Contains('W') && n.Contains('A') && n.Contains('S') && n.Contains('D')) n = "WASD";   // el compuesto va arriba, abajo, izquierda, derecha
                }
                else
                {
                    string p = b[i].effectivePath;
                    if (p.StartsWith("<Gamepad>") != mando) continue;
                    n = ClaveMando(p) is string k ? Boton(k, familia) : NombreControl(p);
                }
                if (!nombres.Contains(n)) nombres.Add(n);
            }
            return nombres.Count == 0 ? "—" : string.Join(" / ", nombres);
        }

        /// <summary>Nombre corto en castellano de un control (botones con el nombre de Xbox, como en los avisos).</summary>
        private static string NombreControl(string p)
        {
            switch (p)
            {
                case "<Gamepad>/buttonSouth": return "A";
                case "<Gamepad>/buttonEast": return "B";
                case "<Gamepad>/buttonWest": return "X";
                case "<Gamepad>/buttonNorth": return "Y";
                case "<Gamepad>/start": return "Start";
                case "<Gamepad>/select": return "Select";
                case "<Gamepad>/leftShoulder": return "LB";
                case "<Gamepad>/rightShoulder": return "RB";
                case "<Gamepad>/leftTrigger": return "LT";
                case "<Gamepad>/rightTrigger": return "RT";
                case "<Gamepad>/leftStick": return Idioma.T("Stick izquierdo", "Left stick");
                case "<Gamepad>/rightStick": return Idioma.T("Stick derecho", "Right stick");
                case "<Gamepad>/leftStickPress": return Idioma.T("Pulsar stick izquierdo (L3)", "Press left stick (L3)");
                case "<Gamepad>/rightStickPress": return Idioma.T("Pulsar stick derecho (R3)", "Press right stick (R3)");
                case "<Gamepad>/dpad": return Idioma.T("Cruceta", "D-pad");
                case "<Mouse>/delta": return Idioma.T("Ratón", "Mouse");
                case "<Mouse>/leftButton": return Idioma.T("Clic izquierdo", "Left click");
                case "<Mouse>/rightButton": return Idioma.T("Clic derecho", "Right click");
                case "<Mouse>/scroll/up":
                case "<Mouse>/scroll/down": return Idioma.T("Rueda del ratón", "Mouse wheel");
                case "<Keyboard>/space": return Idioma.T("Espacio", "Space");
                case "<Keyboard>/leftShift": return Idioma.T("Mayús izquierda", "Left Shift");
                case "<Keyboard>/escape": return "Esc";
                case "<Keyboard>/enter": return Idioma.T("Intro", "Enter");
                case "<Keyboard>/numpadEnter": return Idioma.T("Intro", "Enter");
                case "<Keyboard>/tab": return "Tab";
            }
            string t = p.Substring(p.LastIndexOf('/') + 1);
            return t.Length <= 3 ? t.ToUpperInvariant() : char.ToUpperInvariant(t[0]) + t.Substring(1);
        }

        /// <summary>Indica si la acción se pulsó en este fotograma.</summary>
        private static bool Pulsado(InputAction a) => Listo() && a.WasPressedThisFrame();
        /// <summary>Indica si la acción se mantiene pulsada.</summary>
        private static bool Mantenido(InputAction a) => Listo() && a.IsPressed();
        /// <summary>Indica si la acción viene de un mando.</summary>
        private static bool DeMando(InputAction a) => a.activeControl != null && a.activeControl.device is Gamepad;

        // ------------------------------------------------------------------ juego
        /// <summary>Devuelve la dirección de movimiento de teclado o mando.</summary>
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
        /// <summary>Indica si se lanza un hechizo; con ratón exige el cursor bloqueado.</summary>
        public static bool Lanzar(bool cursorBloqueado) => Pulsado(cast) && (cursorBloqueado || DeMando(cast));
        public static bool SiguientePreajuste => Pulsado(graphicsPreset);

        /// <summary>+1 siguiente hechizo, -1 anterior, 0 nada (rueda del ratón o RB/LB).</summary>
        public static int CambiarHechizo()
        {
            if (Pulsado(nextSpell)) return 1;
            if (Pulsado(previousSpell)) return -1;
            return 0;
        }

        /// <summary>Hechizo elegido directamente con 1, 2, 3 del teclado (-1 si nada). Los del mando van en <see cref="HechizoMando"/>.</summary>
        public static int HechizoDirecto()
        {
            if (Pulsado(spell1) && !DeMando(spell1)) return 0;
            if (Pulsado(spell2) && !DeMando(spell2)) return 1;
            if (Pulsado(spell3) && !DeMando(spell3)) return 2;
            return -1;
        }

        /// <summary>Mando: un botón por hechizo que lo lanza directamente (RT Rayo, Y / Triángulo Lumos, LT Abrir); -1 si nada.</summary>
        public static int HechizoMando()
        {
            if (Pulsado(spell1) && DeMando(spell1)) return 0;
            if (Pulsado(spell2) && DeMando(spell2)) return 1;
            if (Pulsado(spell3) && DeMando(spell3)) return 2;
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
        public static string TeclaUsar => UsandoMando ? Boton("oeste") : "E";
        /// <summary>Cómo se lanza cada hechizo (0 Rayo, 1 Lumos, 2 Abrir) para las pistas: "tecla 1" o el botón del mando.</summary>
        public static string TeclaHechizo(int i) => UsandoMando ? Boton(i == 0 ? "rt" : i == 1 ? "norte" : "lt") : Idioma.T($"tecla {i + 1}", $"key {i + 1}");
    }
}
