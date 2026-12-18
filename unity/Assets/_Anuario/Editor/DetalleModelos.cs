using System.IO;
using System.Text.RegularExpressions;
using UnityEditor;
using UnityEngine;

namespace Anuario.Herramientas
{
    /// <summary>
    /// Anuario > Detalle de modelos: a cada material de los modelos de TRELLIS le pone un normal map de detalle
    /// repetible (madera, piedra o metal, según Herramientas/detalle.json, que genera detalle.py), más relieve en su
    /// normal map y la importación de sus texturas a su tamaño real (hasta 4096) con filtrado anisótropo.
    /// Así de cerca no se ve la textura emborronada. Se puede repetir sin problema.
    /// </summary>
    public static class DetalleModelos
    {
        private const string Modelos = "Assets/_Anuario/Modelos";
        private const string Texturas = "Assets/_Anuario/Texturas";

        /// <summary>Aplica el nivel de detalle a los modelos.</summary>
        [MenuItem("Anuario/Detalle de modelos")]
        public static void Aplicar()
        {
            string json = File.ReadAllText(Path.Combine(Application.dataPath, "..", "Herramientas", "detalle.json"));
            var detalle = new System.Collections.Generic.Dictionary<string, Texture2D>();
            foreach (var cat in new[] { "Madera", "Piedra", "Metal" })
            {
                string p = $"{Texturas}/T_Detalle_{cat}_Normal.png";
                var ti = (TextureImporter)AssetImporter.GetAtPath(p);
                if (ti.textureType != TextureImporterType.NormalMap || ti.wrapMode != TextureWrapMode.Repeat)
                { ti.textureType = TextureImporterType.NormalMap; ti.wrapMode = TextureWrapMode.Repeat; ti.anisoLevel = 8; ti.SaveAndReimport(); }
                detalle[cat.ToLower()] = AssetDatabase.LoadAssetAtPath<Texture2D>(p);
            }
            int n = 0;
            foreach (Match m in Regex.Matches(json, "\"(\\w+)\": \"(\\w+)\""))
            {
                string nombre = m.Groups[1].Value, cat = m.Groups[2].Value;
                if (nombre == "brazo_varita") continue;                       // el brazo va pegado a la cámara: no lo toco
                var guids = AssetDatabase.FindAssets($"M_{nombre} t:Material", new[] { Modelos });
                foreach (var g in guids)
                {
                    string ruta = AssetDatabase.GUIDToAssetPath(g);
                    if (Path.GetFileNameWithoutExtension(ruta) != $"M_{nombre}") continue;
                    var mat = AssetDatabase.LoadAssetAtPath<Material>(ruta);
                    foreach (var prop in new[] { "_BaseMap", "_BumpMap" })
                    {
                        var tex = mat.GetTexture(prop) as Texture2D;
                        if (tex == null) continue;
                        var ti = (TextureImporter)AssetImporter.GetAtPath(AssetDatabase.GetAssetPath(tex));
                        if (ti == null) continue;
                        bool cambia = false;
                        if (ti.maxTextureSize < 4096) { ti.maxTextureSize = 4096; cambia = true; }
                        if (ti.anisoLevel < 8) { ti.anisoLevel = 8; cambia = true; }
                        if (cambia) ti.SaveAndReimport();
                    }
                    mat.SetFloat("_BumpScale", cat == "metal" ? 1.3f : 1.6f);
                    mat.SetTexture("_DetailNormalMap", detalle[cat]);
                    mat.SetTextureScale("_DetailNormalMap", Vector2.one * (cat == "madera" ? 6f : 8f));
                    mat.SetFloat("_DetailNormalMapScale", cat == "piedra" ? 0.6f : 0.45f);
                    mat.SetTexture("_DetailAlbedoMap", Texture2D.grayTexture);
                    mat.SetFloat("_DetailAlbedoMapScale", 1f);
                    mat.EnableKeyword("_DETAIL_MULX2");
                    EditorUtility.SetDirty(mat); n++;
                }
            }
            AssetDatabase.SaveAssets();
            Debug.Log($"[Detalle] {n} materiales de TRELLIS con detalle y más relieve.");
        }
    }
}
