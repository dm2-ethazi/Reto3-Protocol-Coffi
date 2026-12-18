using System.IO;
using Anuario.Ambiente;
using UnityEditor;
using UnityEditor.SceneManagement;
using UnityEngine;

namespace Anuario.Herramientas
{
    /// <summary>
    /// Menú Anuario > Guardar efectos en los prefabs: monta en el editor los efectos que los scripts creaban al
    /// arrancar (<see cref="IEfectoGuardable"/>) y los guarda en sus prefabs y en la escena abierta, con sus
    /// materiales y texturas como assets en Resources/Efectos (también los de los efectos de un solo golpe, marcados
    /// con <see cref="GuardarMaterialesAttribute"/>). Después se retocan a mano en el inspector. Volver a pasarlo
    /// rehace los efectos desde el código y borra esos retoques.
    /// </summary>
    public static class GuardarEfectos
    {
        private const string Prefabs = "Assets/_Anuario/Prefabs";
        private const string CarpetaMateriales = "Assets/_Anuario/Resources/Efectos";
        private const string CarpetaTexturas = "Assets/_Anuario/Resources/Efectos";

        /// <summary>Guarda en el proyecto los materiales de los efectos.</summary>
        [MenuItem("Anuario/Guardar efectos en los prefabs")]
        private static void Guardar()
        {
            if (EditorApplication.isPlayingOrWillChangePlaymode) { Debug.LogWarning("Guardar efectos: sal de Play primero."); return; }
            if (!EditorUtility.DisplayDialog("Guardar efectos",
                    "Rehace los efectos (fuego, partículas...) desde el código y los guarda en sus prefabs y en la escena abierta.\n\n" +
                    "Los retoques hechos a mano en esos efectos se pierden. ¿Seguir?", "Guardar", "Cancelar")) return;

            int prefabs = 0, efectos = 0, sueltos = 0;
            EfectosGuardados.AlCrear = GuardarAsset;
            try
            {
                // materiales y texturas de los efectos de un solo golpe (chispas, rayos, estallidos...)
                foreach (var metodo in TypeCache.GetMethodsWithAttribute<GuardarMaterialesAttribute>())
                {
                    if (!metodo.IsStatic || metodo.GetParameters().Length > 0) { Debug.LogWarning($"Guardar efectos: {metodo.DeclaringType?.Name}.{metodo.Name} debe ser estático y sin parámetros."); continue; }
                    metodo.Invoke(null, null); sueltos++;
                }

                foreach (var guid in AssetDatabase.FindAssets("t:Prefab", new[] { Prefabs }))
                {
                    string ruta = AssetDatabase.GUIDToAssetPath(guid);
                    var raiz = PrefabUtility.LoadPrefabContents(ruta);
                    int n = 0;
                    foreach (var e in raiz.GetComponentsInChildren<IEfectoGuardable>(true))
                    {
                        // los de un prefab anidado se guardan en su propio prefab
                        if (PrefabUtility.IsPartOfPrefabInstance((Component)e)) continue;
                        e.Guardar(); n++;
                    }
                    if (n > 0) { PrefabUtility.SaveAsPrefabAsset(raiz, ruta); prefabs++; efectos += n; }
                    PrefabUtility.UnloadPrefabContents(raiz);
                }

                // los que están sueltos en la escena abierta (no vienen de un prefab)
                var escena = EditorSceneManager.GetActiveScene();
                int enEscena = 0;
                foreach (var go in escena.GetRootGameObjects())
                    foreach (var e in go.GetComponentsInChildren<IEfectoGuardable>(true))
                    {
                        if (PrefabUtility.IsPartOfPrefabInstance((Component)e)) continue;
                        e.Guardar(); enEscena++;
                    }
                if (enEscena > 0) { EditorSceneManager.MarkSceneDirty(escena); EditorSceneManager.SaveScene(escena); }

                AssetDatabase.SaveAssets();
                Debug.Log($"Guardar efectos: {efectos} efectos en {prefabs} prefabs, {enEscena} en la escena {escena.name} y los materiales de {sueltos} efectos de un solo golpe.");
            }
            finally { EfectosGuardados.AlCrear = null; }
        }

        /// <summary>Guarda como asset lo que el efecto acaba de crear (o lo actualiza si ya existe con ese nombre).</summary>
        private static Object GuardarAsset(Object objeto, string nombre)
        {
            if (AssetDatabase.Contains(objeto)) return objeto;
            switch (objeto)
            {
                case Texture2D tex:
                {
                    Directory.CreateDirectory(CarpetaTexturas);
                    string ruta = $"{CarpetaTexturas}/{nombre}.png";
                    File.WriteAllBytes(ruta, tex.EncodeToPNG());
                    AssetDatabase.ImportAsset(ruta, ImportAssetOptions.ForceUpdate);
                    var imp = (TextureImporter)AssetImporter.GetAtPath(ruta);
                    imp.textureType = TextureImporterType.Default;
                    imp.alphaIsTransparency = true;
                    imp.mipmapEnabled = tex.mipmapCount > 1;
                    imp.wrapMode = tex.wrapMode;
                    imp.filterMode = tex.filterMode;
                    imp.textureCompression = TextureImporterCompression.Uncompressed;   // son pequeñas y degradadas
                    imp.SaveAndReimport();
                    return AssetDatabase.LoadAssetAtPath<Texture2D>(ruta);
                }
                case Material mat:
                {
                    Directory.CreateDirectory(CarpetaMateriales);
                    string ruta = $"{CarpetaMateriales}/{nombre}.mat";
                    var existente = AssetDatabase.LoadAssetAtPath<Material>(ruta);
                    mat.name = nombre;
                    if (existente == null) { AssetDatabase.CreateAsset(mat, ruta); return mat; }
                    EditorUtility.CopySerialized(mat, existente);   // mismo archivo y GUID: no se rompen enlaces
                    existente.name = nombre;
                    EditorUtility.SetDirty(existente);
                    return existente;
                }
                case Mesh malla:
                {
                    Directory.CreateDirectory(CarpetaMateriales);
                    string ruta = $"{CarpetaMateriales}/{nombre}.asset";
                    var existente = AssetDatabase.LoadAssetAtPath<Mesh>(ruta);
                    malla.name = nombre;
                    if (existente == null) { AssetDatabase.CreateAsset(malla, ruta); return malla; }
                    EditorUtility.CopySerialized(malla, existente);
                    EditorUtility.SetDirty(existente);
                    return existente;
                }
                default:
                    Debug.LogWarning($"Guardar efectos: no sé guardar {objeto.GetType().Name} '{nombre}'.");
                    return objeto;
            }
        }
    }
}
