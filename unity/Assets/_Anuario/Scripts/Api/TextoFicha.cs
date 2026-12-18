using System.Collections.Generic;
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
        public static string SinDatos => IdiomaApi.T("Sin datos", "No data");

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

        // PotterDB da la especie y el patronus en inglés: los más comunes, en castellano; el resto, tal cual
        private static readonly Dictionary<string, string> Traducciones = new Dictionary<string, string>
        {
            ["human"] = "Humano", ["half-giant"] = "Semigigante", ["giant"] = "Gigante", ["house-elf"] = "Elfo doméstico",
            ["elf"] = "Elfo", ["goblin"] = "Duende", ["ghost"] = "Fantasma", ["centaur"] = "Centauro", ["werewolf"] = "Hombre lobo",
            ["owl"] = "Lechuza", ["cat"] = "Gato", ["rat"] = "Rata", ["toad"] = "Sapo", ["dog"] = "Perro",
            ["stag"] = "Ciervo", ["doe"] = "Cierva", ["otter"] = "Nutria", ["jack russell terrier"] = "Terrier",
            ["phoenix"] = "Fénix", ["hare"] = "Liebre", ["horse"] = "Caballo", ["swan"] = "Cisne", ["lynx"] = "Lince",
            ["boar"] = "Jabalí", ["wolf"] = "Lobo", ["goat"] = "Cabra", ["weasel"] = "Comadreja", ["non-corporeal"] = "Sin forma",
        };

        /// <summary>Especie o patronus en castellano si es de los conocidos; si no, el texto limpio (vacío si no hay).</summary>
        public static string Traducir(string texto)
        {
            var t = Limpiar(texto);
            if (!Traducciones.TryGetValue(t.ToLowerInvariant(), out var es)) return t;
            return IdiomaApi.Ingles ? char.ToUpperInvariant(t[0]) + t.Substring(1) : es;
        }

        /// <summary>
        /// Los alias para la ficha: limpios, sin las notas entre paréntesis ("(by Peeves)"), sin repetir y como mucho
        /// max; en resto, cuántos se han quedado fuera. Sin alias: cadena vacía.
        /// </summary>
        public static string Alias(string[] alias, int max, out int resto)
        {
            resto = 0;
            if (alias == null) return string.Empty;
            var lista = new List<string>();
            foreach (var a in alias)
            {
                var t = Limpiar(QuitarParentesis(a));
                if (t.Length == 0 || lista.Exists(x => string.Equals(x, t, System.StringComparison.OrdinalIgnoreCase))) continue;
                lista.Add(t);
            }
            if (lista.Count > max) { resto = lista.Count - max; lista.RemoveRange(max, resto); }
            return string.Join(", ", lista);
        }

        /// <summary>Quita las aclaraciones entre paréntesis.</summary>
        private static string QuitarParentesis(string texto)
        {
            if (string.IsNullOrEmpty(texto)) return string.Empty;
            var sb = new StringBuilder(texto.Length);
            int nivel = 0;
            foreach (char c in texto)
            {
                if (c == '(') nivel++;
                else if (c == ')' && nivel > 0) nivel--;
                else if (nivel == 0) sb.Append(c);
            }
            return sb.ToString();
        }

        /// <summary>Mensaje claro para el jugador según el código HTTP y el código de error de la API.</summary>
        public static string MensajeError(long http, string codigo)
        {
            if (http == 0) return IdiomaApi.T("Sin conexión con el anuario. Puedes seguir recorriendo la sala.", "No connection to the yearbook. You can keep exploring the room.");
            if (http == 401 || codigo == "UNAUTHORIZED") return IdiomaApi.T("El anuario no acepta el token. Revísalo en Ajustes.", "The yearbook does not accept the token. Check it in Settings.");
            if (http == 404) return IdiomaApi.T("Este retrato no está en el anuario.", "This portrait is not in the yearbook.");
            if (http == 429) return IdiomaApi.T("El anuario está muy ocupado. Prueba en un momento.", "The yearbook is very busy. Try again in a moment.");
            if (http >= 500) return IdiomaApi.T("El anuario no responde ahora mismo. Se reintentará al volver a mirar.", "The yearbook is not responding right now. It will retry when you look again.");
            return IdiomaApi.T($"No se pudo leer la ficha (error {http}).", $"Could not read the profile (error {http}).");
        }
    }
}
