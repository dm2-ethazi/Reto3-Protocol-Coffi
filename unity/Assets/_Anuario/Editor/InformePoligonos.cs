using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using UnityEditor;
using UnityEngine;

namespace Anuario.Herramientas
{
    /// <summary>
    /// Anuario > Informe de polígonos: lista las mallas de la escena abierta de más a menos triángulos, con cuántas veces
    /// aparece cada una y su total, para ver qué modelos cuestan más. También cuenta las mallas que se hacen por código
    /// (cortinas). Deja el informe completo en _capturas/poligonos.csv y los 30 más pesados en la consola.
    /// </summary>
    public static class InformePoligonos
    {
        /// <summary>Datos de una malla dentro del informe.</summary>
        private class Fila { public string malla, objeto, ruta; public int vertices, triangulos, veces; }

        /// <summary>Muestra las mallas con más polígonos de la escena.</summary>
        [MenuItem("Anuario/Informe de polígonos")]
        public static void Informe()
        {
            var filas = new Dictionary<Mesh, Fila>();
            void Sumar(Mesh m, GameObject go)
            {
                if (m == null) return;
                if (!filas.TryGetValue(m, out var f))
                {
                    long ind = 0;
                    for (int s = 0; s < m.subMeshCount; s++) ind += m.GetIndexCount(s);
                    f = filas[m] = new Fila { malla = m.name, objeto = go.name, ruta = AssetDatabase.GetAssetPath(m), vertices = m.vertexCount, triangulos = (int)(ind / 3) };
                }
                f.veces++;
            }
            foreach (var mf in Object.FindObjectsByType<MeshFilter>(FindObjectsInactive.Exclude, FindObjectsSortMode.None))
                if (mf.TryGetComponent<MeshRenderer>(out var r) && r.enabled) Sumar(mf.sharedMesh, mf.gameObject);
            foreach (var sk in Object.FindObjectsByType<SkinnedMeshRenderer>(FindObjectsInactive.Exclude, FindObjectsSortMode.None))
                if (sk.enabled) Sumar(sk.sharedMesh, sk.gameObject);

            var lista = filas.Values.ToList();
            // cortinas: se dibujan con Graphics.RenderMesh y no tienen MeshFilter; su malla vive en el componente
            var cortinas = Object.FindObjectsByType<Anuario.Ambiente.CortinaTerciopelo>(FindObjectsSortMode.None);
            if (cortinas.Length > 0)
            {
                var campo = typeof(Anuario.Ambiente.CortinaTerciopelo).GetField("malla", System.Reflection.BindingFlags.NonPublic | System.Reflection.BindingFlags.Instance);
                var m = campo?.GetValue(cortinas[0]) as Mesh;
                if (m != null)
                    lista.Add(new Fila { malla = m.name + " (por código)", objeto = "CortinaTerciopelo", ruta = "Scripts/Ambiente/CortinaTerciopelo.cs",
                                         vertices = m.vertexCount, triangulos = (int)(m.GetIndexCount(0) / 3), veces = cortinas.Length });
            }

            lista = lista.OrderByDescending(f => (long)f.triangulos * f.veces).ToList();
            long totTri = lista.Sum(f => (long)f.triangulos * f.veces), totVer = lista.Sum(f => (long)f.vertices * f.veces);

            var csv = new StringBuilder("malla;objeto;ruta;vertices;triangulos;veces;vertices_total;triangulos_total\n");
            foreach (var f in lista)
                csv.Append($"{f.malla};{f.objeto};{f.ruta};{f.vertices};{f.triangulos};{f.veces};{(long)f.vertices * f.veces};{(long)f.triangulos * f.veces}\n");
            string dir = Path.Combine(Path.GetDirectoryName(Application.dataPath) ?? ".", "_capturas");
            Directory.CreateDirectory(dir);
            string fichero = Path.Combine(dir, "poligonos.csv");
            File.WriteAllText(fichero, csv.ToString(), Encoding.UTF8);

            var log = new StringBuilder($"[Polígonos] {lista.Count} mallas, {totVer:N0} vértices y {totTri:N0} triángulos en la escena (si todo se viera a la vez). Las 30 más pesadas:\n");
            foreach (var f in lista.Take(30))
                log.Append($"{(long)f.triangulos * f.veces,10:N0} tri | {f.triangulos,8:N0} x{f.veces,-3} | {f.vertices,8:N0} vért | {f.malla} ({f.objeto}) {f.ruta}\n");
            log.Append("Informe completo: ").Append(fichero);
            Debug.Log(log.ToString());
        }
    }
}
