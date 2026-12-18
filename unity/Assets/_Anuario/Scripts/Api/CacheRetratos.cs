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

        /// <summary>
        /// Deja el retrato listo para el cuadro: los bordes transparentes (algunas imágenes de PotterDB vienen recortadas
        /// sobre fondo transparente) se funden sobre el color del lienzo, porque el material del cuadro los cortaba en
        /// escalera ("dientes de sierra"); con mipmaps y filtro trilinear y anisótropo no hay parpadeo al verlo de lejos
        /// o de lado. Si la figura viene recortada sobre un fondo liso con el contorno en escalera (la máscara del recorte
        /// estaba hecha a baja resolución y se nota la rejilla, como en el retrato de Malfoy), el contorno se alisa con
        /// <see cref="QuitarEscalones"/>. Después la textura deja de ser legible para no gastar memoria dos veces.
        /// </summary>
        public static void Preparar(Texture2D tex)
        {
            if (tex == null) return;
            try
            {
                var px = tex.GetPixels32();
                bool transparente = false;
                for (int i = 0; i < px.Length; i += 7) if (px[i].a < 250) { transparente = true; break; }
                if (transparente)
                {
                    var fondo = new Color32(52, 44, 34, 255);   // tela preparada del lienzo
                    for (int i = 0; i < px.Length; i++)
                    {
                        var p = px[i]; int a = p.a;
                        if (a >= 255) continue;
                        px[i] = new Color32((byte)((p.r * a + fondo.r * (255 - a)) / 255), (byte)((p.g * a + fondo.g * (255 - a)) / 255), (byte)((p.b * a + fondo.b * (255 - a)) / 255), 255);
                    }
                }
                bool escalones = QuitarEscalones(px, tex.width, tex.height);
                if (transparente || escalones) tex.SetPixels32(px);
            }
            catch (Exception e) { Debug.LogWarning($"CacheRetratos: no se pudo preparar el retrato: {e.Message}"); }
            tex.wrapMode = TextureWrapMode.Clamp;
            tex.filterMode = FilterMode.Trilinear;
            tex.anisoLevel = 8;
            tex.Apply(true, true);
        }

        // ------------------------------------------------------------------ contorno en escalera
        /// <summary>
        /// Alisa el contorno de una figura recortada sobre fondo liso cuando el recorte se hizo con una máscara de baja
        /// resolución (escalones alineados a una rejilla). Solo actúa si: el borde de arriba y los laterales son casi del
        /// mismo color (fondo liso) y los cambios figura/fondo caen sobre una rejilla fija (los escalones). El fondo es lo
        /// que se parece a ese color y está unido al borde; su máscara se difumina y se vuelve a cortar por la mitad, lo que
        /// da un contorno liso. Solo cambian los píxeles de ese contorno: lo que sale de la figura pasa a fondo y lo que entra
        /// toma el color de la figura de al lado. Devuelve si ha cambiado algo.
        /// </summary>
        public static bool QuitarEscalones(Color32[] px, int W, int H)
        {
            if (px == null || W < 64 || H < 64 || px.Length != W * H) return false;
            int b = Mathf.Max(2, Mathf.Min(W, H) / 50);
            // color del fondo: mediana del borde de arriba (en Unity la fila 0 es la de abajo) y de los laterales
            var hr = new int[256]; var hg = new int[256]; var hb = new int[256]; int n = 0;
            for (int y = 0; y < H; y++)
                for (int x = 0; x < W; x++)
                {
                    if (!(y >= H - b || x < b || x >= W - b)) { if (x == b) x = W - b - 1; continue; }
                    var c = px[y * W + x]; hr[c.r]++; hg[c.g]++; hb[c.b]++; n++;
                }
            int Mediana(int[] h) { int acc = 0; for (int i = 0; i < 256; i++) { acc += h[i]; if (acc * 2 >= n) return i; } return 255; }
            float br = Mediana(hr), bgc = Mediana(hg), bb = Mediana(hb);
            float Dist2(Color32 c) { float dr = c.r - br, dg = c.g - bgc, db = c.b - bb; return dr * dr + dg * dg + db * db; }
            int lisos = 0;
            for (int y = 0; y < H; y++)
                for (int x = 0; x < W; x++)
                {
                    if (!(y >= H - b || x < b || x >= W - b)) { if (x == b) x = W - b - 1; continue; }
                    if (Dist2(px[y * W + x]) < 30f * 30f) lisos++;
                }
            if (lisos < n * 0.6f) return false;

            // fondo liso unido a cualquier borde de la imagen
            var fondo = new bool[W * H];
            var cola = new int[W * H]; int ini = 0, fin = 0;
            const float tol2 = 14f * 14f;
            void Semilla(int i) { if (!fondo[i] && Dist2(px[i]) < tol2) { fondo[i] = true; cola[fin++] = i; } }
            for (int x = 0; x < W; x++) { Semilla(x); Semilla((H - 1) * W + x); }
            for (int y = 0; y < H; y++) { Semilla(y * W); Semilla(y * W + W - 1); }
            while (ini < fin)
            {
                int i = cola[ini++]; int x = i % W, y = i / W;
                if (x > 0) Semilla(i - 1);
                if (x < W - 1) Semilla(i + 1);
                if (y > 0) Semilla(i - W);
                if (y < H - 1) Semilla(i + W);
            }

            // ¿escalones? los cambios figura/fondo se amontonan en unas pocas posiciones de una rejilla de k píxeles
            int mejorK = 0; float mejor = 0f;
            for (int k = 4; k <= 12; k++)
            {
                var cx = new int[k]; var cy = new int[k]; int tx = 0, ty = 0;
                for (int y = 0; y < H; y++)
                    for (int x = 0; x < W; x++)
                    {
                        int i = y * W + x;
                        if (x > 0 && fondo[i] != fondo[i - 1]) { cx[x % k]++; tx++; }
                        if (y > 0 && fondo[i] != fondo[i - W]) { cy[y % k]++; ty++; }
                    }
                if (tx < 200 || ty < 200) return false;
                int mx = 0, my = 0; for (int j = 0; j < k; j++) { mx = Mathf.Max(mx, cx[j]); my = Mathf.Max(my, cy[j]); }
                float conc = Mathf.Min(mx * k / (float)tx, my * k / (float)ty);
                if (conc > mejor) { mejor = conc; mejorK = k; }
            }
            if (mejor < 4.5f) return false;

            int r = Mathf.Max(3, Mathf.RoundToInt(mejorK * 1.4f));
            var m = new float[W * H];
            for (int i = 0; i < m.Length; i++) m[i] = fondo[i] ? 0f : 1f;
            var mb = Caja(Caja(m, W, H, r), W, H, r);
            // color de la figura cerca del contorno: media de la figura que queda lejos del borde
            int R = 2 * r;
            var dentro = new float[W * H];
            var sr = new float[W * H]; var sg = new float[W * H]; var sb = new float[W * H];
            for (int i = 0; i < m.Length; i++)
                if (mb[i] > 0.97f) { dentro[i] = 1f; sr[i] = px[i].r; sg[i] = px[i].g; sb[i] = px[i].b; }
            var ws = Caja(Caja(dentro, W, H, R), W, H, R);
            sr = Caja(Caja(sr, W, H, R), W, H, R); sg = Caja(Caja(sg, W, H, R), W, H, R); sb = Caja(Caja(sb, W, H, R), W, H, R);
            bool cambio = false;
            for (int i = 0; i < m.Length; i++)
            {
                float a = Mathf.Clamp01((mb[i] - 0.5f) / 0.2f + 0.5f); a = a * a * (3f - 2f * a);
                float d = a - m[i];
                if (d > -0.01f && d < 0.01f) continue;
                var c = px[i];
                float tr, tg, tb, t;
                if (d < 0f) { tr = br; tg = bgc; tb = bb; t = -d; }
                else
                {
                    if (ws[i] < 1e-3f) continue;
                    tr = sr[i] / ws[i]; tg = sg[i] / ws[i]; tb = sb[i] / ws[i]; t = d;
                }
                px[i] = new Color32((byte)Mathf.Clamp(Mathf.RoundToInt(c.r + (tr - c.r) * t), 0, 255),
                                    (byte)Mathf.Clamp(Mathf.RoundToInt(c.g + (tg - c.g) * t), 0, 255),
                                    (byte)Mathf.Clamp(Mathf.RoundToInt(c.b + (tb - c.b) * t), 0, 255), c.a);
                cambio = true;
            }
            return cambio;
        }

        /// <summary>Media en una ventana cuadrada de lado 2r+1 (por filas y luego por columnas), repitiendo el borde.</summary>
        private static float[] Caja(float[] src, int W, int H, int r)
        {
            var tmp = new float[W * H]; var dst = new float[W * H];
            float inv = 1f / (2 * r + 1);
            for (int y = 0; y < H; y++)
            {
                int o = y * W; float s = 0f;
                for (int j = -r; j <= r; j++) s += src[o + Mathf.Clamp(j, 0, W - 1)];
                for (int x = 0; x < W; x++)
                {
                    tmp[o + x] = s * inv;
                    s += src[o + Mathf.Min(x + r + 1, W - 1)] - src[o + Mathf.Max(x - r, 0)];
                }
            }
            for (int x = 0; x < W; x++)
            {
                float s = 0f;
                for (int j = -r; j <= r; j++) s += tmp[Mathf.Clamp(j, 0, H - 1) * W + x];
                for (int y = 0; y < H; y++)
                {
                    dst[y * W + x] = s * inv;
                    s += tmp[Mathf.Min(y + r + 1, H - 1) * W + x] - tmp[Mathf.Max(y - r, 0) * W + x];
                }
            }
            return dst;
        }

        /// <summary>El retrato guardado de ese personaje (y su ETag), o null si no hay copia.</summary>
        public static Texture2D Cargar(string slug, out string etag)
        {
            etag = null;
            string img = Ruta(slug, ".img");
            if (img == null || !File.Exists(img)) return null;
            try
            {
                var tex = new Texture2D(2, 2, TextureFormat.RGBA32, true) { name = "Retrato_" + slug + "_copia" };
                if (!tex.LoadImage(File.ReadAllBytes(img), false)) { UnityEngine.Object.Destroy(tex); Borrar(slug); return null; }
                Preparar(tex);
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

        /// <summary>Borra el retrato guardado del personaje.</summary>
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
