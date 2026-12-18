using System;
using System.IO;
using Anuario.Api;
using UnityEditor;
using UnityEditor.Build;
using UnityEditor.Build.Reporting;
using UnityEngine;

namespace Anuario.Editor
{
    /// <summary>
    /// Cifra la conexión con la API y la deja en Resources antes de cada build y al pulsar Play. El origen es
    /// unity/api.local.json ({"url": "https://...", "token": "..."}) o las variables ANUARIO_API_URL y
    /// ANUARIO_API_TOKEN. Ni el origen ni el resultado se suben a Git.
    /// </summary>
    [InitializeOnLoad]
    public class SelladorApi : IPreprocessBuildWithReport
    {
        private const string Origen = "api.local.json";
        private static readonly string Destino = $"Assets/_Anuario/Resources/{ConfigApi.Recurso}.bytes";

        [Serializable] private class Conexion { public string url; public string token; }

        /// <summary>Se ejecuta antes que otros pasos de la build.</summary>
        public int callbackOrder => -100;

        static SelladorApi()
        {
            EditorApplication.playModeStateChanged += estado =>
            {
                if (estado != PlayModeStateChange.ExitingEditMode) return;
                try { Sellar(); }
                catch (BuildFailedException e) { Debug.LogWarning(e.Message); }
            };
        }

        /// <summary>Sin una conexión válida la build se detiene: saldría un juego sin fichas.</summary>
        public void OnPreprocessBuild(BuildReport report) => Sellar();

        /// <summary>Lee el origen, lo comprueba y escribe el fichero cifrado.</summary>
        [MenuItem("Anuario/Cifrar conexión con la API")]
        public static void Sellar()
        {
            var c = new Conexion
            {
                url = Environment.GetEnvironmentVariable("ANUARIO_API_URL"),
                token = Environment.GetEnvironmentVariable("ANUARIO_API_TOKEN")
            };
            if (string.IsNullOrWhiteSpace(c.url) || string.IsNullOrWhiteSpace(c.token))
            {
                if (!File.Exists(Origen)) throw new BuildFailedException($"Falta unity/{Origen} con la dirección y el token de la API (ver unity/README.md).");
                try { c = JsonUtility.FromJson<Conexion>(File.ReadAllText(Origen)); }
                catch (ArgumentException) { throw new BuildFailedException($"unity/{Origen} no es un JSON válido."); }
            }
            if (!ConfigApi.DireccionValida(c.url?.Trim()) || string.IsNullOrWhiteSpace(c.token))
                throw new BuildFailedException("La dirección debe empezar por https:// y el token no puede estar vacío.");
            File.WriteAllBytes(Destino, SelloApi.Cerrar(JsonUtility.ToJson(c)));
            AssetDatabase.ImportAsset(Destino, ImportAssetOptions.ForceUpdate);
        }
    }
}
