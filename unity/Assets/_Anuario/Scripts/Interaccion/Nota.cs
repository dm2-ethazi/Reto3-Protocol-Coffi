using Anuario.Juego;
using UnityEngine;
using Anuario.Interfaz;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Pergamino del inicio, en el suelo junto a los escombros por los que cae el protagonista. Con E la cámara se
    /// acerca y el texto aparece en pantalla; con E o Esc se cierra. Al leerlo empieza a verse el indicador de emblemas.
    /// </summary>
    public class Nota : InteractuableConFoco
    {
        [TextArea(8, 20)]
        [Tooltip("Texto de la nota")]
        [SerializeField] private string texto =
            "Si lees esto, tú también has caído por el agujero del techo.\n\n" +
            "Bajo el castillo duerme el viejo anuario de Hogwarts. Sus páginas se borraron cuando las cuatro casas " +
            "escondieron sus emblemas en estas salas.\n\n" +
            "Encuentra los cuatro emblemas (Gryffindor, Hufflepuff, Ravenclaw y Slytherin) y llévalos al atril del " +
            "vestíbulo. Cada uno devolverá su página y abrirá el camino a la casa siguiente.\n\n" +
            "Tu varita te ayudará: el Rayo rompe lo que estorba, Lumos revela lo que no se ve y Abrir vence a los cerrojos.\n\n" +
            "Cuando brillen los cuatro, baja a las criptas. Allí te espera el anuario.\n\n" +
            "— Un alumno que no llegó tan lejos";
        [TextArea(8, 20)]
        [Tooltip("Texto de la nota en inglés (vacío: el de arriba)")]
        [SerializeField] private string textoIngles =
            "If you are reading this, you too have fallen through the hole in the ceiling.\n\n" +
            "Beneath the castle sleeps the old Hogwarts yearbook. Its pages were wiped clean when the four houses " +
            "hid their emblems in these halls.\n\n" +
            "Find the four emblems (Gryffindor, Hufflepuff, Ravenclaw and Slytherin) and bring them to the lectern in the " +
            "entrance hall. Each one will restore its page and open the way to the next house.\n\n" +
            "Your wand will help you: the Bolt breaks what stands in your way, Lumos reveals what cannot be seen and Unlock defeats any lock.\n\n" +
            "When all four shine, go down to the crypts. The yearbook awaits you there.\n\n" +
            "— A student who did not make it this far";

        private float aparicion;
        private GUIStyle estilo;

        public override string Aviso => Idioma.T("E - Leer la nota", "E - Read the note");
        protected override Vector3 PuntoFoco => transform.position;
        protected override Vector3 PosicionCamara => transform.position + Vector3.up * 0.75f - transform.forward * 0.35f;

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake() => CrearVolumen(new Vector3(0f, 0.1f, 0f), new Vector3(0.6f, 0.3f, 0.6f));
        protected override void AlAvanzar(float k) => aparicion = k;
        protected override void AlTerminar() { Progreso.NotaLeida = true; Progreso.Guardar(); }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            if (!Abierto || aparicion <= 0.01f) return;
            Anuario.Interfaz.EstiloUI.Empezar(Anuario.Interfaz.EstiloUI.Estilo.Pergamino);   // la nota: pergamino quemado
            int h = Screen.height;
            if (estilo == null)
            {
                estilo = new GUIStyle(GUI.skin.label) { fontSize = Mathf.RoundToInt(h * 0.026f), wordWrap = true, alignment = TextAnchor.UpperLeft };
                estilo.normal.textColor = new Color(0.2f, 0.12f, 0.06f);
            }
            float w = Mathf.Min(Screen.width * 0.5f, h * 0.75f), alto = h * 0.8f;
            var r = new Rect((Screen.width - w) / 2, h * 0.1f, w, alto);
            var col = GUI.color;
            GUI.color = new Color(1, 1, 1, aparicion);
            Anuario.Interfaz.EstiloUI.Panel(r);
            float m = w * 0.1f;
            GUI.Label(new Rect(r.x + m, r.y + m, r.width - 2 * m, r.height - 2 * m), Anuario.Interfaz.Idioma.Ingles && !string.IsNullOrEmpty(textoIngles) ? textoIngles : texto, estilo);
            GUI.color = col;
        }
    }
}
