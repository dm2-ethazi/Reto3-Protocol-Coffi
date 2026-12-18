using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Caja de niebla local (cripta, pasillos bajos). No hace nada por sí sola:
    /// NieblaPorZonas mira en qué zona está la cámara y mezcla densidad y color.
    /// </summary>
    public class ZonaNiebla : MonoBehaviour
    {
        [Tooltip("Tamaño de la caja de niebla, en metros (x, y, z)")]
        [SerializeField] private Vector3 tamano = new Vector3(10f, 5f, 10f);
        [Tooltip("Densidad de la niebla dentro de la zona")]
        [SerializeField] private float densidad = 0.08f;
        [Tooltip("Color de la niebla dentro de la zona")]
        [SerializeField] private Color color = new Color(0.05f, 0.07f, 0.06f);

        public float Densidad => densidad;
        public Color Color => color;

        /// <summary>Indica si el punto está dentro de la zona.</summary>
        public bool Contiene(Vector3 punto)
        {
            return new Bounds(transform.position, tamano).Contains(punto);
        }

        /// <summary>Dibuja una guía al seleccionarlo en el editor.</summary>
        private void OnDrawGizmosSelected()
        {
            Gizmos.color = new Color(0.4f, 1f, 0.6f, 0.4f);
            Gizmos.DrawWireCube(transform.position, tamano);
        }
    }
}
