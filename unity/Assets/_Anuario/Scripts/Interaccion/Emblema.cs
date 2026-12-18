using Anuario.Juego;
using Anuario.Magia;
using UnityEngine;
using Anuario.Interfaz;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Emblema de una casa (el objeto se llama Emblema_<Casa>). Con E se recoge y hay que llevarlo al atril del vestíbulo.
    /// Según dónde esté:
    ///  - dentro de un cofre (a menos de 1 m): aparece flotando encima cuando el cofre se abre;
    ///  - junto a un sello (a menos de 2,5 m): aparece cuando el sello se rompe;
    ///  - el de Ravenclaw está escrito con tinta invisible: solo se ve (y se puede coger) con Lumos encendido y cerca;
    ///  - en la jaula de su casa (se busca por el nombre, Jaula_&lt;Casa&gt;): se ve dentro desde el principio, colgado y
    ///    meciéndose con ella, pero no se puede coger hasta que la jaula sube (al conseguir las llaves de su casa).
    /// </summary>
    public class Emblema : Interactuable
    {
        [Tooltip("Distancia máxima de la varita con Lumos a la que se ve el emblema, en metros")]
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

        public override string Aviso => Idioma.T($"E - Coger el emblema de {casa}", $"E - Take the {casa} emblem");
        public override bool Disponible => Visible && (jaula == null || jaula.Abierta);
        private Vector3 enJaula;   // posición dentro de la jaula, en el espacio de la jaula
        private bool soltado;

        private bool Visible =>
            !Progreso.Encontrado(casa)
            && (cofre == null || cofre.Abierto)
            && (sello == null || sello.Roto)
            && (jaula != null || !soloLumos || (Hechizos.LumosActivo && Vector3.Distance(Hechizos.PosicionVarita, transform.position) < distanciaLumos));

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            Progreso.TryCasa(name, out casa);
            if (Progreso.Encontrado(casa)) { gameObject.SetActive(false); return; }
            soloLumos = casa == Casa.Ravenclaw;
            cofre = Cercano<Cofre>(1.0f);
            sello = Cercano<Sello>(2.5f);
            // su jaula es la de su casa, esté donde esté (antes se buscaba a 1,5 m y, si quedaba más lejos, el emblema se
            // podía coger sin abrirla)
            jaula = null;
            foreach (var j in FindObjectsByType<JaulaEmblema>(FindObjectsSortMode.None))
                if (Progreso.TryCasa(j.name, out var cj) && cj == casa) jaula = j;
            if (jaula != null)
            {
                cofre = null; sello = null; soloLumos = false;   // dentro de su jaula: lo abren las llaves aladas
                // al centro de la jaula, un poco por debajo, y se queda ahí aunque la jaula se meza
                var rs = jaula.GetComponentsInChildren<Renderer>();
                if (rs.Length > 0 && !Progreso.JaulaAbierta(casa))   // jaula ya abierta en la partida guardada: se queda donde está
                {
                    var b = rs[0].bounds; foreach (var r in rs) b.Encapsulate(r.bounds);
                    transform.position = b.center - Vector3.up * b.extents.y * 0.25f;
                }
                enJaula = jaula.transform.InverseTransformPoint(transform.position);
            }
            // sin la caja "Colision" (su render está apagado: si se encendiera, el emblema saldría dentro de un cubo)
            renders = System.Array.FindAll(GetComponentsInChildren<Renderer>(), r => r.name != "Colision");
            colisiones = GetComponentsInChildren<Collider>();
            foreach (var c in colisiones) c.isTrigger = true;          // no estorba el paso; el rayo de E lo encuentra igual
            basePos = transform.position;
            brillo = new GameObject("Brillo").AddComponent<Light>();
            brillo.transform.SetParent(transform, false);
            brillo.transform.localPosition = Vector3.up * 0.2f;
            // brillo tenue: es un juego oscuro y el emblema se tiene que ver, no deslumbrar
            brillo.type = LightType.Point; brillo.range = 1.3f; brillo.shadows = LightShadows.None;
            brillo.color = soloLumos ? new Color(0.45f, 0.6f, 0.9f) : new Color(0.9f, 0.68f, 0.38f);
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

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            if (jaula != null && !Progreso.Encontrado(casa))
            {
                // encerrado: cuelga en la jaula y se mece con ella; al abrirse se queda flotando donde estaba
                // en cuanto se consiguen las llaves se suelta: la jaula sube sola y el emblema se queda abajo
                bool suelto = jaula.Abierta || Progreso.JaulaAbierta(casa);
                if (!suelto) transform.position = jaula.transform.TransformPoint(enJaula);
                else if (!soltado) { soltado = true; basePos = transform.position; }
                if (soltado) transform.position = basePos + Vector3.up * 0.05f * Mathf.Sin(Time.time * 2f);
                if (!soltado)
                {
                    aparicion = 1f; Mostrar(1f);
                    foreach (var c in colisiones) c.enabled = false;
                    transform.Rotate(0f, 15f * Time.deltaTime, 0f, Space.World);
                    return;
                }
            }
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

        /// <summary>Muestra el emblema con el avance indicado, de 0 a 1.</summary>
        private void Mostrar(float k)
        {
            bool ver = k > 0.02f;
            foreach (var r in renders) r.enabled = ver;
            foreach (var c in colisiones) c.enabled = ver;
            if (brillo != null) brillo.intensity = 0.45f * k * (0.85f + 0.15f * Mathf.Sin(Time.time * 1.7f));
        }

        public override void Interactuar(InteraccionJugador jugador)
        {
            if (!Disponible) return;
            Progreso.Encontrar(casa);
            gameObject.SetActive(false);
        }
    }
}
