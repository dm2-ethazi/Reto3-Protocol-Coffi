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

        private void OnEnable() { Aplicar(); }
        private void OnValidate() { Aplicar(); }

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
