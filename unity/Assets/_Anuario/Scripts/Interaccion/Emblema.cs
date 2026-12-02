using Anuario.Juego;
using Anuario.Magia;
using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Emblema de una casa (el objeto se llama Emblema_<Casa>). Con E se recoge y hay que llevarlo al atril del vestíbulo.
    /// Según dónde esté:
    ///  - dentro de un cofre (a menos de 1 m): aparece flotando encima cuando el cofre se abre;
    ///  - junto a un sello (a menos de 2,5 m): aparece cuando el sello se rompe;
    ///  - el de Ravenclaw está escrito con tinta invisible: solo se ve (y se puede coger) con Lumos encendido y cerca;
    ///  - dentro de una jaula (a menos de 1,5 m): aparece cuando la jaula sube (al derribar las llaves aladas de su casa).
    /// </summary>
    public class Emblema : Interactuable
    {
        [SerializeField] private float distanciaLumos = 6f;

        private Casa casa;
        private bool soloLumos;
        private Cofre cofre;
        private Sello sello;
        private JaulaEmblema jaula;
        private Renderer[] renders;
        private Collider[] colisiones;
        private Light brillo;
        private Vector3 basePos;
        private float aparicion;

        public override string Aviso => $"E - Coger el emblema de {casa}";
        public override bool Disponible => Visible;

        private bool Visible =>
            !Progreso.Encontrado(casa)
            && (cofre == null || cofre.Abierto)
            && (sello == null || sello.Roto)
            && (jaula == null || jaula.Abierta)
            && (jaula != null || !soloLumos || (Hechizos.LumosActivo && Vector3.Distance(Hechizos.PosicionVarita, transform.position) < distanciaLumos));

        private void Start()
        {
            Progreso.TryCasa(name, out casa);
            if (Progreso.Encontrado(casa)) { gameObject.SetActive(false); return; }
            soloLumos = casa == Casa.Ravenclaw;
            cofre = Cercano<Cofre>(1.0f);
            sello = Cercano<Sello>(2.5f);
            jaula = Cercano<JaulaEmblema>(1.5f);
            if (jaula != null) { cofre = null; sello = null; soloLumos = false; }   // dentro de su jaula: lo abren las llaves aladas
            // sin la caja "Colision" (su render está apagado: si se encendiera, el emblema saldría dentro de un cubo)
            renders = System.Array.FindAll(GetComponentsInChildren<Renderer>(), r => r.name != "Colision");
            colisiones = GetComponentsInChildren<Collider>();
            foreach (var c in colisiones) c.isTrigger = true;          // no estorba el paso; el rayo de E lo encuentra igual
            basePos = transform.position;
            brillo = new GameObject("Brillo").AddComponent<Light>();
            brillo.transform.SetParent(transform, false);
            brillo.transform.localPosition = Vector3.up * 0.2f;
            brillo.type = LightType.Point; brillo.range = 2.2f; brillo.shadows = LightShadows.None;
            brillo.color = soloLumos ? new Color(0.55f, 0.7f, 1f) : new Color(1f, 0.82f, 0.45f);
            Mostrar(0f);
        }

        private T Cercano<T>(float radio) where T : Component
        {
            T mejor = null; float d = radio;
            foreach (var x in FindObjectsByType<T>(FindObjectsSortMode.None))
            {
                float dx = Vector3.Distance(x.transform.position, transform.position);
                if (dx < d) { d = dx; mejor = x; }
            }
            return mejor;
        }

        private void Update()
        {
            aparicion = Mathf.MoveTowards(aparicion, Visible ? 1f : 0f, Time.deltaTime * (soloLumos ? 3f : 1.2f));
            Mostrar(aparicion);
            if (aparicion > 0f)
            {
                // flota y gira despacio; si sale de un cofre, sube por encima de él
                float sube = cofre != null ? 0.45f * Mathf.SmoothStep(0, 1, aparicion) : 0f;
                transform.position = basePos + Vector3.up * (sube + 0.05f * Mathf.Sin(Time.time * 2f));
                transform.Rotate(0f, 40f * Time.deltaTime, 0f, Space.World);
            }
        }

        private void Mostrar(float k)
        {
            bool ver = k > 0.02f;
            foreach (var r in renders) r.enabled = ver;
            foreach (var c in colisiones) c.enabled = ver;
            if (brillo != null) brillo.intensity = 1.6f * k;
        }

        public override void Interactuar(InteraccionJugador jugador)
        {
            if (!Visible) return;
            Progreso.Encontrar(casa);
            gameObject.SetActive(false);
        }
    }
}
