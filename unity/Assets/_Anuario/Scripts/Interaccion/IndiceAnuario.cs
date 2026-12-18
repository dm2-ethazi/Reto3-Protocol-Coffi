using System.Collections.Generic;
using Anuario.Interfaz;
using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Datos del índice del anuario que enseña el libro del atril: una página por casa con su lema
    /// y la lista de retratos. Se edita desde el inspector (Assets/_Anuario/Datos/IndiceAnuario.asset).
    /// Cada texto tiene su versión en inglés; si se deja vacía, se usa la española.
    /// </summary>
    [CreateAssetMenu(menuName = "Anuario/Índice del anuario", fileName = "IndiceAnuario")]
    public class IndiceAnuario : ScriptableObject
    {
        /// <summary>Personajes de una casa.</summary>
        [System.Serializable]
        public class Casa
        {
            [Tooltip("Nombre de la casa")]
            public string nombre = "Casa";
            [Tooltip("Lema de la casa")]
            public string lema = "";
            [Tooltip("Lema de la casa en inglés (vacío: el de arriba)")]
            public string lemaIngles = "";
            [Tooltip("Color de la casa")]
            public Color color = Color.white;
            [Tooltip("Ala o sala donde están sus retratos")]
            public string ala = "";
            [Tooltip("Ala o sala en inglés (vacío: la de arriba)")]
            public string alaIngles = "";
            [Tooltip("Nombres de los retratos de esta casa")]
            public List<string> retratos = new List<string>();

            public string Lema => EnIdioma(lema, lemaIngles);
            public string Ala => EnIdioma(ala, alaIngles);
        }

        [Tooltip("Título del anuario")]
        public string titulo = "Anuario";
        [Tooltip("Título en inglés (vacío: el de arriba)")]
        public string tituloIngles = "";
        [Tooltip("Subtítulo del anuario")]
        public string subtitulo = "";
        [Tooltip("Subtítulo en inglés (vacío: el de arriba)")]
        public string subtituloIngles = "";
        [Tooltip("Una página del libro por casa")]
        public List<Casa> casas = new List<Casa>();

        public string Titulo => EnIdioma(titulo, tituloIngles);
        public string Subtitulo => EnIdioma(subtitulo, subtituloIngles);

        /// <summary>El texto en inglés si se juega en inglés y lo hay; si no, el español.</summary>
        private static string EnIdioma(string espanol, string ingles) =>
            Idioma.Ingles && !string.IsNullOrEmpty(ingles) ? ingles : espanol;
    }
}
