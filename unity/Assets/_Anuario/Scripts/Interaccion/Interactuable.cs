using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Base de todo lo que el jugador puede usar con la tecla E (retratos, rejas...).
    /// InteraccionJugador busca este componente en lo que mira la cámara y muestra el aviso.
    /// </summary>
    public abstract class Interactuable : MonoBehaviour
    {
        /// <summary>Texto que aparece en pantalla al mirarlo, p. ej. "E - Ver retrato".</summary>
        public abstract string Aviso { get; }

        /// <summary>Falso mientras está ocupado (animándose) y no acepta otra pulsación.</summary>
        public virtual bool Disponible => true;

        public abstract void Interactuar(InteraccionJugador jugador);

        /// <summary>El jugador empieza (true) o deja (false) de apuntarle. Para el brillo y el sonido de aviso; por defecto nada.</summary>
        public virtual void Enfocado(bool enfocado) { }

        /// <summary>Volver (E o Esc) en los que acercan la cámara; el resto no hace nada.</summary>
        public virtual void Salir() { }
    }
}
