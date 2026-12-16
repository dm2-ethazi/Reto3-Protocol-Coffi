using System;
using System.IO;
using UnityEngine;

namespace Anuario.Api
{
    /// <summary>
    /// Dirección de la API y token del cliente Unity. Orden: lo guardado en Ajustes (PlayerPrefs); si no hay, el
    /// fichero api.local.json junto al .exe (o en la carpeta unity/ en el editor) para cambiarlo sin recompilar; y si
    /// tampoco, Resources/ApiAnuario.json, que va dentro de la build (token del cliente Unity, revocable).
    /// Formato: {"url": "https://...", "token": "..."}
    /// </summary>
    public static class ConfigApi
    {
        private const string ClaveUrl = "api.url", ClaveToken = "api.token";
        public const string Fichero = "api.local.json";

        [Serializable] private class FicheroConfig { public string url; public string token; }

        private static bool cargada;
        private static string url, token;

        /// <summary>URL base sin barra final, p. ej. https://ejemplo.workers.dev (vacía si no hay configuración).</summary>
        public static string Url { get { Cargar(); return url; } }
        public static string Token { get { Cargar(); return token; } }
        public static bool Configurada => !string.IsNullOrEmpty(Url) && !string.IsNullOrEmpty(Token);

        /// <summary>Guarda URL y token (desde Ajustes). Tienen prioridad sobre el fichero.</summary>
        public static void Guardar(string nuevaUrl, string nuevoToken)
        {
            PlayerPrefs.SetString(ClaveUrl, nuevaUrl ?? "");
            PlayerPrefs.SetString(ClaveToken, nuevoToken ?? "");
            PlayerPrefs.Save();
            cargada = false;
        }

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.SubsystemRegistration)]
        private static void Reiniciar() => cargada = false;

        private static void Cargar()
        {
            if (cargada) return;
            cargada = true;
            url = PlayerPrefs.GetString(ClaveUrl, "");
            token = PlayerPrefs.GetString(ClaveToken, "");
            if (string.IsNullOrEmpty(url) || string.IsNullOrEmpty(token))
            {
                // Application.dataPath es unity/Assets en el editor y Anuario_Data en la build: su carpeta padre es la buena
                string ruta = Path.Combine(Path.GetDirectoryName(Application.dataPath) ?? ".", Fichero);
                try
                {
                    if (File.Exists(ruta))
                    {
                        var f = JsonUtility.FromJson<FicheroConfig>(File.ReadAllText(ruta));
                        if (string.IsNullOrEmpty(url)) url = f.url;
                        if (string.IsNullOrEmpty(token)) token = f.token;
                    }
                }
                catch (Exception e) { Debug.LogWarning($"ConfigApi: no se pudo leer {ruta}: {e.Message}"); }
            }
            if (string.IsNullOrEmpty(url) || string.IsNullOrEmpty(token))
            {
                var res = Resources.Load<TextAsset>("ApiAnuario");
                if (res != null)
                {
                    var f = JsonUtility.FromJson<FicheroConfig>(res.text);
                    if (string.IsNullOrEmpty(url)) url = f.url;
                    if (string.IsNullOrEmpty(token)) token = f.token;
                }
            }
            url = (url ?? "").Trim().TrimEnd('/');
            token = (token ?? "").Trim();
            if (!Configurada) Debug.LogWarning($"ConfigApi: falta la URL o el token de la API (Ajustes o {Fichero}). Las fichas no se podrán cargar.");
        }
    }
}
