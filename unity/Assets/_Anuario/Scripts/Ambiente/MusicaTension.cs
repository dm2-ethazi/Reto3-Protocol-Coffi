using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Música de fondo en tres capas que se mezclan solas (grabaciones CC0, ver Audio/CREDITOS.txt):
    ///  - calma: siempre de base, más baja cuando sube la tensión;
    ///  - tensión: sube cuando hay llaves aladas volando cerca (más cuanto más cerca) o un Rayo en marcha;
    ///  - final: cuando el elfo es libre y queda escapar de la cripta.
    /// El volumen general es el de "Música" en los ajustes. Las tres pistas suenan a la vez (mismo tempo) y solo cambia
    /// su volumen, así los cambios son suaves.
    /// </summary>
    public class MusicaTension : MonoBehaviour
    {
        [Header("Pistas")]
        [Tooltip("Pista de base: siempre suena, más baja cuando sube la tensión")]
        [SerializeField] private AudioClip calma;
        [Tooltip("Pista que sube con llaves aladas cerca o un Rayo en marcha")]
        [SerializeField] private AudioClip tension;
        [Tooltip("Pista del final: cuando el elfo es libre y queda escapar de la cripta")]
        [SerializeField] private AudioClip final;
        [Header("Mezcla")]
        [Tooltip("Distancia a la que una llave alada empieza a subir la tensión, en metros")]
        [SerializeField] private float distanciaTension = 12f;
        [Tooltip("Rapidez del cambio de volumen entre pistas (volumen por segundo)")]
        [SerializeField] private float velocidadMezcla = 0.35f;

        private AudioSource sCalma, sTension, sFinal;
        private float vTension, vFinal;

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            sCalma = Pista(calma); sTension = Pista(tension); sFinal = Pista(final);
        }

        /// <summary>Crea una pista en bucle con el sonido indicado.</summary>
        private AudioSource Pista(AudioClip c)
        {
            var a = gameObject.AddComponent<AudioSource>();
            a.clip = c; a.loop = true; a.spatialBlend = 0f; a.playOnAwake = false; a.volume = 0f; a.priority = 0;
            if (c != null) a.Play();
            return a;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            float objetivoTension = 0f, objetivoFinal = 0f;
            var cam = Camera.main;
            if (!Anuario.Juego.MenuPrincipal.Activo && cam != null)
            {
                foreach (var l in Anuario.Juego.LlaveAlada.Activas)
                {
                    if (!l.Derribable) continue;
                    float d = Vector3.Distance(l.transform.position, cam.transform.position);
                    objetivoTension = Mathf.Max(objetivoTension, Mathf.Clamp01(1f - d / distanciaTension) * 1.3f);
                }
                if (Anuario.Juego.Progreso.ElfoLibre && !Anuario.Juego.Progreso.Escapado) objetivoFinal = 1f;
            }
            objetivoTension = Mathf.Clamp01(objetivoTension) * (1f - objetivoFinal);
            vTension = Mathf.MoveTowards(vTension, objetivoTension, velocidadMezcla * Time.unscaledDeltaTime);
            vFinal = Mathf.MoveTowards(vFinal, objetivoFinal, velocidadMezcla * 0.5f * Time.unscaledDeltaTime);
            float general = Anuario.Juego.AjustesJuego.Actual.musica;
            if (sCalma != null) sCalma.volume = general * 0.55f * (1f - 0.6f * vTension) * (1f - vFinal);
            if (sTension != null) sTension.volume = general * 0.7f * vTension;
            if (sFinal != null) sFinal.volume = general * 0.6f * vFinal;
        }
    }
}
