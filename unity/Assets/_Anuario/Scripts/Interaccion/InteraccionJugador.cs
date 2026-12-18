using Anuario.Jugador;
using UnityEngine;
using UnityEngine.InputSystem;
using Anuario.Interfaz;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Lanza un rayo desde la cámara; si da con un Interactuable cercano muestra su aviso
    /// y la tecla E lo usa. Mientras se mira un retrato bloquea el movimiento del jugador
    /// y E o Esc sirven para salir.
    /// </summary>
    [DefaultExecutionOrder(-50)]
    [RequireComponent(typeof(ControladorPrimeraPersona))]
    public class InteraccionJugador : MonoBehaviour
    {
        [Tooltip("Distancia máxima a la que se puede interactuar con lo que se mira, en metros")]
        [SerializeField] private float alcance = 2.6f;

        private ControladorPrimeraPersona control;
        private Transform camara;
        private Interactuable mirado;
        private InteractuableConFoco enFoco;
        private GUIStyle estilo;
        private readonly RaycastHit[] impactos = new RaycastHit[16];

        public Transform Camara => camara;
        /// <summary>Verdadero mientras la cámara está acercada a un objeto (retrato, atril, nota...): el HUD de juego se aparta.</summary>
        public static bool MirandoObjeto { get; private set; }

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            control = GetComponent<ControladorPrimeraPersona>();
            camara = Camera.main != null ? Camera.main.transform : GetComponentInChildren<Camera>().transform;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            if (enFoco != null)
            {
                Mirar(null);
                if (Anuario.Jugador.Entrada.Usar || Anuario.Jugador.Entrada.Volver) enFoco.Salir();
                return;
            }

            Mirar(Buscar());
            if (mirado != null && mirado.Disponible && Anuario.Jugador.Entrada.Usar) mirado.Interactuar(this);
        }

        /// <summary>
        /// Lo más cercano que se mira. Los volúmenes trigger de niebla o sonido no tapan;
        /// un muro (collider sólido que no es interactuable) sí.
        /// </summary>
        private Interactuable Buscar()
        {
            // el rayo sale un poco por detrás de la cámara: así también detecta un retrato aunque estés pegado a él
            const float atras = 0.4f;
            int n = Physics.RaycastNonAlloc(camara.position - camara.forward * atras, camara.forward, impactos, alcance + atras, ~0, QueryTriggerInteraction.Collide);
            Interactuable mejor = null;
            float dist = float.MaxValue;
            for (int i = 0; i < n; i++)
            {
                var h = impactos[i];
                if (h.distance >= dist || h.collider.transform.IsChildOf(transform)) continue;
                var it = h.collider.GetComponentInParent<Interactuable>();
                if (it != null) { mejor = it; dist = h.distance; }
                else if (!h.collider.isTrigger) { mejor = null; dist = h.distance; }
            }
            return mejor;
        }

        /// <summary>Cambia lo que se mira y avisa a los dos (el que deja de mirarse y el nuevo) para su brillo.</summary>
        private void Mirar(Interactuable nuevo)
        {
            if (nuevo == mirado) return;
            if (mirado != null) mirado.Enfocado(false);
            mirado = nuevo;
            if (mirado != null) mirado.Enfocado(true);
        }

        /// <summary>Se detiene y deja de escuchar eventos.</summary>
        private void OnDisable() { Mirar(null); MirandoObjeto = false; }

        /// <summary>Deja el control al objeto que se mira de cerca.</summary>
        public void EmpezarFoco(InteractuableConFoco r)
        {
            enFoco = r;
            MirandoObjeto = true;
            control.Bloqueado = true;
        }

        /// <summary>Devuelve el control al salir del objeto.</summary>
        public void TerminarFoco(InteractuableConFoco r)
        {
            if (enFoco != r) return;
            enFoco = null;
            MirandoObjeto = false;
            control.Bloqueado = false;
        }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            if (Anuario.Juego.MenuPrincipal.Activo) return;
            string texto = enFoco != null ? (enFoco.Disponible ? Idioma.T("Volver", "Back") : null)
                         : (mirado != null && mirado.Disponible ? mirado.Aviso : null);
            if (string.IsNullOrEmpty(texto)) return;
            Anuario.Interfaz.EstiloUI.Empezar();
            int f = Mathf.Max(18, Mathf.RoundToInt(Screen.height * 0.026f * Anuario.Juego.AjustesJuego.EscalaTexto));
            if (estilo == null || estilo.fontSize != f)
                estilo = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.MiddleCenter, fontSize = f, normal = { textColor = Anuario.Interfaz.EstiloUI.Tinta } };
            // mirando un objeto, "Volver" va abajo a la derecha: en el centro tapaba el libro del atril y las notas
            var zona = enFoco != null ? new Rect(Screen.width * 0.76f, Screen.height * 0.92f, Screen.width * 0.22f, Screen.height * 0.06f)
                                      : new Rect(0, Screen.height * 0.78f, Screen.width, Screen.height * 0.06f);
            // los avisos dicen "E - algo": la E se cambia por el icono de la tecla o del botón del mando
            if (enFoco != null) Anuario.Jugador.Botones.Aviso(zona, Anuario.Jugador.Botones.Accion.Volver, texto, estilo);
            else if (texto.StartsWith("E - ")) Anuario.Jugador.Botones.Aviso(zona, Anuario.Jugador.Botones.Accion.Usar, texto.Substring(4), estilo);
            else
            {
                float wt = estilo.CalcSize(new GUIContent(texto)).x + f * 1.6f, alto = f * 1.9f;
                Anuario.Interfaz.EstiloUI.Panel(new Rect(zona.center.x - wt / 2f, zona.center.y - alto / 2f, wt, alto));
                GUI.Label(zona, texto, estilo);
            }
        }
    }
}
