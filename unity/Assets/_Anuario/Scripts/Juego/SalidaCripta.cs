using UnityEngine;
using UnityEngine.SceneManagement;

namespace Anuario.Juego
{
    /// <summary>
    /// Salida de la cripta (final del juego). Una losa de piedra (hijo "Losa") tapa el paso hasta que se coge el anuario
    /// perdido con el elfo ya libre: entonces se hunde en el suelo y deja ver la luz de fuera. Al entrar en el volumen
    /// (este objeto, con su caja) la pantalla se funde a blanco y sale el final: tiempo de la partida, jugar otra vez o salir.
    /// </summary>
    public class SalidaCripta : MonoBehaviour
    {
        [SerializeField] private Vector3 tamVolumen = new Vector3(2f, 2.6f, 1.5f);
        [SerializeField] private float hundir = 3.3f;   // la losa mide 3,1 m: que no quede escalón
        [SerializeField] private AudioClip sonidoLosa;

        private Transform losa; private Vector3 losaPos;
        private Light luzFuera;
        private float abierta, fundido, inicioPartida;
        private bool abriendo, final;
        private GUIStyle titulo, texto, boton;

        private bool Puede => Progreso.ElfoLibre && Progreso.AnuarioEncontrado;

        private void Start()
        {
            inicioPartida = Time.time;
            losa = transform.Find("Losa");
            if (losa != null) losaPos = losa.localPosition;
            luzFuera = GetComponentInChildren<Light>();
            var caja = gameObject.AddComponent<BoxCollider>();
            caja.isTrigger = true; caja.size = tamVolumen; caja.center = new Vector3(0f, tamVolumen.y * 0.5f, 3f);   // ya dentro del túnel, pasada la losa
            if (Puede) abierta = 1f;
            Colocar();
            Progreso.Cambio += Comprobar;
        }

        private void OnDestroy() => Progreso.Cambio -= Comprobar;

        private void Comprobar()
        {
            if (!Puede || abriendo || abierta >= 1f) return;
            abriendo = true;
            Progreso.Avisar("Al coger el anuario, una losa se hunde en la pared del fondo: ¡la salida!");
            if (sonidoLosa != null && losa != null) AudioSource.PlayClipAtPoint(sonidoLosa, losa.position, 1f);
        }

        private void Update()
        {
            if (abriendo) { abierta = Mathf.MoveTowards(abierta, 1f, Time.deltaTime / 3f); Colocar(); if (abierta >= 1f) abriendo = false; }
            if (final) fundido = Mathf.MoveTowards(fundido, 1f, Time.unscaledDeltaTime / 2.5f);
        }

        private void Colocar()
        {
            if (losa != null) losa.localPosition = losaPos + Vector3.down * hundir * Mathf.SmoothStep(0f, 1f, abierta);
            if (luzFuera != null) luzFuera.enabled = abierta > 0.05f;
        }

        private void OnTriggerEnter(Collider otro)
        {
            if (final || abierta < 0.9f || otro.GetComponentInParent<Anuario.Jugador.ControladorPrimeraPersona>() == null) return;
            final = true;
            Progreso.Escapar();
            var jugador = otro.GetComponentInParent<Anuario.Jugador.ControladorPrimeraPersona>();
            jugador.Bloqueado = true; jugador.BloquearCursor(false);
        }

        private void OnGUI()
        {
            if (!final) return;
            float w = Screen.width, h = Screen.height;
            GUI.color = new Color(1f, 0.97f, 0.9f, fundido);
            GUI.DrawTexture(new Rect(0, 0, w, h), Texture2D.whiteTexture);
            GUI.color = Color.white;
            if (fundido < 0.95f) return;
            if (titulo == null)
            {
                titulo = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.MiddleCenter, fontSize = Mathf.RoundToInt(h * 0.06f), fontStyle = FontStyle.Bold };
                titulo.normal.textColor = new Color(0.25f, 0.18f, 0.1f);
                texto = new GUIStyle(titulo) { fontSize = Mathf.RoundToInt(h * 0.028f), fontStyle = FontStyle.Normal, wordWrap = true };
                boton = new GUIStyle(GUI.skin.button) { fontSize = Mathf.RoundToInt(h * 0.028f) };
            }
            int seg = Mathf.RoundToInt(Time.time - inicioPartida);
            GUI.Label(new Rect(0, h * 0.25f, w, h * 0.1f), "Has escapado de la cripta", titulo);
            GUI.Label(new Rect(w * 0.2f, h * 0.37f, w * 0.6f, h * 0.12f),
                $"Con el anuario perdido bajo el brazo y el elfo libre, sales a la luz.\nTiempo: {seg / 60}:{seg % 60:00}", texto);
            float bw = w * 0.25f, bh = h * 0.07f;
            if (GUI.Button(new Rect(w / 2 - bw - 10, h * 0.6f, bw, bh), "Jugar otra vez", boton))
            {
                Progreso.Borrar();
                Progreso.OlvidarLlaves();
                MenuPrincipal.SaltarLaProximaVez = true;   // directamente a la caída, sin el menú
                SceneManager.LoadScene(SceneManager.GetActiveScene().buildIndex);
            }
            if (GUI.Button(new Rect(w / 2 + 10, h * 0.6f, bw, bh), "Salir", boton))
            {
#if UNITY_EDITOR
                UnityEditor.EditorApplication.isPlaying = false;
#else
                Application.Quit();
#endif
            }
        }
    }
}
