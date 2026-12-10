using UnityEngine;
using UnityEngine.SceneManagement;

namespace Anuario.Juego
{
    /// <summary>
    /// Salida de la cripta (final del juego). Una losa de piedra (hijo "Losa") tapa el paso hasta que se coge la última página del anuario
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
        private GUIStyle titulo, texto;

        private bool Puede => Progreso.ElfoLibre && Progreso.AnuarioEncontrado && Progreso.UltimaPagina;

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

        private bool pedida;

        /// <summary>Con el anuario y el elfo libre: el elfo aparece y abre la losa con un chasquido (si no está, se abre sola).</summary>
        private void Comprobar()
        {
            if (!Puede || abriendo || abierta >= 1f || pedida) return;
            pedida = true;
            var elfo = ElfoEncadenado.Instancia;
            if (elfo != null && elfo.PuedeAparecer) elfo.AparecerEnSalida(losa != null ? losa.position : transform.position, AbrirLosa);
            else AbrirLosa();
        }

        private void AbrirLosa()
        {
            abriendo = true;
            Progreso.Avisar("Una losa se hunde en la pared del fondo: ¡la salida!");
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
            Anuario.Interfaz.EstiloUI.Empezar(Anuario.Interfaz.EstiloUI.Estilo.Piedra);   // pantalla final: losa como el menú principal
            float w = Screen.width, h = Screen.height;
            GUI.color = new Color(1f, 0.97f, 0.9f, fundido);
            GUI.DrawTexture(new Rect(0, 0, w, h), Texture2D.whiteTexture);
            GUI.color = Color.white;
            if (fundido < 0.95f) return;
            if (titulo == null)
            {
                titulo = Anuario.Interfaz.EstiloUI.Titulo(0.05f);
                texto = Anuario.Interfaz.EstiloUI.Texto(0.028f, TextAnchor.MiddleCenter);
            }
            int seg = Mathf.RoundToInt(Time.time - inicioPartida);
            var panel = new Rect(w * 0.18f, h * 0.2f, w * 0.64f, h * 0.55f);
            Anuario.Interfaz.EstiloUI.Panel(panel);
            GUI.Label(new Rect(panel.x, h * 0.25f, panel.width, h * 0.1f), "Has escapado de la cripta", titulo);
            Anuario.Interfaz.EstiloUI.Separador(panel.x + panel.width * 0.2f, h * 0.355f, panel.width * 0.6f);
            GUI.Label(new Rect(w * 0.22f, h * 0.38f, w * 0.56f, h * 0.14f),
                $"Con el anuario completo bajo el brazo y Dobby libre, sales a la luz.\n{Progreso.NumPaginas} de {Progreso.TotalPaginas} páginas sueltas · {Anuario.Interaccion.FichaPersonaje.Descubiertos} de {Anuario.Interaccion.FichaPersonaje.Total} retratos\nTiempo: {seg / 60}:{seg % 60:00}", texto);
            float bw = w * 0.25f, bh = h * 0.07f;
            var rJugar = new Rect(w / 2 - bw - 10, h * 0.58f, bw, bh); var rSalir = new Rect(w / 2 + 10, h * 0.58f, bw, bh);
            if (Anuario.Interfaz.EstiloUI.Boton(rJugar, "Jugar otra vez"))
            {
                Progreso.Borrar();
                Progreso.OlvidarLlaves();
                MenuPrincipal.SaltarLaProximaVez = true;   // directamente a la caída, sin el menú
                SceneManager.LoadScene(SceneManager.GetActiveScene().buildIndex);
            }
            if (Anuario.Interfaz.EstiloUI.Boton(rSalir, "Salir"))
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
