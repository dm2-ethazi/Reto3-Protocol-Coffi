using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Vela encantada que flota: sube y baja despacio y se balancea un poco.
    /// Cada vela arranca en un momento distinto del ciclo.
    /// </summary>
    public class VelaFlotante : MonoBehaviour
    {
        [SerializeField] private float amplitud = 0.12f;
        [SerializeField] private float velocidad = 0.6f;
        [SerializeField] private float balanceo = 4f;

        private Vector3 posicionBase;
        private Quaternion rotacionBase;
        private float fase;

        private void Awake()
        {
            posicionBase = transform.localPosition;
            rotacionBase = transform.localRotation;
            fase = Random.value * Mathf.PI * 2f;
        }

        private void Update()
        {
            float t = Time.time * velocidad + fase;
            transform.localPosition = posicionBase + Vector3.up * (Mathf.Sin(t) * amplitud);
            transform.localRotation = rotacionBase * Quaternion.Euler(Mathf.Sin(t * 0.7f) * balanceo, 0f, Mathf.Cos(t * 0.5f) * balanceo);
        }
    }
}
