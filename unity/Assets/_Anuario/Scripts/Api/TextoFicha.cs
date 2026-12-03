using System.Text;

namespace Anuario.Api
{
    /// <summary>
    /// Normaliza los textos que llegan de la API antes de enseñarlos en la ficha (prueba T-10 del contrato):
    /// sin espacios de más, en forma Unicode compuesta (las tildes que llegan como letra + acento se unen) y con
    /// "Sin datos" cuando el campo viene vacío. No cambia mayúsculas del contenido: los nombres propios se respetan.
    /// </summary>
    public static class TextoFicha
    {
        public const string SinDatos = "Sin datos";

        /// <summary>Quita espacios al principio y al final, junta los repetidos (también tabuladores y saltos) y compone tildes.</summary>
        public static string Limpiar(string texto)
        {
            if (string.IsNullOrWhiteSpace(texto)) return string.Empty;
            var sb = new StringBuilder(texto.Length);
            bool espacio = false;
            foreach (char c in texto.Normalize(NormalizationForm.FormC))
            {
                if (char.IsWhiteSpace(c)) { espacio = sb.Length > 0; continue; }
                if (espacio) { sb.Append(' '); espacio = false; }
                sb.Append(c);
            }
            return sb.ToString();
        }

        /// <summary>El texto limpio, o "Sin datos" si no hay nada que enseñar.</summary>
        public static string Campo(string texto)
        {
            var t = Limpiar(texto);
            return t.Length == 0 ? SinDatos : t;
        }

        /// <summary>La casa en castellano para la ficha (la API guarda el nombre inglés de PotterDB). Desconocida: tal cual.</summary>
        public static string Casa(string casa)
        {
            var t = Limpiar(casa);
            switch (t.ToLowerInvariant())
            {
                case "": return SinDatos;
                case "gryffindor": return "Gryffindor";
                case "slytherin": return "Slytherin";
                case "ravenclaw": return "Ravenclaw";
                case "hufflepuff": return "Hufflepuff";
                default: return t;
            }
        }

        /// <summary>Mensaje claro para el jugador según el código HTTP y el código de error de la API.</summary>
        public static string MensajeError(long http, string codigo)
        {
            if (http == 0) return "Sin conexión con el anuario. Puedes seguir recorriendo la sala.";
            if (http == 401 || codigo == "UNAUTHORIZED") return "El anuario no acepta el token. Revísalo en Ajustes.";
            if (http == 404) return "Este retrato no está en el anuario.";
            if (http == 429) return "El anuario está muy ocupado. Prueba en un momento.";
            if (http >= 500) return "El anuario no responde ahora mismo. Se reintentará al volver a mirar.";
            return $"No se pudo leer la ficha (error {http}).";
        }
    }
}
