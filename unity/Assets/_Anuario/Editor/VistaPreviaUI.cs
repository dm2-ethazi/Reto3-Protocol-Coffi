using System.Reflection;
using UnityEditor;
using UnityEngine;

namespace Anuario.Herramientas
{
    /// <summary>
    /// Anuario > Vista previa UI: con el juego en Play, abre las pantallas de menú sin tener que pulsar teclas,
    /// para revisarlas o hacer capturas (menú de pausa y ajustes con cada una de sus pestañas).
    /// </summary>
    public static class VistaPreviaUI
    {
        private const BindingFlags Privado = BindingFlags.Instance | BindingFlags.NonPublic | BindingFlags.Public;

        /// <summary>Muestra el menú de pausa.</summary>
        [MenuItem("Anuario/Vista previa UI/Menú de pausa")]
        public static void Pausa()
        {
            var p = Buscar<Anuario.Jugador.MenuPausa>(); if (p == null) return;
            typeof(Anuario.Jugador.MenuPausa).GetMethod("Abrir", Privado)?.Invoke(p, null);
        }

        /// <summary>Empieza una partida desde el menú.</summary>
        [MenuItem("Anuario/Vista previa UI/Empezar partida (sin menú principal)")]
        public static void EmpezarPartida()
        {
            var m = Buscar<Anuario.Juego.MenuPrincipal>(); if (m == null) return;
            typeof(Anuario.Juego.MenuPrincipal).GetMethod("Empezar", Privado)?.Invoke(m, new object[] { false });
        }

        [MenuItem("Anuario/Vista previa UI/Leer la nota")] public static void LeerNota() => Usar<Anuario.Interaccion.Nota>();
        [MenuItem("Anuario/Vista previa UI/Abrir el anuario del atril")] public static void AbrirAtril() => Usar<Anuario.Interaccion.Atril>();
        /// <summary>Muestra una ficha de personaje.</summary>
        [MenuItem("Anuario/Vista previa UI/Ficha de un retrato")]
        public static void Ficha()
        {
            if (!EditorApplication.isPlaying) { Debug.LogWarning("[Vista previa UI] Solo funciona en Play."); return; }
            Anuario.Interaccion.FichaPersonaje.Abrir("harry-potter", null);
        }

        /// <summary>
        /// Prueba del cofre de Gryffindor: pone al jugador a unos metros de los escombros rompibles, mirándolos,
        /// y lanza el Rayo como si hiciera clic (el proyectil real, con sus choques).
        /// </summary>
        [MenuItem("Anuario/Vista previa UI/Prueba - Rayo a los escombros")]
        public static void RayoEscombros()
        {
            var r = Buscar<Anuario.Interaccion.Rompible>(); var j = Buscar<Anuario.Jugador.ControladorPrimeraPersona>();
            var h = Buscar<Anuario.Magia.Hechizos>(); if (r == null || j == null || h == null) return;
            // si el editor perdió el foco se abre la pausa (tiempo parado): se cierra para que el proyectil avance
            var p = Object.FindFirstObjectByType<Anuario.Jugador.MenuPausa>();
            if (p != null && (bool)(typeof(Anuario.Jugador.MenuPausa).GetField("abierto", Privado)?.GetValue(p) ?? false))
                typeof(Anuario.Jugador.MenuPausa).GetMethod("Cerrar", Privado)?.Invoke(p, null);
            var cc = j.GetComponent<CharacterController>(); cc.enabled = false;
            Vector3 blanco = r.transform.position + Vector3.up * 0.5f, hacia = new Vector3(2.4f, 0f, -3f);
            j.transform.position = r.transform.position + hacia;
            j.transform.rotation = Quaternion.LookRotation(new Vector3(-hacia.x, 0f, -hacia.z));
            cc.enabled = true;
            var cam = Camera.main.transform;
            float pitch = Vector3.SignedAngle(Vector3.ProjectOnPlane(blanco - cam.position, Vector3.up), blanco - cam.position, j.transform.right);
            typeof(Anuario.Jugador.ControladorPrimeraPersona).GetField("pitch", Privado)?.SetValue(j, pitch);
            cam.localRotation = Quaternion.Euler(pitch, 0f, 0f);
            var t = typeof(Anuario.Magia.Hechizos);
            var campo = t.GetField("actual", Privado); campo?.SetValue(h, System.Enum.ToObject(campo.FieldType, 0));
            t.GetMethod("LanzarRayo", Privado)?.Invoke(h, null);
            Debug.Log($"[Prueba] Rayo lanzado desde {cam.position} hacia {blanco}");
        }

        /// <summary>Interactúa con el primer objeto de tipo T como si el jugador pulsara E.</summary>
        private static void Usar<T>() where T : Anuario.Interaccion.Interactuable
        {
            var o = Buscar<T>(); var j = Object.FindFirstObjectByType<Anuario.Interaccion.InteraccionJugador>();
            if (o != null && j != null) o.Interactuar(j);
        }

        [MenuItem("Anuario/Vista previa UI/Ajustes - Pantalla")] public static void A0() => Ajustes(0);
        [MenuItem("Anuario/Vista previa UI/Ajustes - Gráficos")] public static void A1() => Ajustes(1);
        [MenuItem("Anuario/Vista previa UI/Ajustes - Controles")] public static void A2() => Ajustes(2);
        [MenuItem("Anuario/Vista previa UI/Ajustes - Sonido")] public static void A3() => Ajustes(3);
        [MenuItem("Anuario/Vista previa UI/Ajustes - Accesibilidad")] public static void A4() => Ajustes(4);

        /// <summary>Cambia el tipo de mando que se dibuja.</summary>
        [MenuItem("Anuario/Vista previa UI/Ajustes - Controles con otro mando")]
        public static void OtroMando()
        {
            Ajustes(2);
            var a = Buscar<Anuario.Jugador.MenuAjustes>(); if (a == null) return;
            var campo = typeof(Anuario.Jugador.MenuAjustes).GetField("vistaMando", Privado);
            if (campo != null) campo.SetValue(a, ((int)campo.GetValue(a) + 1 + 3) % 3);   // Xbox → PlayStation → Switch
        }

        /// <summary>Abre los ajustes en la pestaña indicada.</summary>
        private static void Ajustes(int pestana)
        {
            var a = Buscar<Anuario.Jugador.MenuAjustes>(); if (a == null) return;
            if (!a.Abierto) a.Abrir(null);
            var campo = typeof(Anuario.Jugador.MenuAjustes).GetField("pestana", Privado);
            if (campo != null) campo.SetValue(a, System.Enum.ToObject(campo.FieldType, pestana));
        }

        private static T Buscar<T>() where T : Object
        {
            if (!EditorApplication.isPlaying) { Debug.LogWarning("[Vista previa UI] Solo funciona en Play."); return null; }
            var o = Object.FindFirstObjectByType<T>();
            if (o == null) Debug.LogWarning($"[Vista previa UI] No hay {typeof(T).Name} en la escena.");
            return o;
        }
    }
}
