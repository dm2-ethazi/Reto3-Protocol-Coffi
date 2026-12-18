using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Sonido de fondo de una sala o rincón (viento, eco, goteo) y, si se pide, la reverberación
    /// de esa sala. El sonido es 3D con un radio grande: se oye entero dentro de la sala y se
    /// apaga al salir, así cada zona suena distinta sin scripts de zonas.
    /// </summary>
    public class SonidoAmbiente : MonoBehaviour
    {
        [Header("Sonido")]
        [Tooltip("Sonido de fondo en bucle")]
        [SerializeField] private AudioClip clip;
        [Tooltip("Volumen del sonido (0-1)")]
        [Range(0f, 1f)] [SerializeField] private float volumen = 0.3f;
        [Header("Alcance (m)")]
        [Tooltip("Hasta esta distancia se oye a todo volumen")]
        [SerializeField] private float radioLleno = 6f;
        [Tooltip("A esta distancia ya no se oye")]
        [SerializeField] private float radioMaximo = 14f;
        [Header("Sala")]
        [Tooltip("Reverberación de la sala (Off = sin zona de reverb)")]
        [SerializeField] private AudioReverbPreset reverb = AudioReverbPreset.Off;

        /// <summary>Prepara los componentes antes del primer fotograma.</summary>
        private void Awake()
        {
            if (clip != null)
            {
                var a = gameObject.AddComponent<AudioSource>();
                a.clip = clip;
                a.loop = true;
                a.volume = volumen;
                a.spatialBlend = 1f;
                a.spread = 180f;                                // envolvente: no parece salir de un punto
                a.rolloffMode = AudioRolloffMode.Linear;
                a.minDistance = radioLleno;
                a.maxDistance = radioMaximo;
                a.dopplerLevel = 0f;
                a.time = Random.Range(0f, clip.length);
                a.Play();
            }
            if (reverb != AudioReverbPreset.Off)
            {
                var z = gameObject.AddComponent<AudioReverbZone>();
                z.reverbPreset = reverb;
                z.minDistance = radioLleno;
                z.maxDistance = radioMaximo;
            }
        }
    }
}
