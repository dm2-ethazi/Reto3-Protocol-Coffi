using System.Collections.Generic;
using Anuario.Api;
using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Lienzo que se pinta cuando un personaje no tiene retrato en la API o no hay conexión: un óleo oscuro con el
    /// escudo de su casa y su nombre en una placa. No inventa datos: el nombre y la casa salen de la ficha de la API
    /// si ya ha llegado; si no, el nombre se deduce del slug (harry-potter → Harry Potter) y el escudo va sin casa.
    /// Se genera en tiempo de ejecución (sin texturas nuevas en el proyecto) y se guarda por nombre y casa.
    /// </summary>
    public static class LienzoRepuesto
    {
        private const int Ancho = 384, Alto = 480;
        private static readonly Dictionary<string, Texture2D> hechos = new Dictionary<string, Texture2D>();
        private static readonly Color Oro = new Color(0.78f, 0.62f, 0.34f);

        /// <summary>El lienzo de repuesto para ese personaje (ficha puede ser null).</summary>
        public static Texture2D Para(string slug, Personaje ficha)
        {
            string nombre = ficha != null ? TextoFicha.Limpiar(ficha.nombre) : "";
            if (nombre.Length == 0) nombre = NombreDeSlug(slug);
            string casa = ficha != null ? TextoFicha.Limpiar(ficha.casa).ToLowerInvariant() : "";
            string clave = nombre + "|" + casa;
            if (hechos.TryGetValue(clave, out var t) && t != null) return t;
            t = Pintar(nombre, casa);
            hechos[clave] = t;
            return t;
        }

        /// <summary>harry-potter → Harry Potter. Solo para la placa cuando aún no ha llegado la ficha.</summary>
        public static string NombreDeSlug(string slug)
        {
            if (string.IsNullOrWhiteSpace(slug)) return "";
            var partes = slug.Trim().Split('-');
            for (int i = 0; i < partes.Length; i++)
                if (partes[i].Length > 0) partes[i] = char.ToUpperInvariant(partes[i][0]) + partes[i].Substring(1);
            return string.Join(" ", partes);
        }

        /// <summary>Color de la casa para el lienzo.</summary>
        private static Color ColorCasa(string casa)
        {
            switch (casa)
            {
                case "gryffindor": return new Color(0.62f, 0.12f, 0.1f);
                case "hufflepuff": return new Color(0.85f, 0.66f, 0.18f);
                case "ravenclaw": return new Color(0.16f, 0.3f, 0.62f);
                case "slytherin": return new Color(0.12f, 0.45f, 0.25f);
                default: return new Color(0.42f, 0.33f, 0.24f);
            }
        }

        /// <summary>Letra que representa a la casa.</summary>
        private static string Inicial(string casa) =>
            casa.Length > 0 && char.IsLetter(casa[0]) ? char.ToUpperInvariant(casa[0]).ToString() : "H";

        /// <summary>Pinta el lienzo que sustituye a un retrato que falta.</summary>
        private static Texture2D Pintar(string nombre, string casa)
        {
            Color colorCasa = ColorCasa(casa);
            var fondo = new Texture2D(Ancho, Alto, TextureFormat.RGBA32, false);
            var px = new Color[Ancho * Alto];
            var semilla = new System.Random(nombre.GetHashCode() ^ casa.GetHashCode());
            float ox = (float)semilla.NextDouble() * 100f, oy = (float)semilla.NextDouble() * 100f;
            Color oscuro = new Color(0.07f, 0.05f, 0.035f), calido = Color.Lerp(new Color(0.22f, 0.15f, 0.09f), colorCasa, 0.18f);

            // escudo: centrado encima de la placa (de y = 0.31 a 0.83 del alto)
            float ex = Ancho * 0.5f, ey = Alto * 0.57f, ew = Ancho * 0.27f, eh = Alto * 0.26f;
            // placa: banda abajo
            var placa = new RectInt(Mathf.RoundToInt(Ancho * 0.12f), Mathf.RoundToInt(Alto * 0.06f), Mathf.RoundToInt(Ancho * 0.76f), Mathf.RoundToInt(Alto * 0.12f));

            for (int y = 0; y < Alto; y++)
            for (int x = 0; x < Ancho; x++)
            {
                float u = (float)x / Ancho, v = (float)y / Alto;
                // óleo: degradado con luz arriba a la izquierda, pinceladas (ruido estirado) y viñeta
                float luz = Mathf.Clamp01(1.1f - Vector2.Distance(new Vector2(u, v), new Vector2(0.35f, 0.7f)) * 1.3f);
                float trazo = Mathf.PerlinNoise(ox + u * 3f, oy + v * 18f) * 0.6f + Mathf.PerlinNoise(ox + u * 25f, oy + v * 6f) * 0.4f;
                float vin = Mathf.Clamp01(1f - (Mathf.Pow(Mathf.Abs(u - 0.5f) * 2f, 3f) + Mathf.Pow(Mathf.Abs(v - 0.5f) * 2f, 3f)) * 0.6f);
                Color c = Color.Lerp(oscuro, calido, luz * (0.65f + 0.35f * trazo)) * vin;

                // escudo con borde dorado y banda diagonal
                float sx = (x - ex) / ew, sy = (ey + eh - y) / (eh * 2f);   // sy: 0 arriba, 1 en la punta
                if (DentroEscudo(sx, sy, 1f))
                {
                    bool borde = !DentroEscudo(sx, sy, 0.88f);
                    float sombra = 0.75f + 0.25f * Mathf.PerlinNoise(ox + u * 12f, oy + v * 12f);
                    Color relleno = colorCasa * sombra;
                    if (Mathf.Abs(sx + sy * 1.2f - 0.55f) < 0.12f) relleno = Color.Lerp(relleno, Oro * 0.8f, 0.55f);
                    c = borde ? Oro * (0.7f + 0.3f * (1f - sy)) : relleno;
                }

                // placa de latón oscuro con filete
                if (placa.Contains(new Vector2Int(x, y)))
                {
                    bool filete = x < placa.xMin + 3 || x >= placa.xMax - 3 || y < placa.yMin + 3 || y >= placa.yMax - 3;
                    c = filete ? Oro : new Color(0.11f, 0.08f, 0.05f);
                }
                c.a = 1f;
                px[y * Ancho + x] = c;
            }
            fondo.SetPixels(px);
            fondo.Apply(false);

            // textos encima con la fuente Cinzel (inicial de la casa en el escudo y nombre en la placa)
            var rt = RenderTexture.GetTemporary(Ancho, Alto, 0, RenderTextureFormat.ARGB32, RenderTextureReadWrite.Default);
            Graphics.Blit(fondo, rt);
            var fuente = Resources.Load<Font>("Fuentes/Cinzel");
            if (fuente != null)
            {
                Escribir(rt, fuente, Inicial(casa), new Color(1f, 0.92f, 0.75f, 0.9f), ey + eh * 0.2f, eh * 0.75f, ew * 1.1f);
                Escribir(rt, fuente, nombre.ToUpperInvariant(), new Color(0.93f, 0.8f, 0.55f), placa.center.y, placa.height * 0.5f, placa.width * 0.9f);
            }
            var resultado = new Texture2D(Ancho, Alto, TextureFormat.RGBA32, true) { name = "Lienzo_Repuesto_" + nombre, wrapMode = TextureWrapMode.Clamp };
            var antes = RenderTexture.active;
            RenderTexture.active = rt;
            resultado.ReadPixels(new Rect(0, 0, Ancho, Alto), 0, 0);
            resultado.Apply(true, true);
            RenderTexture.active = antes;
            RenderTexture.ReleaseTemporary(rt);
            Object.Destroy(fondo);
            return resultado;
        }

        /// <summary>Escudo clásico: lados rectos hasta la mitad y punta abajo. sx en [-1, 1], sy de 0 (arriba) a 1 (punta).</summary>
        private static bool DentroEscudo(float sx, float sy, float k)
        {
            sx /= k; sy = 0.5f + (sy - 0.5f) / k;
            if (sy < 0f || sy > 1f) return false;
            if (sy < 0.5f) return Mathf.Abs(sx) <= 1f;
            float t = (sy - 0.5f) / 0.5f;
            return Mathf.Abs(sx) <= 1f - Mathf.Pow(t, 1.7f);
        }

        /// <summary>Dibuja una línea de texto centrada en (Ancho/2, yCentro) con los glifos de la fuente, en píxeles
        /// de la textura (y hacia arriba). Encoge el texto si no cabe en anchoMax.</summary>
        private static void Escribir(RenderTexture rt, Font fuente, string texto, Color color, float yCentro, float altoMax, float anchoMax)
        {
            if (string.IsNullOrEmpty(texto)) return;
            const int tam = 64;
            fuente.RequestCharactersInTexture(texto, tam, FontStyle.Normal);
            float ancho = 0f, arriba = 0f, abajo = 0f;
            foreach (char ch in texto)
            {
                if (!fuente.GetCharacterInfo(ch, out var ci, tam, FontStyle.Normal)) continue;
                ancho += ci.advance;
                arriba = Mathf.Max(arriba, ci.maxY); abajo = Mathf.Min(abajo, ci.minY);
            }
            float alto = Mathf.Max(1f, arriba - abajo);
            float s = Mathf.Min(altoMax / alto, anchoMax / Mathf.Max(1f, ancho));
            float x = Ancho * 0.5f - ancho * s * 0.5f, linea = yCentro - (arriba + abajo) * 0.5f * s;

            var antes = RenderTexture.active;
            RenderTexture.active = rt;
            GL.PushMatrix();
            GL.LoadPixelMatrix(0, Ancho, 0, Alto);
            fuente.material.SetPass(0);
            GL.Begin(GL.QUADS);
            GL.Color(color);
            foreach (char ch in texto)
            {
                if (!fuente.GetCharacterInfo(ch, out var ci, tam, FontStyle.Normal)) continue;
                float x0 = x + ci.minX * s, x1 = x + ci.maxX * s, y0 = linea + ci.minY * s, y1 = linea + ci.maxY * s;
                GL.TexCoord(ci.uvBottomLeft); GL.Vertex3(x0, y0, 0f);
                GL.TexCoord(ci.uvTopLeft); GL.Vertex3(x0, y1, 0f);
                GL.TexCoord(ci.uvTopRight); GL.Vertex3(x1, y1, 0f);
                GL.TexCoord(ci.uvBottomRight); GL.Vertex3(x1, y0, 0f);
                x += ci.advance * s;
            }
            GL.End();
            GL.PopMatrix();
            RenderTexture.active = antes;
        }
    }
}
