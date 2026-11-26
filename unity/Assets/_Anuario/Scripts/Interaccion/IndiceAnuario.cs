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
            public string nombre = "Casa";
            public string lema = "";
            public Color color = Color.white;
            [Tooltip("Ala o sala donde están sus retratos")]
            public string ala = "";
            public List<string> retratos = new List<string>();
        }

        public string titulo = "Anuario";
        public string subtitulo = "";
        public List<Casa> casas = new List<Casa>();
    }
}
