using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Parpadeo suave de una luz de fuego (antorchas, velas). Usa ruido Perlin
    /// para que cada llama tenga su propio ritmo y no parpadeen todas a la vez.
    /// </summary>
    [RequireComponent(typeof(Light))]
    public class ParpadeoLuz : MonoBehaviour
    {
        [SerializeField] private float variacion = 0.35f;
        [SerializeField] private float velocidad = 3f;

        private Light luz;
        private float intensidadBase;
        private float semilla;

        private void Awake()
        {
            luz = GetComponent<Light>();
            intensidadBase = luz.intensity;
            semilla = Random.value * 100f;
        }

        private void Update()
        {
            float ruido = Mathf.PerlinNoise(semilla, Time.time * velocidad) - 0.5f;
            luz.intensity = intensidadBase * (1f + ruido * 2f * variacion);
        }
    }
}
