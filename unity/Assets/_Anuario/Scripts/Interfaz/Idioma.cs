using Anuario.Juego;

namespace Anuario.Interfaz
{
    /// <summary>
    /// Idioma de los textos del juego (Ajustes > Accesibilidad > Idioma): español o inglés.
    /// Cada texto se escribe en los dos idiomas donde se usa: <c>Idioma.T("Pausa", "Pause")</c>, también con
    /// interpolación (<c>Idioma.T($"Páginas {n}", $"Pages {n}")</c>). Así no hay claves ni tablas aparte y, al
    /// añadir un texto nuevo, el compilador obliga a dar los dos.
    /// Las interfaces son IMGUI y se dibujan cada fotograma, así que el cambio de idioma se ve al momento.
    /// Lo que viene de la API (nombres y fichas de los alumnos) no se traduce.
    /// </summary>
    public static class Idioma
    {
        /// <summary>Idiomas del juego.</summary>
        public enum Lengua { Espanol, Ingles }

        /// <summary>Nombres del selector de Ajustes, cada uno en su propio idioma.</summary>
        public static readonly string[] Nombres = { "Español", "English" };

        /// <summary>Idioma elegido en los ajustes.</summary>
        public static Lengua Actual => (Lengua)UnityEngine.Mathf.Clamp(AjustesJuego.Actual.idioma, 0, 1);

        public static bool Ingles => Actual == Lengua.Ingles;

        /// <summary>El texto en el idioma elegido.</summary>
        public static string T(string espanol, string ingles) => Ingles ? ingles : espanol;

        /// <summary>Los mensajes de la API (otro ensamblado, Anuario.Api) siguen el mismo idioma.</summary>
        [UnityEngine.RuntimeInitializeOnLoadMethod(UnityEngine.RuntimeInitializeLoadType.SubsystemRegistration)]
        private static void EnlazarApi() => Anuario.Api.IdiomaApi.EsIngles = () => Ingles;
    }
}
