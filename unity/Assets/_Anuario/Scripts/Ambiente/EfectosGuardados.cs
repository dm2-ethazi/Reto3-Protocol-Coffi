using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Un efecto (fuego, partículas, halos...) que su script monta por código y que se puede guardar en su prefab
    /// con el menú Anuario > Guardar efectos en los prefabs. Guardado, el efecto se ve y se retoca en el editor
    /// (sus partículas, materiales y texturas son assets normales) y en juego ya no se vuelve a crear.
    /// </summary>
    public interface IEfectoGuardable
    {
        /// <summary>Monta el efecto en el editor (borrando el que hubiera) para guardarlo en el prefab.</summary>
        void Guardar();
    }

    /// <summary>
    /// Marca un método estático sin parámetros que crea los materiales y texturas de un efecto de un solo golpe
    /// (chispas, rayos...): la herramienta del editor lo llama al guardar los efectos para que queden como assets.
    /// </summary>
    [System.AttributeUsage(System.AttributeTargets.Method)]
    public class GuardarMaterialesAttribute : System.Attribute { }

    /// <summary>
    /// Los materiales, texturas y mallas que los efectos crean por código pasan por aquí con un nombre.
    /// Al guardar los efectos (menú Anuario) la herramienta del editor los guarda como assets en Resources/Efectos
    /// (así entran siempre en la build) y devuelve el asset, que es lo que se queda enlazado. En juego,
    /// <see cref="Cargar{T}"/> usa ese asset (retocable en el inspector) y solo si falta se crea por código.
    /// </summary>
    public static class EfectosGuardados
    {
        /// <summary>Lo pone la herramienta del editor mientras guarda los efectos.</summary>
        public static System.Func<Object, string, Object> AlCrear;

        /// <summary>True mientras la herramienta del editor guarda los efectos.</summary>
        public static bool Guardando => AlCrear != null;

        public static T Asset<T>(T objeto, string nombre) where T : Object =>
            AlCrear != null && objeto != null ? (T)AlCrear(objeto, nombre) : objeto;

        /// <summary>El asset guardado (Resources/Efectos/nombre); null si no está o si se están guardando de nuevo.</summary>
        public static T Cargar<T>(string nombre) where T : Object =>
            AlCrear != null ? null : Resources.Load<T>("Efectos/" + nombre);
    }
}
