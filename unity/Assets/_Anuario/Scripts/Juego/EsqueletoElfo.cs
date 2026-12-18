using System.Collections.Generic;
using System.IO;
using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// Esqueleto hecho al arrancar para el modelo de Dobby (una malla de TRELLIS sin huesos): cadera, pecho, cabeza, dos
    /// brazos con antebrazo y dos piernas con espinilla. Articulaciones y pesos vienen precalculados en
    /// Resources/Dobby_Pesos.bytes (ver <see cref="Crear"/>), comprobados fuera de Unity en varias posturas.
    /// La malla pasa a un SkinnedMeshRenderer y <see cref="Aplicar"/> pone una postura: giros en grados en el marco del
    /// personaje (X a su derecha, Y arriba, Z hacia donde mira).
    /// </summary>
    public class EsqueletoElfo
    {
        /// <summary>Giros de las articulaciones en una postura.</summary>
        public struct Postura
        {
            public Vector3 cadera, pecho, cabeza, brazoI, brazoD, antebrazoI, antebrazoD, piernaI, piernaD, espinillaI, espinillaD;
        }

        public Transform Cadera, Pecho, Cabeza, BrazoI, BrazoD, AntebrazoI, AntebrazoD, PiernaI, PiernaD, EspinillaI, EspinillaD;
        private Quaternion marco;   // del marco del personaje al de la malla

        /// <summary>Pasa un giro al marco del modelo.</summary>
        private Quaternion C(Vector3 e) => marco * Quaternion.Euler(e) * Quaternion.Inverse(marco);

        /// <summary>Coloca el esqueleto en la postura indicada.</summary>
        public void Aplicar(Postura p)
        {
            Cadera.localRotation = C(p.cadera); Pecho.localRotation = C(p.pecho); Cabeza.localRotation = C(p.cabeza);
            BrazoI.localRotation = C(p.brazoI); BrazoD.localRotation = C(p.brazoD);
            AntebrazoI.localRotation = C(p.antebrazoI); AntebrazoD.localRotation = C(p.antebrazoD);
            PiernaI.localRotation = C(p.piernaI); PiernaD.localRotation = C(p.piernaD);
            EspinillaI.localRotation = C(p.espinillaI); EspinillaD.localRotation = C(p.espinillaD);
        }

        /// <summary>El hueso (antebrazo o espinilla) más cercano a un punto, para que los grilletes sigan a muñecas y tobillos.</summary>
        public Transform ExtremoCercano(Vector3 mundo)
        {
            Transform mejor = null; float d = float.MaxValue;
            foreach (var t in new[] { AntebrazoI, AntebrazoD, EspinillaI, EspinillaD })
            {
                // el extremo del hueso: su hijo no existe, se usa el punto medio entre la articulación y el grillete
                float dx = Vector3.Distance(t.position, mundo);
                if (dx < d) { d = dx; mejor = t; }
            }
            return mejor;
        }

        /// <summary>Lee los pesos de un vértice.</summary>
        private static BoneWeight LeerPeso(BinaryReader br)
        {
            var p = new BoneWeight();
            p.boneIndex0 = br.ReadByte(); p.weight0 = br.ReadSingle();
            p.boneIndex1 = br.ReadByte(); p.weight1 = br.ReadSingle();
            p.boneIndex2 = br.ReadByte(); p.weight2 = br.ReadSingle();
            p.boneIndex3 = br.ReadByte(); p.weight3 = br.ReadSingle();
            return p;
        }

        /// <summary>Clave de la celda que contiene el punto.</summary>
        private static long Celda(Vector3 p, float lado) =>
            ((long)Mathf.FloorToInt(p.x / lado) + 4096) * 67108864L + ((long)Mathf.FloorToInt(p.y / lado) + 4096) * 8192L + (Mathf.FloorToInt(p.z / lado) + 4096);

        /// <summary>
        /// Monta el esqueleto sobre la malla (tiene que ser legible). Los pesos vienen precalculados en
        /// Resources/Dobby_Pesos.bytes: la malla se separó por zonas siguiendo su superficie (brazos, piernas, tronco,
        /// cabeza), los brazos van pegados al cuerpo y por eso se cortan del tronco por debajo del hombro (los vértices
        /// compartidos se duplican), y los pesos se suavizan por la superficie para que hombros, codos y rodillas doblen
        /// sin estirar triángulos. Devuelve null si no se puede (Dobby se queda rígido, sin romperse).
        /// </summary>
        public static EsqueletoElfo Crear(MeshFilter mf)
        {
            if (mf == null || mf.sharedMesh == null || !mf.sharedMesh.isReadable) return null;
            var mr = mf.GetComponent<MeshRenderer>(); if (mr == null) return null;
            var datos = Resources.Load<TextAsset>("Dobby_Pesos"); if (datos == null) return null;
            var malla = mf.sharedMesh; var v = malla.vertices;

            float corte; Vector3[] J = new Vector3[11]; Vector3[] pos; byte[] lab; BoneWeight[] pb;
            var copias = new Dictionary<long, BoneWeight>();
            using (var br = new BinaryReader(new MemoryStream(datos.bytes)))
            {
                var firma = br.ReadBytes(4);
                if (firma.Length < 4 || firma[0] != 'D' || firma[1] != 'O' || firma[2] != 'B' || firma[3] != 'Y') return null;
                br.ReadInt32(); corte = br.ReadSingle();
                for (int i = 0; i < 11; i++) J[i] = new Vector3(br.ReadSingle(), br.ReadSingle(), br.ReadSingle());
                int nW = br.ReadInt32(); pos = new Vector3[nW]; lab = new byte[nW]; pb = new BoneWeight[nW];
                for (int i = 0; i < nW; i++)
                {
                    pos[i] = new Vector3(br.ReadSingle(), br.ReadSingle(), br.ReadSingle()); lab[i] = br.ReadByte(); pb[i] = LeerPeso(br);
                }
                int nC = br.ReadInt32();
                for (int i = 0; i < nC; i++) { int w = br.ReadInt32(); int t = br.ReadByte(); copias[(long)w * 8 + t] = LeerPeso(br); }
            }

            // cada vértice de Unity con su punto de los datos (misma posición; si la malla viniera espejada, se prueba -x)
            const float lado = 0.002f;
            var rejilla = new Dictionary<long, List<int>>();
            for (int i = 0; i < pos.Length; i++)
            {
                long k = Celda(pos[i], lado);
                if (!rejilla.TryGetValue(k, out var l)) rejilla[k] = l = new List<int>(2);
                l.Add(i);
            }
            int Buscar(Vector3 p)
            {
                int cx0 = Mathf.FloorToInt(p.x / lado), cy0 = Mathf.FloorToInt(p.y / lado), cz0 = Mathf.FloorToInt(p.z / lado);
                int mejor = -1; float d = lado * lado;
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++)
                {
                    long k = ((long)(cx0 + dx) + 4096) * 67108864L + ((long)(cy0 + dy) + 4096) * 8192L + (cz0 + dz + 4096);
                    if (!rejilla.TryGetValue(k, out var l)) continue;
                    foreach (int i in l) { float dd = (pos[i] - p).sqrMagnitude; if (dd < d) { d = dd; mejor = i; } }
                }
                return mejor;
            }
            int aciertos = 0, aciertosEsp = 0;
            for (int i = 0; i < v.Length; i += 37)
            {
                if (Buscar(v[i]) >= 0) aciertos++;
                if (Buscar(new Vector3(-v[i].x, v[i].y, v[i].z)) >= 0) aciertosEsp++;
            }
            float sx = aciertosEsp > aciertos ? -1f : 1f;
            if (sx < 0f) for (int i = 0; i < 11; i++) J[i].x = -J[i].x;
            var mapa = new int[v.Length]; int perdidos = 0;
            for (int i = 0; i < v.Length; i++)
            {
                var p = new Vector3(sx * v[i].x, v[i].y, v[i].z);
                int m = Buscar(p);
                if (m < 0)
                {
                    perdidos++; float d = float.MaxValue;
                    for (int k = 0; k < pos.Length; k++) { float dd = (pos[k] - p).sqrMagnitude; if (dd < d) { d = dd; m = k; } }
                }
                mapa[i] = m;
            }
            if (perdidos > v.Length / 20)
            {
                Debug.LogWarning($"[Dobby] La malla no coincide con los pesos ({perdidos} vértices sin pareja); se queda sin esqueleto.");
                return null;
            }

            // separar brazos y piernas del tronco bajo el hombro: cada triángulo va a la zona de la mayoría de sus vértices
            var lv = new List<Vector3>(v);
            var ln = new List<Vector3>(malla.normals); var lt = new List<Vector4>(malla.tangents);
            var lu = new List<Vector2>(malla.uv); var lu2 = new List<Vector2>(malla.uv2); var lc = new List<Color>(malla.colors);
            var bw = new List<BoneWeight>(v.Length);
            for (int i = 0; i < v.Length; i++) bw.Add(pb[mapa[i]]);
            var copiaDe = new Dictionary<long, int>();
            var cuenta = new int[8];
            var subs = new int[malla.subMeshCount][];
            for (int s = 0; s < malla.subMeshCount; s++)
            {
                var tris = malla.GetTriangles(s);
                for (int t = 0; t + 2 < tris.Length; t += 3)
                {
                    System.Array.Clear(cuenta, 0, cuenta.Length);
                    for (int c = 0; c < 3; c++) cuenta[lab[mapa[tris[t + c]]]]++;
                    int zona = 0; for (int z = 1; z < cuenta.Length; z++) if (cuenta[z] > cuenta[zona]) zona = z;
                    for (int c = 0; c < 3; c++)
                    {
                        int idx = tris[t + c], w = mapa[idx];
                        if (lab[w] == zona || pos[w].y >= corte) continue;
                        long clave = (long)idx * 8 + zona;
                        if (!copiaDe.TryGetValue(clave, out int nuevoIdx))
                        {
                            nuevoIdx = lv.Count; copiaDe[clave] = nuevoIdx;
                            lv.Add(v[idx]);
                            if (ln.Count > idx) ln.Add(ln[idx]);
                            if (lt.Count > idx) lt.Add(lt[idx]);
                            if (lu.Count > idx) lu.Add(lu[idx]);
                            if (lu2.Count > idx) lu2.Add(lu2[idx]);
                            if (lc.Count > idx) lc.Add(lc[idx]);
                            bw.Add(copias.TryGetValue((long)w * 8 + zona, out var pc) ? pc : pb[w]);
                        }
                        tris[t + c] = nuevoIdx;
                    }
                }
                subs[s] = tris;
            }

            var nueva = new Mesh { name = malla.name + "_Esqueleto" };
            if (lv.Count > 65000) nueva.indexFormat = UnityEngine.Rendering.IndexFormat.UInt32;
            nueva.SetVertices(lv);
            if (ln.Count == lv.Count) nueva.SetNormals(ln);
            if (lt.Count == lv.Count) nueva.SetTangents(lt);
            if (lu.Count == lv.Count) nueva.SetUVs(0, lu);
            if (lu2.Count == lv.Count) nueva.SetUVs(1, lu2);
            if (lc.Count == lv.Count) nueva.SetColors(lc);
            nueva.subMeshCount = subs.Length;
            for (int s = 0; s < subs.Length; s++) nueva.SetTriangles(subs[s], s);
            nueva.boneWeights = bw.ToArray();

            // hacia dónde mira: los pies sobresalen por delante
            var b = malla.bounds; float y0 = b.min.y, H = Mathf.Max(0.01f, b.size.y);
            float zPies = 0f, zTodo = 0f; int nPies = 0;
            foreach (var p in v) { zTodo += p.z; if (p.y < y0 + H * 0.04f) { zPies += p.z; nPies++; } }
            zTodo /= v.Length; if (nPies > 0) zPies /= nPies;
            float frente = zPies >= zTodo ? 1f : -1f;

            var e = new EsqueletoElfo();
            e.marco = frente > 0f ? Quaternion.identity : Quaternion.Euler(0f, 180f, 0f);
            var raiz = mf.transform;
            Transform Hueso(string n, Transform padre, Vector3 posMalla)
            {
                var t = new GameObject(n).transform;
                t.SetParent(raiz, false); t.localPosition = posMalla; t.localRotation = Quaternion.identity; t.localScale = Vector3.one;
                if (padre != null) t.SetParent(padre, true);
                return t;
            }
            // mismo orden que los datos: cadera, pecho, cabeza, brazo/antebrazo I, brazo/antebrazo D, pierna/espinilla I, pierna/espinilla D
            e.Cadera = Hueso("Cadera", null, J[0]);
            e.Pecho = Hueso("Pecho", e.Cadera, J[1]);
            e.Cabeza = Hueso("Cabeza", e.Pecho, J[2]);
            e.BrazoI = Hueso("Brazo_I", e.Pecho, J[3]); e.AntebrazoI = Hueso("Antebrazo_I", e.BrazoI, J[4]);
            e.BrazoD = Hueso("Brazo_D", e.Pecho, J[5]); e.AntebrazoD = Hueso("Antebrazo_D", e.BrazoD, J[6]);
            e.PiernaI = Hueso("Pierna_I", e.Cadera, J[7]); e.EspinillaI = Hueso("Espinilla_I", e.PiernaI, J[8]);
            e.PiernaD = Hueso("Pierna_D", e.Cadera, J[9]); e.EspinillaD = Hueso("Espinilla_D", e.PiernaD, J[10]);
            var huesos = new[] { e.Cadera, e.Pecho, e.Cabeza, e.BrazoI, e.AntebrazoI, e.BrazoD, e.AntebrazoD, e.PiernaI, e.EspinillaI, e.PiernaD, e.EspinillaD };
            var bind = new Matrix4x4[huesos.Length];
            for (int i = 0; i < huesos.Length; i++) bind[i] = huesos[i].worldToLocalMatrix * raiz.localToWorldMatrix;
            nueva.bindposes = bind;
            nueva.RecalculateBounds();

            var mats = mr.sharedMaterials; var sombras = mr.shadowCastingMode;
            Object.DestroyImmediate(mr); Object.DestroyImmediate(mf);
            var smr = raiz.gameObject.AddComponent<SkinnedMeshRenderer>();
            smr.sharedMaterials = mats; smr.shadowCastingMode = sombras;
            smr.bones = huesos; smr.rootBone = e.Cadera; smr.sharedMesh = nueva;
            smr.updateWhenOffscreen = true;
            Debug.Log($"[Dobby] Esqueleto montado: {v.Length} vértices, {lv.Count - v.Length} duplicados en los cortes.");
            return e;
        }
    }
}
