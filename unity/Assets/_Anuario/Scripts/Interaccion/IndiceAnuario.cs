using System.Collections.Generic;
using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Datos del índice del anuario que enseña el libro del atril: una página por casa con su lema
    /// y la lista de retratos. Se edita desde el inspector (Assets/_Anuario/Datos/IndiceAnuario.asset).
    /// </summary>
    [CreateAssetMenu(menuName = "Anuario/Índice del anuario", fileName = "IndiceAnuario")]
    public class IndiceAnuario : ScriptableObject
    {
        [System.Serializable]
        public class Casa
        {
            [Tooltip("Nombre de la casa")]
            public string nombre = "Casa";
            [Tooltip("Lema de la casa")]
            public string lema = "";
            [Tooltip("Color de la casa")]
            public Color color = Color.white;
            [Tooltip("Ala o sala donde están sus retratos")]
            public string ala = "";
            [Tooltip("Nombres de los retratos de esta casa")]
            public List<string> retratos = new List<string>();
        }

        [Tooltip("Título del anuario")]
        public string titulo = "Anuario";
        [Tooltip("Subtítulo del anuario")]
        public string subtitulo = "";
        [Tooltip("Una página del libro por casa")]
        public List<Casa> casas = new List<Casa>();
    }
}
