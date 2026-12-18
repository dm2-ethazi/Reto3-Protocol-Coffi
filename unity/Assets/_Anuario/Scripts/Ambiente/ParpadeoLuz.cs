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
        [Tooltip("Cuánto varía la intensidad respecto a la base (0,35 = ±35 %)")]
        [Range(0f, 1f)]
        [SerializeField] private float variacion = 0.35f;
        [Tooltip("Rapidez del parpadeo (más: parpadea más deprisa)")]
        [SerializeField] private float velocidad = 3f;

        private Light luz;
        private float intensidadBase;
        private float semilla;

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            luz = GetComponent<Light>();
            intensidadBase = luz.intensity;
            semilla = Random.value * 100f;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            float ruido = Mathf.PerlinNoise(semilla, Time.time * velocidad) - 0.5f;
            luz.intensity = intensidadBase * (1f + ruido * 2f * variacion);
        }
    }
}
