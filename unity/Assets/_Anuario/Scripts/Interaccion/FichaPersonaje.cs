using System.Collections.Generic;
using Anuario.Api;
using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Ficha del personaje de un retrato: se abre al mirar el retrato y se cierra al volver. Pide los datos a la API en ese
    /// momento (ClienteApi) y mientras tanto enseña "Cargando..."; si ya los tenía de antes, los enseña al instante y los
    /// actualiza cuando llega la respuesta. Si la API falla, enseña un mensaje claro y el juego sigue.
    /// También lleva la cuenta de retratos descubiertos (3/9) en la esquina de la pantalla.
    /// Solo dibuja: no sabe de cámaras ni de retratos, y los datos los trae ClienteApi.
    /// </summary>
    public class FichaPersonaje : MonoBehaviour
    {
        private enum Estado { Cerrada, Cargando, Lista, Error }

        private static FichaPersonaje instancia;
        private static readonly HashSet<string> expositores = new HashSet<string>();
        private static readonly HashSet<string> descubiertos = new HashSet<string>();
        private static string[] slugsSala;

        private Estado estado = Estado.Cerrada;
        private string slug, error;
        private Personaje personaje;
        private Texture retrato;
        private int peticion;                 // para ignorar respuestas de una ficha que ya se cerró
        private GUIStyle titulo, etiqueta, texto, contador;
        private int tamBase;

        public static int Descubiertos => descubiertos.Count;
        public static int Total => expositores.Count;

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.SubsystemRegistration)]
        private static void Reiniciar() { expositores.Clear(); descubiertos.Clear(); slugsSala = null; instancia = null; }

        /// <summary>Partida nueva: vuelve a 0 retratos descubiertos.</summary>
        public static void ReiniciarContador() => descubiertos.Clear();

        private static FichaPersonaje Instancia
        {
            get
            {
                if (instancia == null) instancia = new GameObject("FichaPersonaje").AddComponent<FichaPersonaje>();
                return instancia;
            }
        }

        /// <summary>El slug del expositor número i (Resources/Expositores.json). Vacío si no hay tantos.</summary>
        public static string SlugDeExpositor(int i)
        {
            if (slugsSala == null)
            {
                var json = Resources.Load<TextAsset>("Expositores");
                if (json == null) { Debug.LogError("FichaPersonaje: falta Assets/_Anuario/Resources/Expositores.json."); slugsSala = new string[0]; }
                else slugsSala = JsonUtility.FromJson<ListaExpositores>(json.text)?.slugs ?? new string[0];
            }
            return i >= 0 && i < slugsSala.Length ? slugsSala[i] : "";
        }
        [System.Serializable] private class ListaExpositores { public string[] slugs; }

        /// <summary>Un retrato de la sala se apunta para el contador.</summary>
        public static void Registrar(string slugExpositor)
        {
            if (!string.IsNullOrEmpty(slugExpositor)) expositores.Add(slugExpositor);
        }

        /// <summary>Abre la ficha de ese personaje. imagen: el retrato que ya se ve en el cuadro (puede ser null).</summary>
        public static void Abrir(string slugPersonaje, Texture imagen)
        {
            var f = Instancia;
            f.slug = slugPersonaje;
            f.retrato = imagen;
            f.error = null;
            f.personaje = ClienteApi.EnMemoria(slugPersonaje);
            f.estado = f.personaje != null ? Estado.Lista : Estado.Cargando;
            if (!string.IsNullOrEmpty(slugPersonaje)) descubiertos.Add(slugPersonaje);

            int esta = ++f.peticion;
            ClienteApi.PedirFicha(slugPersonaje,
                p => { if (esta != f.peticion) return; f.personaje = p; f.estado = Estado.Lista; },
                msg => { if (esta != f.peticion) return; f.error = msg; if (f.personaje == null) f.estado = Estado.Error; });
        }

        public static void Cerrar()
        {
            if (instancia == null) return;
            instancia.estado = Estado.Cerrada;
            instancia.peticion++;
        }

        /// <summary>Pone el retrato que llega de la API también en la ficha, si es la que está abierta.</summary>
        public static void RetratoRecibido(string slugPersonaje, Texture tex)
        {
            if (instancia != null && instancia.slug == slugPersonaje && tex != null) instancia.retrato = tex;
        }

        private void Estilos()
        {
            int b = Mathf.RoundToInt(Screen.height * 0.022f * Anuario.Juego.AjustesJuego.EscalaTexto);
            b = Mathf.Max(b, 18);                                    // contrato: mínimo 18 px en el HUD
            if (titulo != null && tamBase == b) return;
            tamBase = b;
            var tinta = new Color(0.95f, 0.90f, 0.78f);
            titulo = new GUIStyle(GUI.skin.label) { fontSize = Mathf.RoundToInt(b * 1.5f), fontStyle = FontStyle.Bold, wordWrap = true, normal = { textColor = new Color(1f, 0.83f, 0.45f) } };
            etiqueta = new GUIStyle(GUI.skin.label) { fontSize = b, fontStyle = FontStyle.Bold, normal = { textColor = new Color(1f, 0.71f, 0.38f) } };
            texto = new GUIStyle(GUI.skin.label) { fontSize = b, wordWrap = true, richText = false, normal = { textColor = tinta } };
            contador = new GUIStyle(GUI.skin.label) { fontSize = b, alignment = TextAnchor.UpperRight, normal = { textColor = tinta } };
        }

        private void OnGUI()
        {
            if (Anuario.Juego.MenuPrincipal.Activo) return;
            Estilos();

            // contador de retratos descubiertos, debajo de las casas de arriba a la derecha (Progreso); se oculta mientras
            // se mira otro objeto de cerca (libro, nota) para no tapar la página
            if (Total > 0 && (estado != Estado.Cerrada || !InteraccionJugador.MirandoObjeto))
            {
                string t = $"Retratos {Mathf.Min(Descubiertos, Total)}/{Total}";
                float ancho = contador.CalcSize(new GUIContent(t)).x + 24, alto = tamBase * 1.6f;
                var rc = new Rect(Screen.width - 16 - ancho, 16 + Screen.height * 0.045f + 12, ancho, alto);
                Panel(rc);
                GUI.Label(new Rect(rc.x, rc.y + (alto - tamBase * 1.3f) / 2f, rc.width - 12, alto), t, contador);
            }
            if (estado == Estado.Cerrada) return;

            // panel opaco a la derecha (el cuadro queda a la vista en el centro)
            // debajo del contador y por encima de "Volver" (abajo a la derecha)
            float w = Mathf.Min(Screen.width * 0.34f, 560f), x = Screen.width - w - 32, y = Screen.height * 0.16f;
            float h = Screen.height * 0.72f;
            var marco = new Rect(x, y, w, h);
            Panel(marco);
            GUILayout.BeginArea(new Rect(x + 24, y + 20, w - 48, h - 40));
            switch (estado)
            {
                case Estado.Cargando:
                    GUILayout.Label("Abriendo el anuario...", titulo);
                    GUILayout.Label("Pidiendo la ficha al servidor. Puedes volver en cualquier momento.", texto);
                    break;
                case Estado.Error:
                    GUILayout.Label("Ficha no disponible", titulo);
                    GUILayout.Label(error, texto);
                    break;
                case Estado.Lista:
                    Datos();
                    break;
            }
            GUILayout.EndArea();
        }

        private void Datos()
        {
            var p = personaje;
            GUILayout.Label(TextoFicha.Campo(p.nombre), titulo);
            if (retrato != null)
            {
                float lado = Mathf.Min(tamBase * 7f, 180f);
                var r = GUILayoutUtility.GetRect(lado, lado, GUILayout.Width(lado), GUILayout.Height(lado));
                GUI.DrawTexture(r, retrato, ScaleMode.ScaleAndCrop);
            }
            else GUILayout.Label("Sin retrato en el anuario", etiqueta);
            Fila("Casa", TextoFicha.Casa(p.casa));
            Fila("Rol", TextoFicha.Campo(p.rol));
            if (p.alias != null && p.alias.Length > 0) Fila("Alias", TextoFicha.Limpiar(string.Join(", ", p.alias)));
            GUILayout.Space(tamBase * 0.5f);
            GUILayout.Label("Descripción", etiqueta);
            GUILayout.Label(TextoFicha.Campo(p.descripcion), texto);
            if (!string.IsNullOrEmpty(error))
            {
                GUILayout.Space(tamBase * 0.5f);
                GUILayout.Label("(Datos guardados de antes: " + error + ")", texto);
            }
        }

        private void Fila(string nombre, string valor)
        {
            GUILayout.Space(tamBase * 0.3f);
            GUILayout.Label(nombre, etiqueta);
            GUILayout.Label(valor, texto);
        }

        /// <summary>Fondo opaco (contrato: el texto del HUD siempre sobre panel opaco) con filete dorado.</summary>
        private static void Panel(Rect r)
        {
            var c = GUI.color;
            GUI.color = new Color(0.72f, 0.56f, 0.25f, 1f);
            GUI.DrawTexture(new Rect(r.x - 2, r.y - 2, r.width + 4, r.height + 4), Texture2D.whiteTexture);
            GUI.color = new Color(0.106f, 0.137f, 0.25f, 1f);       // noche #1B2340
            GUI.DrawTexture(r, Texture2D.whiteTexture);
            GUI.color = c;
        }
    }
}
