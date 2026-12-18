using Anuario.Interfaz;
using Anuario.Juego;
using UnityEngine;
using UnityEngine.InputSystem;

namespace Anuario.Jugador
{
    /// <summary>
    /// Menú de pausa (Esc): Continuar, Ajustes (<see cref="MenuAjustes"/>: pantalla, gráficos, controles y sonido)
    /// y Salir. F1 cambia el preajuste de gráficos en cualquier momento (Baja, Media, Alta, Ultra).
    /// Los ajustes los guarda y aplica <see cref="AjustesJuego"/>.
    /// </summary>
    [DefaultExecutionOrder(50)]
    [RequireComponent(typeof(ControladorPrimeraPersona))]
    public class MenuPausa : MonoBehaviour
    {
        private ControladorPrimeraPersona control;
        private MenuAjustes ajustes;
        private bool abierto;
        private float avisoHasta;
        private GUIStyle titulo, texto;
        private int altoEstilos;
        private int foco;            // botón elegido con el mando o las flechas (0 Continuar, 1 Ajustes, 2 Salir)

        private static MenuPausa instancia;
        /// <summary>La pausa (o sus ajustes) está abierta: el reloj de la partida no corre.</summary>
        public static bool EnPausa => instancia != null && (instancia.abierto || (instancia.ajustes != null && instancia.ajustes.Abierto));

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            instancia = this;
            control = GetComponent<ControladorPrimeraPersona>();
            ajustes = GetComponent<MenuAjustes>();
            if (ajustes == null) ajustes = gameObject.AddComponent<MenuAjustes>();
        }

        /// <summary>F1: siguiente preajuste (Personalizada pasa a Baja).</summary>
        private void SiguientePreajuste()
        {
            var p = AjustesJuego.Actual.preajuste;
            AjustesJuego.AplicarPreajuste(p >= AjustesJuego.Preajuste.Ultra ? AjustesJuego.Preajuste.Baja : p + 1);
            avisoHasta = Time.unscaledTime + 2f;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {

            if (Entrada.SiguientePreajuste && !ajustes.Abierto) SiguientePreajuste();

            // con los ajustes abiertos, Esc es suyo (vuelve a la pausa)
            // Esc o Start abren y cierran la pausa; B también la cierra
            bool pausa = Entrada.Pausa || (abierto && Entrada.Volver);
            if (pausa && !ajustes.Abierto && ajustes.FrameCierre != Time.frameCount && !Anuario.Juego.MenuPrincipal.Activo)
            {
                if (abierto) Cerrar();
                else if (!control.Bloqueado) Abrir();   // si está mirando un retrato, Esc es para salir de él
            }
            else if (abierto && !ajustes.Abierto)
            {
                var nav = Entrada.Navegar();
                if (nav.y != 0) foco = (foco + 3 - nav.y) % 3;
                if (Entrada.Aceptar) Pulsar(foco);
            }
        }

        /// <summary>Ejecuta el botón elegido.</summary>
        private void Pulsar(int boton)
        {
            if (boton == 0) Cerrar();
            else if (boton == 1) ajustes.Abrir(null);
            else
            {
#if UNITY_EDITOR
                UnityEditor.EditorApplication.isPlaying = false;
#else
                Application.Quit();
#endif
            }
        }

        /// <summary>Abre la pausa y detiene el juego.</summary>
        private void Abrir()
        {
            abierto = true; foco = 0;
            control.Bloqueado = true;
            control.BloquearCursor(false);
        }

        /// <summary>Cierra la pausa y sigue el juego.</summary>
        private void Cerrar()
        {
            abierto = false;
            control.Bloqueado = false;
            control.BloquearCursor(true);
        }

        /// <summary>Prepara los estilos de texto.</summary>
        private void Estilos()
        {
            int h = Screen.height;
            if (titulo != null && altoEstilos == h) return;
            altoEstilos = h;
            titulo = new GUIStyle(EstiloUI.Titulo(0.07f, TextAnchor.MiddleLeft)) { fontStyle = FontStyle.Normal };
            texto = new GUIStyle(EstiloUI.Texto(0.022f, TextAnchor.MiddleLeft)) { wordWrap = false };
            texto.normal.textColor = EstiloUI.Apagado;
        }

        /// <summary>Botón con el estilo del juego; el elegido con mando o teclado sale iluminado.</summary>
        private bool Boton(Rect r, string t, int i) =>
            EstiloUI.Boton(r, t, foco == i && Entrada.UsandoMando, 0.026f);   // con el ratón se ilumina solo al pasar sobre el texto

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            EstiloUI.Empezar();
            Estilos();
            float w = Screen.width, h = Screen.height;
            string preajuste = AjustesJuego.NombresPreajuste[(int)AjustesJuego.Actual.preajuste];
            if (!abierto)
            {
                if (Time.unscaledTime < avisoHasta)
                {
                    // aviso corto arriba, sobre un panel opaco (contrato)
                    string aviso = Idioma.T("Gráficos: ", "Graphics: ") + preajuste + Idioma.T("   (F1 para cambiar)", "   (F1 to change)");
                    float wa = texto.CalcSize(new GUIContent(aviso)).x + h * 0.04f;
                    EstiloUI.Panel(new Rect((w - wa) / 2f, h * 0.05f, wa, h * 0.05f));
                    GUI.Label(new Rect((w - wa) / 2f + h * 0.02f, h * 0.05f, wa, h * 0.05f), aviso, texto);
                }
                return;
            }
            if (ajustes.Abierto) return;

            // como en los Souls: el menú en una columna a la izquierda, sobre negro opaco que se abre hacia la sala
            float x = w * 0.08f, bw = Mathf.Max(w * 0.22f, h * 0.4f), bh = h * 0.06f;
            EstiloUI.VeloLateral(x + bw + w * 0.06f, x + bw + w * 0.36f);
            float y = h * 0.22f;
            GUI.Label(new Rect(x, y, bw * 1.5f, h * 0.09f), Idioma.T("Pausa", "Paused"), titulo);
            y += h * 0.1f;
            EstiloUI.Separador(x, y, bw);
            y += h * 0.04f;
            if (Boton(new Rect(x, y, bw, bh), Idioma.T("Continuar", "Continue"), 0)) Cerrar();
            y += bh * 1.15f;
            if (Boton(new Rect(x, y, bw, bh), Idioma.T("Ajustes", "Settings"), 1)) ajustes.Abrir(null);
            y += bh * 1.15f;
            if (Boton(new Rect(x, y, bw, bh), Idioma.T("Salir", "Quit"), 2))
            {
#if UNITY_EDITOR
                UnityEditor.EditorApplication.isPlaying = false;
#else
                Application.Quit();
#endif
            }
            y += bh * 1.6f;
            GUI.Label(new Rect(x + bh * 0.45f, y, bw, bh * 0.8f), Idioma.T("Gráficos: ", "Graphics: ") + preajuste, texto);
            GUI.Label(new Rect(x, h * 0.86f, w * 0.5f, h * 0.05f), Entrada.UsandoMando ? Idioma.T($"{Entrada.Boton("sur")}: aceptar   ·   {Entrada.Boton("este")}: volver   ·   {Entrada.Boton("select")}: cambiar gráficos", $"{Entrada.Boton("sur")}: accept   ·   {Entrada.Boton("este")}: back   ·   {Entrada.Boton("select")}: change graphics")
                : Idioma.T("Esc: volver   ·   F1: cambiar gráficos   ·   E: usar", "Esc: back   ·   F1: change graphics   ·   E: use"), texto);
        }
    }
}
