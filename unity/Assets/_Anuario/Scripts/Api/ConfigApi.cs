using System;
using UnityEngine;

namespace Anuario.Api
{
    /// <summary>
    /// Dirección de la API y token de solo lectura del juego. Van cifrados dentro de la build
    /// (Resources/ApiSellada.bytes, ver <see cref="SelloApi"/>) y solo se descifran en memoria: no se enseñan, no se
    /// escriben en el registro y no se pueden cambiar desde el juego ni con un fichero junto al .exe, que permitiría
    /// enviar el token a otro servidor. El fichero lo genera el editor (Editor/SelladorApi.cs).
    /// </summary>
    public static class ConfigApi
    {
        /// <summary>Nombre del recurso cifrado, sin extensión.</summary>
        public const string Recurso = "ApiSellada";

        [Serializable] private class Conexion { public string url = ""; public string token = ""; }

        private static Conexion actual;

        /// <summary>URL base sin barra final (vacía si la build no lleva conexión).</summary>
        internal static string Url => Actual.url;
        /// <summary>Token de solo lectura; solo lo usa <see cref="ClienteApi"/>.</summary>
        internal static string Token => Actual.token;
        /// <summary>Hay dirección y token válidos.</summary>
        public static bool Configurada => Url.Length > 0 && Token.Length > 0;

        private static Conexion Actual => actual ??= Cargar();

        /// <summary>Al empezar olvida lo anterior y borra lo que guardaban en claro las versiones antiguas.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.SubsystemRegistration)]
        private static void Reiniciar()
        {
            actual = null;
            PlayerPrefs.DeleteKey("api.url");
            PlayerPrefs.DeleteKey("api.token");
        }

        /// <summary>Solo HTTPS; sin cifrar se admite únicamente el propio equipo, para desarrollo.</summary>
        public static bool DireccionValida(string url) =>
            Uri.TryCreate(url, UriKind.Absolute, out var u) && u.UserInfo.Length == 0 &&
            (u.Scheme == Uri.UriSchemeHttps || (u.Scheme == Uri.UriSchemeHttp && u.IsLoopback));

        /// <summary>Lee y descifra la conexión incluida en el juego.</summary>
        private static Conexion Cargar()
        {
            var recurso = Resources.Load<TextAsset>(Recurso);
            if (recurso == null) { Debug.LogWarning("ConfigApi: el juego no lleva conexión con la API. Las fichas no se podrán cargar."); return new Conexion(); }
            try
            {
                var c = JsonUtility.FromJson<Conexion>(SelloApi.Abrir(recurso.bytes));
                c.url = (c.url ?? "").Trim().TrimEnd('/');
                c.token = (c.token ?? "").Trim();
                if (DireccionValida(c.url) && c.token.Length > 0) return c;
            }
            catch (Exception) { /* el detalle podría llevar parte del contenido: no se registra */ }
            Debug.LogWarning("ConfigApi: la conexión con la API no es válida. Hay que volver a generar el juego.");
            return new Conexion();
        }
    }
}
