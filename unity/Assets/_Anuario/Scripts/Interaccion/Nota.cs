using Anuario.Juego;
using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Pergamino del inicio, en el suelo junto a los escombros por los que cae el protagonista. Con E la cámara se
    /// acerca y el texto aparece en pantalla; con E o Esc se cierra. Al leerlo empieza a verse el indicador de emblemas.
    /// </summary>
    public class Nota : InteractuableConFoco
    {
        [TextArea(8, 20)]
        [SerializeField] private string texto =
            "Si lees esto, tú también has caído por el agujero del techo.\n\n" +
            "Bajo el castillo duerme el viejo anuario de Hogwarts. Sus páginas se borraron cuando las cuatro casas " +
            "escondieron sus emblemas en estas salas.\n\n" +
            "Encuentra los cuatro emblemas (Gryffindor, Hufflepuff, Ravenclaw y Slytherin) y llévalos al atril del " +
            "vestíbulo. Cada uno devolverá su página y abrirá el camino a la casa siguiente.\n\n" +
            "Tu varita te ayudará: el Rayo rompe lo que estorba, Lumos revela lo que no se ve y Abrir vence a los cerrojos.\n\n" +
            "Cuando brillen los cuatro, baja a las criptas. Allí te espera el anuario.\n\n" +
            "— Un alumno que no llegó tan lejos";

        private float aparicion;
        private GUIStyle estilo;
        private Texture2D papel;

        public override string Aviso => "E - Leer la nota";
        protected override Vector3 PuntoFoco => transform.position;
        protected override Vector3 PosicionCamara => transform.position + Vector3.up * 0.75f - transform.forward * 0.35f;

        private void Awake() => CrearVolumen(new Vector3(0f, 0.1f, 0f), new Vector3(0.6f, 0.3f, 0.6f));
        protected override void AlAvanzar(float k) => aparicion = k;
        protected override void AlTerminar() { Progreso.NotaLeida = true; Progreso.Guardar(); }

        private void OnGUI()
        {
            if (!Abierto || aparicion <= 0.01f) return;
            int h = Screen.height;
            if (estilo == null)
            {
                estilo = new GUIStyle(GUI.skin.label) { fontSize = Mathf.RoundToInt(h * 0.026f), wordWrap = true, alignment = TextAnchor.UpperLeft };
                estilo.normal.textColor = new Color(0.2f, 0.12f, 0.06f);
                papel = new Texture2D(64, 64) { wrapMode = TextureWrapMode.Clamp };
                for (int y = 0; y < 64; y++)
                    for (int x = 0; x < 64; x++)
                    {
                        float bx = Mathf.Abs(x - 31.5f) / 32f, by = Mathf.Abs(y - 31.5f) / 32f;
                        float borde = Mathf.Clamp01(Mathf.Max(bx, by) * 1.4f - 0.6f) + Mathf.PerlinNoise(x * 0.2f, y * 0.2f) * 0.15f;
                        papel.SetPixel(x, y, Color.Lerp(new Color(0.88f, 0.8f, 0.62f), new Color(0.5f, 0.38f, 0.22f), borde));
                    }
                papel.Apply();
            }
            float w = Mathf.Min(Screen.width * 0.5f, h * 0.75f), alto = h * 0.8f;
            var r = new Rect((Screen.width - w) / 2, h * 0.1f, w, alto);
            var col = GUI.color;
            GUI.color = new Color(1, 1, 1, aparicion);
            GUI.DrawTexture(r, papel);
            float m = w * 0.09f;
            GUI.Label(new Rect(r.x + m, r.y + m, r.width - 2 * m, r.height - 2 * m), texto, estilo);
            GUI.color = col;
        }
    }
}
