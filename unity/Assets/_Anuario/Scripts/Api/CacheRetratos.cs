using System;
using System.IO;
using System.Text.RegularExpressions;
using UnityEngine;

namespace Anuario.Api
{
    /// <summary>
    /// Copia en disco de los retratos que ha servido la API, como la caché de imágenes de la app Android (contrato §6.4).
    /// Es una copia de emergencia, no una segunda verdad: con red siempre se pregunta a la API (If-None-Match con el
    /// ETag guardado) y lo que diga la API manda; un 404 borra la copia. Solo guarda imágenes: las fichas no se guardan.
    /// Carpeta: Application.persistentDataPath/retratos ({slug}.img y {slug}.etag).
    /// </summary>
    public static class CacheRetratos
    {
        private static readonly Regex SlugValido = new Regex("^[a-z0-9][a-z0-9-]{0,99}$");

        public static string Carpeta => Path.Combine(Application.persistentDataPath, "retratos");

        /// <summary>Nombre de fichero seguro: solo slugs de la forma harry-potter; cualquier otra cosa no se guarda.</summary>
        private static string Ruta(string slug, string extension) =>
            slug != null && SlugValido.IsMatch(slug) ? Path.Combine(Carpeta, slug + extension) : null;

        /// <summary>El retrato guardado de ese personaje (y su ETag), o null si no hay copia.</summary>
        public static Texture2D Cargar(string slug, out string etag)
        {
            etag = null;
            string img = Ruta(slug, ".img");
            if (img == null || !File.Exists(img)) return null;
            try
            {
                var tex = new Texture2D(2, 2, TextureFormat.RGBA32, true) { name = "Retrato_" + slug + "_copia" };
                if (!tex.LoadImage(File.ReadAllBytes(img), true)) { UnityEngine.Object.Destroy(tex); Borrar(slug); return null; }
                string fe = Ruta(slug, ".etag");
                if (File.Exists(fe)) etag = File.ReadAllText(fe).Trim();
                return tex;
            }
            catch (Exception e) { Debug.LogWarning($"CacheRetratos: no se pudo leer {img}: {e.Message}"); return null; }
        }

        /// <summary>Guarda los bytes tal como llegaron de la API. Se escribe a un temporal y se renombra: nunca queda a medias.</summary>
        public static void Guardar(string slug, byte[] datos, string etag)
        {
            string img = Ruta(slug, ".img");
            if (img == null || datos == null || datos.Length == 0) return;
            try
            {
                Directory.CreateDirectory(Carpeta);
                string tmp = img + ".tmp";
                File.WriteAllBytes(tmp, datos);
                if (File.Exists(img)) File.Delete(img);
                File.Move(tmp, img);
                string fe = Ruta(slug, ".etag");
                if (string.IsNullOrEmpty(etag)) { if (File.Exists(fe)) File.Delete(fe); }
                else File.WriteAllText(fe, etag);
            }
            catch (Exception e) { Debug.LogWarning($"CacheRetratos: no se pudo guardar el retrato de {slug}: {e.Message}"); }
        }

        public static void Borrar(string slug)
        {
            try
            {
                foreach (var ext in new[] { ".img", ".etag", ".img.tmp" })
                {
                    string r = Ruta(slug, ext);
                    if (r != null && File.Exists(r)) File.Delete(r);
                }
            }
            catch (Exception e) { Debug.LogWarning($"CacheRetratos: no se pudo borrar la copia de {slug}: {e.Message}"); }
        }

        /// <summary>Cuántos retratos hay guardados (para Ajustes).</summary>
        public static int Cuantos()
        {
            try { return Directory.Exists(Carpeta) ? Directory.GetFiles(Carpeta, "*.img").Length : 0; }
            catch { return 0; }
        }

        /// <summary>Borra todas las copias (botón de Ajustes).</summary>
        public static void Vaciar()
        {
            try { if (Directory.Exists(Carpeta)) Directory.Delete(Carpeta, true); }
            catch (Exception e) { Debug.LogWarning($"CacheRetratos: no se pudo vaciar {Carpeta}: {e.Message}"); }
        }
    }
}
