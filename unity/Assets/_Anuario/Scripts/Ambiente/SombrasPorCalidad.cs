using System.Collections.Generic;
using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Limita cuántas luces de punto proyectan sombra a la vez. Cada luz de punto con sombra vuelve a dibujar
    /// seis veces (una por cara del cubo) todo lo que hay en su alcance, y era lo que más triángulos costaba.
    /// Cuántas la mantienen (las más cercanas a la cámara) lo dice la calidad de sombras de los ajustes del juego
    /// (<see cref="Anuario.Juego.AjustesJuego.LucesConSombra"/>: -1 = sin límite, 0 = ninguna).
    /// </summary>
    public class SombrasPorCalidad : MonoBehaviour
    {
        [Tooltip("Cada cuántos segundos se reparten las sombras entre las luces más cercanas")]
        [SerializeField] private float cadaSegundos = 0.4f;

        private readonly List<Light> luces = new List<Light>();
        private readonly List<LightShadows> tipo = new List<LightShadows>();
        private int max;
        private float siguiente;

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            foreach (var l in FindObjectsByType<Light>(FindObjectsSortMode.None))
                if (l.type != LightType.Directional && l.shadows != LightShadows.None) { luces.Add(l); tipo.Add(l.shadows); }
            AlCambiarCalidad(0, QualitySettings.GetQualityLevel());
            QualitySettings.activeQualityLevelChanged += AlCambiarCalidad;
            Anuario.Juego.AjustesJuego.Cambiado += AlCambiarAjustes;
        }

        /// <summary>Libera lo creado y deja de escuchar eventos.</summary>
        private void OnDestroy()
        {
            QualitySettings.activeQualityLevelChanged -= AlCambiarCalidad;
            Anuario.Juego.AjustesJuego.Cambiado -= AlCambiarAjustes;
        }

        /// <summary>Responde a un cambio de ajustes.</summary>
        private void AlCambiarAjustes() => AlCambiarCalidad(0, QualitySettings.GetQualityLevel());

        /// <summary>Adapta el resultado al nivel de calidad.</summary>
        private void AlCambiarCalidad(int anterior, int nivel)
        {
            max = Anuario.Juego.AjustesJuego.LucesConSombra;
            siguiente = 0f;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            if (Time.unscaledTime < siguiente) return;
            siguiente = Time.unscaledTime + cadaSegundos;
            var cam = Camera.main;
            if (cam == null) return;
            Vector3 ojo = cam.transform.position;
            if (max < 0 || luces.Count <= max)
            {
                for (int i = 0; i < luces.Count; i++) if (luces[i] != null) luces[i].shadows = tipo[i];
                return;
            }
            // las max más cercanas (por distancia al borde de su alcance) conservan la sombra
            var orden = new List<int>(luces.Count);
            for (int i = 0; i < luces.Count; i++) if (luces[i] != null) orden.Add(i);
            orden.Sort((a, b) => Distancia(a, ojo).CompareTo(Distancia(b, ojo)));
            for (int k = 0; k < orden.Count; k++)
            {
                int i = orden[k];
                luces[i].shadows = k < max && luces[i].isActiveAndEnabled ? tipo[i] : LightShadows.None;
            }
        }

        /// <summary>Distancia de la cámara al borde de la luz.</summary>
        private float Distancia(int i, Vector3 ojo) => Vector3.Distance(luces[i].transform.position, ojo) - luces[i].range;
    }
}
