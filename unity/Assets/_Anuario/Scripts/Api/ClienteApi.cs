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
    /// Los retratos, además, se guardan en disco (<see cref="CacheRetratos"/>) como la caché de imágenes de Android
    /// (contrato §6.4): sin conexión se enseña el último retrato recibido. Las fichas no se guardan en disco: el
    /// contrato (§2.1) prohíbe una copia local del anuario.
    /// Se crea solo la primera vez que se usa; ningún dato de personaje está escrito en la escena.
    /// </summary>
    public class ClienteApi : MonoBehaviour
    {
        private const int Intentos = 4;          // 1 + 3 reintentos
        private const int TiempoLimite = 10;     // segundos por intento
        private const int TiempoPrueba = 6;      // segundos de la prueba de conexión de Ajustes

        private static ClienteApi instancia;
        private readonly Dictionary<string, Personaje> fichas = new Dictionary<string, Personaje>();
        private readonly Dictionary<string, Texture2D> retratos = new Dictionary<string, Texture2D>();

        /// <summary>Se lanza al guardar otra URL o token en Ajustes: los retratos vuelven a pedir ficha e imagen.</summary>
        public static event Action Reconectar;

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
            if (string.IsNullOrWhiteSpace(slug)) { alFallar?.Invoke(IdiomaApi.T("Este retrato no tiene personaje asignado.", "This portrait has no character assigned.")); return; }
            Instancia.StartCoroutine(Instancia.Ficha(slug.Trim(), alRecibir, alFallar));
        }

        /// <summary>
        /// Pide el retrato (GET /characters/{slug}/media/retrato). Si hay copia en disco, la da enseguida y luego pregunta
        /// a la API con If-None-Match si ha cambiado. alRecibir puede llamarse dos veces (copia y luego la nueva) y con
        /// null si la API dice que ya no hay retrato (404): entonces se vuelve al lienzo de repuesto.
        /// </summary>
        public static void PedirRetrato(string slug, Action<Texture2D> alRecibir)
        {
            if (string.IsNullOrWhiteSpace(slug)) return;
            slug = slug.Trim();
            if (instancia != null && instancia.retratos.TryGetValue(slug, out var t)) { alRecibir?.Invoke(t); return; }
            Instancia.StartCoroutine(Instancia.Retrato(slug, alRecibir));
        }

        /// <summary>Olvida lo guardado en memoria y avisa a los retratos para que pidan otra vez (tras cambiar la conexión).</summary>
        public static void Reiniciar()
        {
            if (instancia != null) { instancia.fichas.Clear(); instancia.retratos.Clear(); }
            Reconectar?.Invoke();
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
                (msg, _) => error = msg);
            if (recibido != null && error == null)
            {
                fichas[slug] = recibido;
                alRecibir?.Invoke(recibido);
            }
            else alFallar?.Invoke(error ?? IdiomaApi.T("No se pudo leer la ficha.", "Could not read the profile."));
        }

        private IEnumerator Retrato(string slug, Action<Texture2D> alRecibir)
        {
            // 1) copia de disco al momento: sin red el cuadro no se queda vacío
            Texture2D copia = CacheRetratos.Cargar(slug, out string etag);
            if (copia != null) { retratos[slug] = copia; alRecibir?.Invoke(copia); }

            // 2) la API manda: se pregunta si ha cambiado (304) o se descarga entero (200)
            string url = $"{ConfigApi.Url}/api/v1/characters/{UnityWebRequest.EscapeURL(slug)}/media/retrato";
            Texture2D nueva = null; bool sinCambios = false; long fallo = -2;
            yield return Pedir(url,
                () =>
                {
                    var r = UnityWebRequest.Get(url);
                    if (copia != null && !string.IsNullOrEmpty(etag)) r.SetRequestHeader("If-None-Match", etag);
                    return r;
                },
                r =>
                {
                    if (r.responseCode == 304) { sinCambios = true; return; }
                    byte[] datos = r.downloadHandler.data;
                    var tex = new Texture2D(2, 2, TextureFormat.RGBA32, true);
                    if (datos != null && datos.Length > 0 && tex.LoadImage(datos, false))
                    {
                        CacheRetratos.Preparar(tex);
                        nueva = tex;
                        CacheRetratos.Guardar(slug, datos, r.GetResponseHeader("ETag"));
                    }
                    else { Destroy(tex); Debug.LogWarning($"ClienteApi: {slug}: el retrato no es una imagen válida."); }
                },
                (_, http) => fallo = http, avisar404: false);

            if (nueva != null)
            {
                nueva.name = "Retrato_" + slug;
                if (copia != null) Destroy(copia);
                retratos[slug] = nueva;
                alRecibir?.Invoke(nueva);
            }
            else if (sinCambios) { /* la copia de disco ya es la buena */ }
            else if (fallo == 404)
            {
                // ya no hay retrato en la API: se borra la copia y el cuadro vuelve al lienzo de repuesto
                CacheRetratos.Borrar(slug);
                if (copia != null) { Destroy(copia); alRecibir?.Invoke(null); }
                retratos[slug] = null;      // así no se vuelve a pedir en esta partida un retrato que no existe
            }
            // sin red, 401 o 5xx: se queda la copia de disco si la hay; no se apunta nada para volver a intentarlo
        }

        /// <summary>Hace la petición con token, tiempo límite y reintentos. Llama a bien o a mal una sola vez.
        /// mal recibe el mensaje para el jugador y el código HTTP (0 sin red, -1 sin configuración).
        /// avisar404 falso: un 404 es normal (personaje sin retrato) y no se apunta en la consola.</summary>
        private IEnumerator Pedir(string url, Func<UnityWebRequest> crear, Action<UnityWebRequest> bien, Action<string, long> mal,
                                  bool avisar404 = true)
        {
            if (!ConfigApi.Configurada) { mal(TextoFicha.MensajeError(401, "UNAUTHORIZED"), -1); yield break; }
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
                        mal(TextoFicha.MensajeError(http, codigo), http);
                        yield break;
                    }
                }
                yield return new WaitForSecondsRealtime(espera);
                espera *= 2f;
            }
        }

        // ------------------------------------------------------------------ prueba de conexión (Ajustes)

        /// <summary>Resultado de <see cref="ProbarConexion"/>.</summary>
        public enum EstadoConexion { Conectado, Degradado, TokenIncorrecto, NoEsElAnuario, SinConexion, SinConfigurar }

        /// <summary>
        /// Prueba una URL y un token sin guardarlos (mitigación del riesgo «Unity no alcanza la API» del contrato):
        /// primero GET /health, que no pide token; después una ficha con el token. Un solo intento de 6 s cada uno.
        /// El jugador no la ve: se hace sola al arrancar y el resultado va al registro (Player.log).
        /// </summary>
        public static void ProbarConexion(string url, string token, Action<EstadoConexion, string> fin)
        {
            url = (url ?? "").Trim().TrimEnd('/');
            token = (token ?? "").Trim();
            if (url.Length == 0 || token.Length == 0) { fin?.Invoke(EstadoConexion.SinConfigurar, IdiomaApi.T("Falta la dirección o el token.", "The address or the token is missing.")); return; }
            Instancia.StartCoroutine(Instancia.Probar(url, token, fin));
        }

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void ComprobarAlArrancar()
        {
            if (!ConfigApi.Configurada) return;
            ProbarConexion(ConfigApi.Url, ConfigApi.Token, (estado, mensaje) =>
            {
                if (estado == EstadoConexion.Conectado) Debug.Log("ClienteApi: " + mensaje);
                else Debug.LogWarning($"ClienteApi: {estado}: {mensaje}");
            });
        }

        [Serializable] private class Salud { public string estado; public string version; }

        private IEnumerator Probar(string url, string token, Action<EstadoConexion, string> fin)
        {
            Salud salud = null;
            using (var r = UnityWebRequest.Get(url + "/health"))
            {
                r.timeout = TiempoPrueba;
                yield return r.SendWebRequest();
                if (r.result == UnityWebRequest.Result.ConnectionError || r.responseCode == 0)
                { fin?.Invoke(EstadoConexion.SinConexion, IdiomaApi.T($"Sin conexión: no se llega a {Host(url)} ({r.error}).", $"No connection: cannot reach {Host(url)} ({r.error}).")); yield break; }
                if (r.responseCode != 200)
                { fin?.Invoke(EstadoConexion.NoEsElAnuario, IdiomaApi.T($"{Host(url)} responde, pero /health da {r.responseCode}. ¿Es la dirección del anuario?", $"{Host(url)} responds, but /health returns {r.responseCode}. Is this the yearbook address?")); yield break; }
                try { salud = JsonUtility.FromJson<Salud>(r.downloadHandler.text); } catch { /* no es JSON */ }
                if (salud == null || string.IsNullOrEmpty(salud.estado))
                { fin?.Invoke(EstadoConexion.NoEsElAnuario, IdiomaApi.T($"{Host(url)} responde, pero no parece la API del anuario.", $"{Host(url)} responds, but it does not look like the yearbook API.")); yield break; }
            }

            // con el token: una ficha cualquiera (404 también vale: el token se ha aceptado)
            string prueba = url + "/api/v1/characters/" + UnityWebRequest.EscapeURL("harry-potter");
            using (var r = UnityWebRequest.Get(prueba))
            {
                r.timeout = TiempoPrueba;
                r.SetRequestHeader("Authorization", "Bearer " + token);
                r.SetRequestHeader("Accept", "application/json");
                yield return r.SendWebRequest();
                long http = r.responseCode;
                if (http == 401 || http == 403) { fin?.Invoke(EstadoConexion.TokenIncorrecto, IdiomaApi.T("La API responde, pero no acepta el token.", "The API responds, but it does not accept the token.")); yield break; }
                if (http == 0) { fin?.Invoke(EstadoConexion.SinConexion, IdiomaApi.T($"/health responde, pero la petición con token no llega ({r.error}).", $"/health responds, but the request with the token does not get through ({r.error}).")); yield break; }
                if (http >= 500) { fin?.Invoke(EstadoConexion.Degradado, IdiomaApi.T($"La API responde con error {http} al pedir una ficha.", $"The API returns error {http} when requesting a profile.")); yield break; }
            }
            string v = string.IsNullOrEmpty(salud.version) ? "" : IdiomaApi.T($" · versión {salud.version}", $" · version {salud.version}");
            if (salud.estado == "ok") fin?.Invoke(EstadoConexion.Conectado, IdiomaApi.T($"Conectado a {Host(url)}{v}.", $"Connected to {Host(url)}{v}."));
            else fin?.Invoke(EstadoConexion.Degradado, IdiomaApi.T($"Conectado a {Host(url)}{v}, pero alguna capa no responde ({salud.estado}).", $"Connected to {Host(url)}{v}, but one layer is not responding ({salud.estado})."));
        }

        private static string Host(string url)
        {
            try { return new Uri(url).Host; } catch { return url; }
        }
    }
}
