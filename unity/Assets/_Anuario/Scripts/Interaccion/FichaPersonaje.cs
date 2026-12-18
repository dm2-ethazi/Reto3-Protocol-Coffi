using Anuario.Interfaz;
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
        /// <summary>Momento en que está la ficha.</summary>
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

        public static int Descubiertos { get { CargarDescubiertos(); return descubiertos.Count; } }
        public static int Total => expositores.Count;

        /// <summary>Limpia los datos estáticos al empezar a jugar.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.SubsystemRegistration)]
        private static void Reiniciar() { expositores.Clear(); descubiertos.Clear(); slugsSala = null; instancia = null; cargados = false; }

        /// <summary>Partida nueva: vuelve a 0 retratos descubiertos (y los cuadros vuelven a estar tapados).</summary>
        public static void ReiniciarContador() { descubiertos.Clear(); cargados = true; PlayerPrefs.DeleteKey(ClaveDescubiertos); }

        // los retratos descubiertos se guardan con la partida: un cuadro descubierto se queda con la cortina abierta
        private const string ClaveDescubiertos = "Anuario.Retratos.v1";
        private static bool cargados;
        /// <summary>Lee los personajes ya descubiertos.</summary>
        private static void CargarDescubiertos()
        {
            if (cargados) return;
            cargados = true;
            foreach (var s in PlayerPrefs.GetString(ClaveDescubiertos, "").Split(','))
                if (!string.IsNullOrWhiteSpace(s)) descubiertos.Add(s.Trim());
        }

        /// <summary>¿Ya se ha mirado este retrato en esta partida?</summary>
        public static bool EstaDescubierto(string slugPersonaje)
        {
            CargarDescubiertos();
            return !string.IsNullOrEmpty(slugPersonaje) && descubiertos.Contains(slugPersonaje);
        }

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
            f.desplazamiento = Vector2.zero;
            f.personaje = ClienteApi.EnMemoria(slugPersonaje);
            f.estado = f.personaje != null ? Estado.Lista : Estado.Cargando;
            CargarDescubiertos();
            if (!string.IsNullOrEmpty(slugPersonaje) && descubiertos.Add(slugPersonaje))
            {
                PlayerPrefs.SetString(ClaveDescubiertos, string.Join(",", descubiertos));
                PlayerPrefs.Save();
            }

            int esta = ++f.peticion;
            ClienteApi.PedirFicha(slugPersonaje,
                p => { if (esta != f.peticion) return; f.personaje = p; f.estado = Estado.Lista; },
                msg => { if (esta != f.peticion) return; f.error = msg; if (f.personaje == null) f.estado = Estado.Error; });
        }

        /// <summary>Cierra la ficha abierta.</summary>
        public static void Cerrar()
        {
            if (instancia == null) return;
            instancia.estado = Estado.Cerrada;
            instancia.peticion++;
        }

        /// <summary>Pone el retrato que llega de la API también en la ficha, si es la que está abierta.</summary>
        public static void RetratoRecibido(string slugPersonaje, Texture tex)
        {
            if (instancia != null && instancia.slug == slugPersonaje) instancia.retrato = tex;   // null: la API ha quitado el retrato
        }

        // colores de las casas (los mismos del indicador de emblemas) para el sello de lacre
        /// <summary>Devuelve el color de la casa para el sello de lacre.</summary>
        private static Color ColorCasa(string casa)
        {
            switch (TextoFicha.Limpiar(casa).ToLowerInvariant())
            {
                case "gryffindor": return new Color(0.62f, 0.12f, 0.1f);
                case "hufflepuff": return new Color(0.85f, 0.66f, 0.18f);
                case "ravenclaw": return new Color(0.16f, 0.3f, 0.62f);
                case "slytherin": return new Color(0.12f, 0.45f, 0.25f);
                default: return new Color(0.45f, 0.36f, 0.28f);
            }
        }

        // tinta de la hoja (estilo Pergamino de EstiloUI)
        private static readonly Color Tinta = new Color(0.2f, 0.13f, 0.07f), TintaSuave = new Color(0.38f, 0.27f, 0.17f), Sangre = new Color(0.5f, 0.1f, 0.08f);
        private GUIStyle subtitulo, valor, pie, inicial, nada;
        private Texture2D sello, papel;
        private Vector2 desplazamiento;

        /// <summary>Prepara los estilos de texto de la ficha.</summary>
        private void Estilos()
        {
            int b = Mathf.RoundToInt(Screen.height * 0.021f * Anuario.Juego.AjustesJuego.EscalaTexto);
            b = Mathf.Max(b, 18);                                    // contrato: mínimo 18 px en el HUD
            if (titulo != null && tamBase == b) return;
            tamBase = b;
            GUIStyle Nuevo(Font f, float k, Color c, TextAnchor a, FontStyle e = FontStyle.Normal, bool partir = true) =>
                EstiloUI.SinRaton(new GUIStyle(GUI.skin.label) { font = f, fontSize = Mathf.RoundToInt(b * k), fontStyle = e, alignment = a, wordWrap = partir, richText = false, normal = { textColor = c }, padding = new RectOffset(0, 0, 0, 0), margin = new RectOffset(0, 0, 0, 0) });
            titulo = Nuevo(EstiloUI.Cinzel, 1.55f, new Color(0.24f, 0.14f, 0.07f), TextAnchor.MiddleCenter, FontStyle.Bold);
            subtitulo = Nuevo(EstiloUI.OpenSans, 0.95f, TintaSuave, TextAnchor.MiddleCenter, FontStyle.Italic);
            etiqueta = Nuevo(EstiloUI.Cinzel, 0.78f, Sangre, TextAnchor.UpperLeft, FontStyle.Bold, false);
            valor = Nuevo(EstiloUI.OpenSans, 1f, Tinta, TextAnchor.UpperLeft);
            texto = Nuevo(EstiloUI.OpenSans, 1f, Tinta, TextAnchor.UpperLeft);
            pie = Nuevo(EstiloUI.OpenSans, 0.8f, TintaSuave, TextAnchor.MiddleLeft, FontStyle.Italic, false);
            inicial = Nuevo(EstiloUI.Cinzel, 1.9f, new Color(1f, 0.93f, 0.8f, 0.85f), TextAnchor.MiddleCenter, FontStyle.Bold, false);
            nada = Nuevo(EstiloUI.OpenSans, 0.85f, TintaSuave, TextAnchor.MiddleCenter, FontStyle.Italic);
            // el contador es del HUD (estilo Brasa)
            contador = new GUIStyle(GUI.skin.label) { fontSize = b, alignment = TextAnchor.UpperRight, normal = { textColor = EstiloUI.Tinta } };
            if (sello == null) sello = Resources.Load<Texture2D>("UI/UI_Sello");
            if (papel == null) papel = Resources.Load<Texture2D>("UI/UI_Hoja_Ficha");
        }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            if (Anuario.Juego.MenuPrincipal.Activo) return;
            EstiloUI.Empezar();
            Estilos();

            // contador de retratos descubiertos, debajo de las casas de arriba a la derecha (Progreso); se oculta mientras
            // se mira otro objeto de cerca (libro, nota) para no tapar la página
            if (Total > 0 && (estado != Estado.Cerrada || !InteraccionJugador.MirandoObjeto))
            {
                string t = Idioma.T($"Retratos {Mathf.Min(Descubiertos, Total)}/{Total}", $"Portraits {Mathf.Min(Descubiertos, Total)}/{Total}");
                float ancho = contador.CalcSize(new GUIContent(t)).x + 24, alto = tamBase * 1.6f;
                var rc = new Rect(Screen.width - 16 - ancho, 16 + Screen.height * 0.045f + 12, ancho, alto);
                EstiloUI.Panel(rc);
                GUI.Label(new Rect(rc.x, rc.y + (alto - tamBase * 1.3f) / 2f, rc.width - 12, alto), t, contador);
            }
            if (estado == Estado.Cerrada) return;

            // hoja de pergamino a la derecha (el cuadro queda a la vista en el centro),
            // debajo del contador y por encima de "Volver" (abajo a la derecha)
            float H = Screen.height, w = Mathf.Min(Screen.width * 0.36f, H * 0.62f), x = Screen.width - w - H * 0.04f, y = H * 0.15f;
            var hoja = new Rect(x, y, w, H * 0.76f);
            EstiloUI.Usar(EstiloUI.Estilo.Pergamino);
            Papel(hoja);
            float pad = H * 0.05f;   // que el texto no pise los bordes quemados
            var zona = new Rect(hoja.x + pad, hoja.y + pad * 0.85f, hoja.width - 2 * pad, hoja.height - 1.7f * pad);
            switch (estado)
            {
                case Estado.Cargando: Aviso(zona, Idioma.T("Abriendo el anuario...", "Opening the yearbook..."), Idioma.T("Pidiendo la ficha al servidor. Puedes volver en cualquier momento.", "Requesting the profile from the server. You can go back at any time.")); break;
                case Estado.Error: Aviso(zona, Idioma.T("Ficha no disponible", "Profile unavailable"), error); break;
                case Estado.Lista: Datos(hoja, zona); break;
            }
        }

        /// <summary>
        /// La hoja suelta (UI_Hoja_Ficha, de Herramientas/ui_texturas.py) dibujada entera y no en 9 trozos, para que se vean
        /// la esquina doblada, los pliegues y las manchas. La textura mide 880x1080 con 44 px de margen para la sombra:
        /// el papel ocupa justo el rectángulo de la hoja. Sin la textura, el panel de pergamino de siempre.
        /// </summary>
        private void Papel(Rect hoja)
        {
            if (papel == null) { EstiloUI.Panel(hoja); return; }
            const float margen = 44f;
            float sx = hoja.width / (papel.width - 2 * margen), sy = hoja.height / (papel.height - 2 * margen);
            GUI.DrawTexture(new Rect(hoja.x - margen * sx, hoja.y - margen * sy, papel.width * sx, papel.height * sy), papel, ScaleMode.StretchToFill, true);
        }

        /// <summary>Dibuja un aviso con título y explicación.</summary>
        private void Aviso(Rect z, string cabecera, string cuerpo)
        {
            float ht = titulo.CalcHeight(new GUIContent(cabecera), z.width);
            GUI.Label(new Rect(z.x, z.y, z.width, ht), cabecera, titulo);
            EstiloUI.Separador(z.x, z.y + ht + tamBase * 0.6f, z.width);
            GUI.Label(new Rect(z.x, z.y + ht + tamBase * 1.4f, z.width, z.height), cuerpo, texto);
        }

        /// <summary>
        /// La hoja con los datos: nombre y casa arriba, los datos breves debajo (el retrato no: ya se ve en el cuadro),
        /// los alias resumidos, la descripción (con rueda del ratón si es larga) y el sello de lacre de la casa.
        /// </summary>
        private void Datos(Rect hoja, Rect z)
        {
            var p = personaje;
            float b = tamBase, y = z.y;
            string nombre = TextoFicha.Campo(p.nombre), casa = TextoFicha.Casa(p.casa), rol = TextoFicha.Campo(p.rol);
            // cabecera
            float ht = titulo.CalcHeight(new GUIContent(nombre), z.width);
            GUI.Label(new Rect(z.x, y, z.width, ht), nombre, titulo);
            y += ht;
            string sub = casa == TextoFicha.SinDatos ? rol : rol == TextoFicha.SinDatos ? casa : casa + "  ·  " + rol;
            GUI.Label(new Rect(z.x, y, z.width, b * 1.5f), sub, subtitulo);
            y += b * 1.6f;
            EstiloUI.Separador(z.x, y + b * 0.4f, z.width);
            y += b * 1.3f;

            // datos breves a lo ancho de la hoja (sin hueco para el retrato: la imagen ya está en el cuadro de al lado)
            float dx = z.x, dw = z.width, dy = y;
            void Dato(string nom, string val)
            {
                if (string.IsNullOrEmpty(val) || val == TextoFicha.SinDatos) return;
                GUI.Label(new Rect(dx, dy, dw, b), nom, etiqueta);
                dy += b * 1.05f;
                float hv = valor.CalcHeight(new GUIContent(val), dw);
                GUI.Label(new Rect(dx, dy, dw, hv), val, valor);
                dy += hv + b * 0.55f;
            }
            // la casa ya va debajo del nombre y en el sello
            Dato(Idioma.T("Rol", "Role"), rol);
            Dato(Idioma.T("Especie", "Species"), TextoFicha.Traducir(p.especie));
            Dato("Patronus", TextoFicha.Traducir(p.patronus));
            if (dy == y) Dato(Idioma.T("Casa", "House"), casa);
            y = dy + b * 0.2f;

            // alias (los tres primeros, sin las notas entre paréntesis)
            string alias = TextoFicha.Alias(p.alias, 3, out int resto);
            if (alias.Length > 0)
            {
                if (resto > 0) alias += Idioma.T($" y {resto} más", $" and {resto} more");
                GUI.Label(new Rect(z.x, y, z.width, b), Idioma.T("También llamado", "Also known as"), etiqueta);
                y += b * 1.05f;
                float ha = valor.CalcHeight(new GUIContent(alias), z.width);
                GUI.Label(new Rect(z.x, y, z.width, ha), alias, valor);
                y += ha + b * 0.5f;
            }
            EstiloUI.Separador(z.x, y + b * 0.3f, z.width, 0.7f);
            y += b * 1.1f;

            // descripción: el resto de la hoja; si no cabe, se desplaza con la rueda (sin barra, que afearía la hoja)
            string desc = TextoFicha.Limpiar(p.descripcion);
            if (desc.Length == 0) desc = Idioma.T("El anuario no dice nada más de este alumno.", "The yearbook says nothing more about this student.");
            if (!string.IsNullOrEmpty(error)) desc += Idioma.T("\n\n(Datos guardados de antes: ", "\n\n(Previously saved data: ") + error + ")";
            float pieAlto = b * 1.4f;
            var vista = new Rect(z.x, y, z.width, z.yMax - y - pieAlto);
            float hd = texto.CalcHeight(new GUIContent(desc), z.width - 8);
            var e = Event.current;
            if (e.type == EventType.ScrollWheel && vista.Contains(e.mousePosition))
            {
                desplazamiento.y = Mathf.Clamp(desplazamiento.y + e.delta.y * b, 0, Mathf.Max(0, hd - vista.height));
                e.Use();
            }
            desplazamiento.y = Mathf.Clamp(desplazamiento.y, 0, Mathf.Max(0, hd - vista.height));
            GUI.BeginGroup(vista);
            GUI.Label(new Rect(0, -desplazamiento.y, z.width - 8, hd), desc, texto);
            GUI.EndGroup();
            if (hd > vista.height)
                GUI.Label(new Rect(z.x, vista.yMax, z.width, pieAlto), desplazamiento.y < hd - vista.height - 1 ? Idioma.T("Rueda del ratón: seguir leyendo", "Mouse wheel: keep reading") : "", pie);

            // sello de lacre de la casa, sobre la esquina de abajo a la derecha de la hoja
            if (sello != null)
            {
                float s = H * 0.11f;
                var rs = new Rect(hoja.xMax - s * 0.85f, hoja.yMax - s * 0.85f, s, s);
                var antes = GUI.color;
                GUI.color = ColorCasa(p.casa) * 1.25f;
                GUI.DrawTexture(rs, sello);
                GUI.color = antes;
                if (casa != TextoFicha.SinDatos) GUI.Label(rs, casa.Substring(0, 1), inicial);
            }
        }

        private float H => Screen.height;
    }
}
