using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Niebla que cambia según la zona: fuera de cualquier ZonaNiebla usa la niebla
    /// de la escena; dentro de una, pasa suavemente a su densidad y color.
    /// </summary>
    public class NieblaPorZonas : MonoBehaviour
    {
        [Tooltip("Objeto cuya posición decide en qué zona de niebla está. Vacío: la cámara principal")]
        [SerializeField] private Transform seguir;
        [Tooltip("Rapidez con la que la niebla pasa a la de la zona (más: cambio más brusco)")]
        [SerializeField] private float velocidad = 1.5f;

        private ZonaNiebla[] zonas;
        private float densidadBase;
        private Color colorBase;

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            if (seguir == null && Camera.main != null) seguir = Camera.main.transform;
            if (seguir == null) Debug.LogError("NieblaPorZonas: falta asignar 'seguir' (la cámara) en " + name);
            zonas = FindObjectsByType<ZonaNiebla>(FindObjectsSortMode.None);
            densidadBase = RenderSettings.fogDensity;
            colorBase = RenderSettings.fogColor;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            if (seguir == null) return;
            float densidad = densidadBase;
            Color color = colorBase;
            foreach (var zona in zonas)
            {
                if (zona != null && zona.Contiene(seguir.position))
                {
                    densidad = zona.Densidad;
                    color = zona.Color;
                    break;
                }
            }
            float t = 1f - Mathf.Exp(-velocidad * Time.deltaTime);
            RenderSettings.fogDensity = Mathf.Lerp(RenderSettings.fogDensity, densidad, t);
            RenderSettings.fogColor = Color.Lerp(RenderSettings.fogColor, color, t);
        }

        /// <summary>Se detiene y deja de escuchar eventos.</summary>
        private void OnDisable()
        {
            // deja la niebla como estaba en la escena (importante al salir del modo Play)
            if (zonas != null)
            {
                RenderSettings.fogDensity = densidadBase;
                RenderSettings.fogColor = colorBase;
            }
        }
    }
}
