using System;
using System.Collections;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.Networking;

namespace Anuario.Api
{
    /// <summary>
    /// Habla con la API del anuario (solo lectura): ficha de un personaje y su retrato. Cada petición lleva el token,
    /// tiene un tiempo límite y se reintenta con espera creciente (1 s, 2 s, 4 s) si falla la red o el servidor.
    /// Un 401 o un 404 no se reintentan: no van a cambiar. Las respuestas buenas se guardan en memoria para la sesión.
    /// Se crea solo la primera vez que se usa; ningún dato de personaje está escrito en la escena.
    /// </summary>
    public class ClienteApi : MonoBehaviour
    {
        private const int Intentos = 4;          // 1 + 3 reintentos
        private const int TiempoLimite = 10;     // segundos por intento

        private static ClienteApi instancia;
        private readonly Dictionary<string, Personaje> fichas = new Dictionary<string, Personaje>();
        private readonly Dictionary<string, Texture2D> retratos = new Dictionary<string, Texture2D>();

        private static ClienteApi Instancia
        {
            get
            {
                if (instancia == null)
                {
                    var go = new GameObject("ClienteApi");
                    DontDestroyOnLoad(go);
                    instancia = go.AddComponent<ClienteApi>();
                }
                return instancia;
            }
        }

        /// <summary>La última ficha recibida de ese personaje, o null si aún no ha llegado ninguna.</summary>
        public static Personaje EnMemoria(string slug) =>
            instancia != null && slug != null && instancia.fichas.TryGetValue(slug, out var p) ? p : null;

        /// <summary>Pide GET /api/v1/characters/{slug}. Responde en el hilo principal con la ficha o con un mensaje de error.</summary>
        public static void PedirFicha(string slug, Action<Personaje> alRecibir, Action<string> alFallar)
        {
            if (string.IsNullOrWhiteSpace(slug)) { alFallar?.Invoke("Este retrato no tiene personaje asignado."); return; }
            Instancia.StartCoroutine(Instancia.Ficha(slug.Trim(), alRecibir, alFallar));
        }

        /// <summary>Pide el retrato (GET /characters/{slug}/media/retrato). Si no hay, no llama a nada: se queda el óleo.</summary>
        public static void PedirRetrato(string slug, Action<Texture2D> alRecibir)
        {
            if (string.IsNullOrWhiteSpace(slug)) return;
            if (instancia != null && instancia.retratos.TryGetValue(slug, out var t)) { if (t != null) alRecibir?.Invoke(t); return; }
            Instancia.StartCoroutine(Instancia.Retrato(slug.Trim(), alRecibir));
        }

        private IEnumerator Ficha(string slug, Action<Personaje> alRecibir, Action<string> alFallar)
        {
            string url = $"{ConfigApi.Url}/api/v1/characters/{UnityWebRequest.EscapeURL(slug)}";
            Personaje recibido = null; string error = null;
            yield return Pedir(url, () => UnityWebRequest.Get(url),
                r =>
                {
                    try { recibido = JsonUtility.FromJson<Personaje>(r.downloadHandler.text); }
                    catch (Exception e) { error = "La ficha llegó con un formato inesperado."; Debug.LogWarning($"ClienteApi: {slug}: {e.Message}"); }
                },
                msg => error = msg);
            if (recibido != null && error == null)
            {
                fichas[slug] = recibido;
                alRecibir?.Invoke(recibido);
            }
            else alFallar?.Invoke(error ?? "No se pudo leer la ficha.");
        }

        private IEnumerator Retrato(string slug, Action<Texture2D> alRecibir)
        {
            string url = $"{ConfigApi.Url}/api/v1/characters/{UnityWebRequest.EscapeURL(slug)}/media/retrato";
            Texture2D tex = null;
            yield return Pedir(url, () => UnityWebRequestTexture.GetTexture(url, true),
                r => tex = DownloadHandlerTexture.GetContent(r), _ => { }, avisar404: false);
            if (tex != null) tex.name = "Retrato_" + slug;
            retratos[slug] = tex;           // null también: así no se vuelve a pedir un retrato que no existe
            if (tex != null) alRecibir?.Invoke(tex);
        }

        /// <summary>Hace la petición con token, tiempo límite y reintentos. Llama a bien o a mal una sola vez.
        /// avisar404 falso: un 404 es normal (personaje sin retrato) y no se apunta en la consola.</summary>
        private IEnumerator Pedir(string url, Func<UnityWebRequest> crear, Action<UnityWebRequest> bien, Action<string> mal,
                                  bool avisar404 = true)
        {
            if (!ConfigApi.Configurada) { mal(TextoFicha.MensajeError(401, "UNAUTHORIZED")); yield break; }
            float espera = 1f;
            for (int intento = 1; intento <= Intentos; intento++)
            {
                using (var r = crear())
                {
                    r.timeout = TiempoLimite;
                    r.SetRequestHeader("Authorization", "Bearer " + ConfigApi.Token);
                    r.SetRequestHeader("Accept", "application/json");
                    yield return r.SendWebRequest();

                    if (r.result == UnityWebRequest.Result.Success) { bien(r); yield break; }

                    long http = r.responseCode;
                    string codigo = null;
                    if (r.downloadHandler != null && !string.IsNullOrEmpty(r.downloadHandler.text) && r.downloadHandler.text.TrimStart().StartsWith("{"))
                    {
                        try { codigo = JsonUtility.FromJson<ErrorApi>(r.downloadHandler.text)?.code; } catch { /* cuerpo que no es JSON */ }
                    }
                    bool reintentable = http == 0 || http == 429 || http >= 500;
                    if (!reintentable || intento == Intentos)
                    {
                        if (http != 404 || avisar404) Debug.LogWarning($"ClienteApi: {url} → {http} {codigo} ({r.error})");
                        mal(TextoFicha.MensajeError(http, codigo));
                        yield break;
                    }
                }
                yield return new WaitForSecondsRealtime(espera);
                espera *= 2f;
            }
        }
    }
}
