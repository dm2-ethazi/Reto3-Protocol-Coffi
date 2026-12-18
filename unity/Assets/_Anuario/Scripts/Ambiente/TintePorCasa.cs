using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Tiñe los renderers hijos con el color de una casa (estandartes, emblemas)
    /// sin duplicar materiales: usa un MaterialPropertyBlock sobre _BaseColor.
    /// </summary>
    [ExecuteAlways]
    public class TintePorCasa : MonoBehaviour
    {
        [Tooltip("Color con el que se tiñen los renderers hijos")]
        [SerializeField] private Color color = Color.white;

        private static readonly int BaseColor = Shader.PropertyToID("_BaseColor");

        /// <summary>Se activa y empieza a escuchar eventos.</summary>
        private void OnEnable() { Aplicar(); }
        /// <summary>Rehace el resultado al cambiar valores en el editor.</summary>
        private void OnValidate() { Aplicar(); }

        /// <summary>Aplica el color de la casa sin duplicar el material.</summary>
        private void Aplicar()
        {
            var bloque = new MaterialPropertyBlock();
            foreach (var r in GetComponentsInChildren<Renderer>(true))
            {
                r.GetPropertyBlock(bloque);
                bloque.SetColor(BaseColor, color);
                r.SetPropertyBlock(bloque);
            }
        }
    }
}
