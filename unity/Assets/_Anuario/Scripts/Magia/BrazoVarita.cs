using Anuario.Jugador;
using UnityEngine;
using UnityEngine.InputSystem;
using UnityEngine.Rendering;

namespace Anuario.Magia
{
    /// <summary>
    /// Brazo del alumno con la varita en primera persona (modelo generado con TRELLIS en la IA local).
    /// Se cuelga de la cámara al arrancar, se balancea al andar y al mover el ratón, se recoge si hay
    /// un muro justo delante, da un tirón al lanzar un hechizo y se baja mientras el jugador está bloqueado
    /// (mirando un retrato o con el menú de pausa).
    /// </summary>
    [RequireComponent(typeof(ControladorPrimeraPersona))]
    public class BrazoVarita : MonoBehaviour
    {
        [Header("Modelo")]
        [Tooltip("Malla del brazo: la varita apunta a +Z y la manga queda en -Z")]
        [SerializeField] private GameObject modelo;
        [Tooltip("Escala del modelo del brazo")]
        [SerializeField] private float escala = 0.373f;
        [Tooltip("Varita aparte (SM_Varita) que se pone en el puño. Vacío: la varita ya viene en el modelo del brazo")]
        [SerializeField] private GameObject varita;
        [Tooltip("Punta de la varita en coordenadas del modelo (sin escalar), cuando la varita viene en el modelo")]
        [SerializeField] private Vector3 puntaModelo = new Vector3(0.046f, 0.997f, 0.489f);
        [Tooltip("Dónde empieza la varita, en coordenadas del modelo del brazo (sin escalar)")]
        [SerializeField] private Vector3 varitaModelo = new Vector3(-0.078f, -0.105f, 0.33f);
        [Tooltip("Largo de la varita hasta la punta cuando va aparte, en metros")]
        [SerializeField] private float largoVarita = 0.45f;

        [Header("Postura respecto a la cámara")]
        // medidas para que el guante entre por la esquina inferior derecha y la punta quede junto a la mira
        [Tooltip("Posición del brazo respecto a la cámara, en metros locales")]
        [SerializeField] private Vector3 posicion = new Vector3(0.221f, -0.262f, 0.328f);
        [Tooltip("Giro del brazo respecto a la cámara, en grados (x, y, z)")]
        [SerializeField] private Vector3 giro = new Vector3(23.7f, 347.1f, 12.4f);
        [Tooltip("Luz suave pegada a la cámara para que el brazo no quede negro en las zonas oscuras")]
        [SerializeField] private float luzRelleno = 0.2f;

        [Header("Movimiento")]
        [Tooltip("Cuánto se mueve el brazo al mover el ratón")]
        [SerializeField] private float balanceoRaton = 0.0009f;
        [Tooltip("Amplitud del balanceo al andar, en metros")]
        [SerializeField] private float balanceoPaso = 0.012f;
        [Tooltip("Pasos por segundo del balanceo al andar")]
        [SerializeField] private float frecuenciaPaso = 1.7f;
        [Tooltip("Retroceso del brazo al lanzar un hechizo, en metros")]
        [SerializeField] private float tiron = 0.07f;

        private ControladorPrimeraPersona control;
        private CharacterController cc;
        private Transform camara, raiz;
        private Vector3 inercia, impulso;
        private float fasePaso, bajado, recogido;

        /// <summary>Punta de la varita: de aquí salen los hechizos y la luz de Lumos.</summary>
        public Transform Punta { get; private set; }

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            control = GetComponent<ControladorPrimeraPersona>();
            cc = GetComponent<CharacterController>();
            var cam = Camera.main != null ? Camera.main : GetComponentInChildren<Camera>();
            if (cam == null) { Debug.LogError($"BrazoVarita en '{name}': no encuentro la cámara del jugador."); enabled = false; return; }
            camara = cam.transform;
            // el brazo está a 10-60 cm del ojo: con el plano cercano por defecto (0,3 m) se cortaría
            if (cam.nearClipPlane > 0.05f) cam.nearClipPlane = 0.05f;

            raiz = new GameObject("Brazo").transform;
            raiz.SetParent(camara, false);
            raiz.SetLocalPositionAndRotation(posicion, Quaternion.Euler(giro));

            Transform malla = raiz;
            if (modelo != null)
            {
                var inst = Instantiate(modelo, raiz, false);
                inst.name = "Brazo_Modelo";
                inst.transform.localScale = Vector3.one * escala;
                foreach (var c in inst.GetComponentsInChildren<Collider>()) Destroy(c);
                foreach (var r in inst.GetComponentsInChildren<Renderer>())
                {
                    r.shadowCastingMode = ShadowCastingMode.Off;   // su sombra caería en sitios raros al ir pegado a la cámara
                    r.lightProbeUsage = LightProbeUsage.Off;
                }
                malla = inst.transform;
            }
            else Debug.LogError($"BrazoVarita en '{name}': falta asignar el modelo del brazo.");

            if (luzRelleno > 0f)
            {
                var relleno = new GameObject("Luz_Relleno_Brazo").AddComponent<Light>();
                relleno.transform.SetParent(camara, false);
                relleno.transform.localPosition = new Vector3(0.05f, 0.05f, 0.1f);
                relleno.type = LightType.Point;
                relleno.range = 0.9f;   // solo alcanza al brazo (y a un muro si estás pegado a él)
                relleno.intensity = luzRelleno;
                relleno.color = new Color(1f, 0.85f, 0.7f);
                relleno.shadows = LightShadows.None;
            }

            Transform palo = malla;
            if (varita != null)
            {
                var v = Instantiate(varita, malla, false);
                v.name = "Varita";
                v.transform.localPosition = varitaModelo;
                foreach (var c in v.GetComponentsInChildren<Collider>()) Destroy(c);
                foreach (var r in v.GetComponentsInChildren<Renderer>()) { r.shadowCastingMode = ShadowCastingMode.Off; r.lightProbeUsage = LightProbeUsage.Off; }
                palo = v.transform;
            }

            Punta = new GameObject("Punta_Varita").transform;
            Punta.SetParent(palo, false);
            Punta.localPosition = varita != null ? new Vector3(0f, 0f, largoVarita) : puntaModelo;
        }

        /// <summary>Tirón hacia atrás y arriba al lanzar.</summary>
        public void Lanzar() => impulso += new Vector3(0f, tiron * 0.35f, -tiron);

        /// <summary>Se ajusta en cada fotograma, después de moverse lo demás.</summary>
        private void LateUpdate()
        {
            float dt = Time.deltaTime;

            // balanceo con el ratón: el brazo se queda un poco atrás al girar
            Vector2 d = !control.Bloqueado && Cursor.lockState == CursorLockMode.Locked ? Anuario.Jugador.Entrada.Mirar(true) : Vector2.zero;   // ratón o stick derecho
            inercia = Vector3.Lerp(inercia, new Vector3(-d.x, -d.y, 0f) * balanceoRaton, 1f - Mathf.Exp(-10f * dt));
            inercia = Vector3.ClampMagnitude(inercia, 0.03f);

            // paso: un ocho suave proporcional a la velocidad
            Vector3 v = cc.velocity; v.y = 0f;
            float rapidez = Mathf.Clamp01(v.magnitude / 4.5f);
            fasePaso += dt * frecuenciaPaso * Mathf.PI * 2f * Mathf.Lerp(0.6f, 1.3f, rapidez) * (rapidez > 0.05f ? 1f : 0f);
            Vector3 paso = new Vector3(Mathf.Cos(fasePaso * 0.5f), Mathf.Abs(Mathf.Sin(fasePaso * 0.5f)) * -1f, 0f) * balanceoPaso * rapidez;

            // tirón del hechizo: muelle que vuelve solo
            impulso = Vector3.Lerp(impulso, Vector3.zero, 1f - Mathf.Exp(-9f * dt));

            // muro delante: recoger el brazo para que no lo atraviese
            float libre = Physics.SphereCast(camara.position, 0.08f, camara.forward, out var h, 0.75f, ~0, QueryTriggerInteraction.Ignore) && !h.collider.transform.IsChildOf(transform)
                ? h.distance : 0.75f;
            recogido = Mathf.Lerp(recogido, Mathf.Clamp01((0.75f - libre) / 0.5f), 1f - Mathf.Exp(-12f * dt));

            // bloqueado (retrato, pausa): el brazo baja fuera de la vista
            bajado = Mathf.MoveTowards(bajado, control.Bloqueado ? 1f : 0f, dt * 3f);

            raiz.localPosition = posicion + inercia + paso + impulso
                               + new Vector3(0.03f, -0.06f, -0.22f) * recogido
                               + new Vector3(0f, -0.35f, -0.05f) * Mathf.SmoothStep(0f, 1f, bajado);
            raiz.localRotation = Quaternion.Euler(giro + new Vector3(impulso.y * -180f + recogido * 25f, inercia.x * 400f, inercia.x * -300f));
        }
    }
}
