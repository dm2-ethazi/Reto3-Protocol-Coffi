using UnityEngine;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Shaders de los materiales que el juego crea por código (fuego, chispas, polvo, halos, agua, grietas...).
    /// En la build Unity solo mete los shaders (y sus variantes) que usa algún material guardado, así que
    /// <c>Shader.Find</c> devolvía null y las partículas salían moradas o no salían. Los materiales de
    /// Resources/Shaders existen solo para que la build los incluya con las variantes que se usan
    /// (transparente, relieve, agua): no los borres ni les quites las palabras clave.
    /// </summary>
    public static class ShadersJuego
    {
        private static Shader particulas, unlit, lit;

        /// <summary>Universal Render Pipeline/Particles/Unlit (transparente).</summary>
        public static Shader Particulas => particulas != null ? particulas : particulas = Cargar("S_Particulas", "Universal Render Pipeline/Particles/Unlit");

        /// <summary>Universal Render Pipeline/Unlit.</summary>
        public static Shader Unlit => unlit != null ? unlit : unlit = Cargar("S_Unlit", "Universal Render Pipeline/Unlit");

        /// <summary>Universal Render Pipeline/Lit.</summary>
        public static Shader Lit => lit != null ? lit : lit = Cargar("S_LitAgua", "Universal Render Pipeline/Lit");

        /// <summary>Busca el shader por su material y, si falta, por su nombre.</summary>
        private static Shader Cargar(string material, string nombre)
        {
            var m = Resources.Load<Material>("Shaders/" + material);
            if (m != null && m.shader != null) return m.shader;
            var s = Shader.Find(nombre);
            if (s == null) Debug.LogError($"ShadersJuego: no encuentro el shader '{nombre}' (falta Resources/Shaders/{material}.mat)");
            return s;
        }
    }
}
