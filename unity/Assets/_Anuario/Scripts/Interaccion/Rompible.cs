using Anuario.Juego;
using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Montón de escombros que tapa algo (el cofre de la capilla de Gryffindor) y que se rompe con el Rayo:
    /// salta polvo y piedras, se hunde y desaparece. Si su casa ya tiene el emblema encontrado, empieza roto.
    /// El objeto se llama Escombros_Rompibles_<Casa>.
    /// </summary>
    public class Rompible : Interactuable
    {
        // al mirarlos dicen qué hacer (antes no decían nada y parecía que el cofre de debajo no se podía abrir)
        public override string Aviso => roto ? "" : "Los escombros tapan algo: rómpelos con el Rayo";
        public override bool Disponible => !roto;
        /// <summary>Sigue entero y tapando lo que haya debajo (el cofre de Gryffindor).</summary>
        public bool Tapando => !roto && isActiveAndEnabled;
        public override void Interactuar(InteraccionJugador jugador) =>
            Progreso.Avisar(Anuario.Jugador.Entrada.UsandoMando ? "Con las manos no se mueven: elige el Rayo (RB) y dispara (RT)" : "Con las manos no se mueven: elige el Rayo (1) y haz clic");

        [SerializeField] private float duracion = 0.8f;
        private bool roto; private float t;
        private Vector3 escalaInicial, posInicial;

        private void Start()
        {
            if (Progreso.TryCasa(name, out var c) && Progreso.Encontrado(c)) { gameObject.SetActive(false); return; }
            escalaInicial = transform.localScale; posInicial = transform.position;
        }

        public void Romper()
        {
            if (roto) return;
            roto = true;
            foreach (var c in GetComponentsInChildren<Collider>()) c.enabled = false;
            Polvo(transform.position + Vector3.up * 0.4f);
            Progreso.Avisar("Los escombros saltan en pedazos");
        }

        private void Update()
        {
            if (!roto) return;
            t += Time.deltaTime / duracion;
            float k = Mathf.SmoothStep(0, 1, t);
            transform.localScale = Vector3.Lerp(escalaInicial, escalaInicial * 0.2f, k);
            transform.position = posInicial + Vector3.down * 0.4f * k;
            if (t >= 1f) gameObject.SetActive(false);
        }

        private static void Polvo(Vector3 p)
        {
            var go = new GameObject("Polvo_Escombros"); go.transform.position = p;
            var ps = go.AddComponent<ParticleSystem>();
            ps.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);
            var main = ps.main; main.loop = false; main.duration = 1f; main.startLifetime = new ParticleSystem.MinMaxCurve(0.8f, 1.8f);
            main.startSpeed = new ParticleSystem.MinMaxCurve(1f, 3.5f); main.startSize = new ParticleSystem.MinMaxCurve(0.05f, 0.25f);
            main.gravityModifier = 0.6f; main.startColor = new Color(0.45f, 0.42f, 0.38f, 0.8f); main.stopAction = ParticleSystemStopAction.Destroy;
            var em = ps.emission; em.rateOverTime = 0; em.SetBursts(new[] { new ParticleSystem.Burst(0f, 60) });
            var sh = ps.shape; sh.shapeType = ParticleSystemShapeType.Hemisphere; sh.radius = 0.6f;
            var r = go.GetComponent<ParticleSystemRenderer>();
            var s = Shader.Find("Universal Render Pipeline/Particles/Unlit");
            if (s != null) r.sharedMaterial = new Material(s);
            ps.Play();
        }
    }
}
