using UnityEditor;
using UnityEngine;

namespace Anuario.Herramientas
{
    /// <summary>Anuario > Borrar progreso: vuelve a empezar la partida (intro, nota y emblemas) para probarla.</summary>
    public static class ProgresoMenu
    {
        /// <summary>Borra el progreso guardado desde el editor.</summary>
        [MenuItem("Anuario/Borrar progreso")]
        public static void Borrar()
        {
            Anuario.Juego.Progreso.Borrar();
            Debug.Log("[Progreso] Borrado: la próxima partida empieza con la caída.");
        }
    }
}
