using System;

namespace Anuario.Api
{
    /// <summary>
    /// Idioma de los mensajes de la API que ve el jugador. Este ensamblado (Anuario.Api) no conoce los ajustes del
    /// juego, así que el juego le dice cómo saber si se juega en inglés (Interfaz/Idioma lo enlaza al arrancar).
    /// Sin enlazar (por ejemplo en los tests) los mensajes salen en español.
    /// </summary>
    public static class IdiomaApi
    {
        /// <summary>Devuelve verdadero si se juega en inglés. Lo pone Interfaz/Idioma.</summary>
        public static Func<bool> EsIngles = () => false;

        public static bool Ingles => EsIngles();

        /// <summary>El texto en el idioma elegido.</summary>
        public static string T(string espanol, string ingles) => Ingles ? ingles : espanol;
    }
}
