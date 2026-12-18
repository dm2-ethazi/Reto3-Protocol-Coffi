using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;

namespace Anuario.Ambiente
{
    /// <summary>
    /// Grietas de los muros. Antes eran decals de URP (Grieta_*) y en algunas salas se veían como una franja azul lisa
    /// (se pintaba el mapa de normales en lugar de la grieta). Al cargar la sala cada decal Grieta_* se apaga y en su
    /// sitio se pone la grieta pegada al muro: un plano con la textura de la grieta (con su transparencia y su relieve),
    /// oscura y sin brillo, que es lo que pide una mazmorra. El tamaño y el giro son los del decal.
    /// </summary>
    public static class GrietasMuro
    {
        private static Material material;

        /// <summary>Se apunta a la carga de escenas al arrancar.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void AlCargar()
        {
            UnityEngine.SceneManagement.SceneManager.sceneLoaded -= AlCargarEscena;
            UnityEngine.SceneManagement.SceneManager.sceneLoaded += AlCargarEscena;
            Cambiar();
        }

        /// <summary>Prepara la escena recién cargada.</summary>
        private static void AlCargarEscena(UnityEngine.SceneManagement.Scene s, UnityEngine.SceneManagement.LoadSceneMode m) => Cambiar();

        /// <summary>Cambia los muros agrietados de la escena.</summary>
        private static void Cambiar()
        {
            foreach (var d in Object.FindObjectsByType<DecalProjector>(FindObjectsSortMode.None))
            {
                if (!d.name.StartsWith("Grieta") || !d.enabled) continue;
                var mat = MaterialGrieta(d.material);
                if (mat == null) continue;
                d.enabled = false;
                var t = d.transform;
                // el decal proyecta hacia +Z: el muro está delante, a lo sumo a la profundidad de la caja
                var origen = t.TransformPoint(new Vector3(d.pivot.x, d.pivot.y, d.pivot.z - d.size.z * 0.5f));
                Vector3 pos, normal;
                if (Physics.Raycast(origen, t.forward, out var h, d.size.z + 0.6f, ~0, QueryTriggerInteraction.Ignore)) { pos = h.point; normal = h.normal; }
                else { pos = t.TransformPoint(d.pivot); normal = -t.forward; }
                var q = GameObject.CreatePrimitive(PrimitiveType.Quad);
                Object.Destroy(q.GetComponent<Collider>());
                q.name = d.name + "_Muro";
                q.transform.SetParent(t, true);
                q.transform.position = pos + normal * 0.006f;
                var arriba = Vector3.ProjectOnPlane(t.up, normal); if (arriba.sqrMagnitude < 1e-4f) arriba = Vector3.up;
                q.transform.rotation = Quaternion.LookRotation(-normal, arriba);
                var esc = t.lossyScale;
                q.transform.localScale = Vector3.one;
                var ls = q.transform.lossyScale;
                q.transform.localScale = new Vector3(d.size.x * Mathf.Abs(esc.x) / ls.x, d.size.y * Mathf.Abs(esc.y) / ls.y, 1f);
                var r = q.GetComponent<Renderer>();
                r.sharedMaterial = mat;
                r.shadowCastingMode = ShadowCastingMode.Off;
            }
        }

        /// <summary>
        /// Lo llama el menú Anuario > Guardar efectos en los prefabs: deja la grieta como asset (Resources/Efectos/M_Grieta_Muro)
        /// a partir del primer decal Grieta* de la escena abierta. Sin ninguno, no guarda nada.
        /// </summary>
        [Anuario.Ambiente.GuardarMateriales]
        private static void GuardarMateriales()
        {
            material = null;
            foreach (var d in Object.FindObjectsByType<DecalProjector>(FindObjectsInactive.Include, FindObjectsSortMode.None))
                if (d.name.StartsWith("Grieta") && MaterialGrieta(d.material) != null) return;
            Debug.LogWarning("GrietasMuro: no hay decals Grieta* en la escena abierta; M_Grieta_Muro no se ha guardado.");
        }

        /// <summary>Lit de URP transparente con la textura y el relieve del decal, oscurecido. Si está guardado, el de Resources/Efectos.</summary>
        private static Material MaterialGrieta(Material decal)
        {
            if (material != null) return material;
            material = Anuario.Ambiente.EfectosGuardados.Cargar<Material>("M_Grieta_Muro");
            if (material != null) return material;
            if (decal == null) return null;
            Texture baseMap = decal.HasProperty("Base_Map") ? decal.GetTexture("Base_Map") : null;
            Texture normal = decal.HasProperty("Normal_Map") ? decal.GetTexture("Normal_Map") : null;
            if (baseMap == null) return null;
            var m = new Material(Anuario.Ambiente.ShadersJuego.Lit) { name = "M_Grieta_Muro" };
            m.SetTexture("_BaseMap", baseMap);
            m.SetColor("_BaseColor", new Color(0.55f, 0.5f, 0.45f, 1f));
            m.SetFloat("_Smoothness", 0.05f);
            if (normal != null) { m.SetTexture("_BumpMap", normal); m.SetFloat("_BumpScale", 1f); m.EnableKeyword("_NORMALMAP"); }
            m.SetFloat("_Surface", 1f); m.SetFloat("_Blend", 0f);
            m.SetFloat("_SrcBlend", (float)BlendMode.SrcAlpha); m.SetFloat("_DstBlend", (float)BlendMode.OneMinusSrcAlpha);
            m.SetFloat("_ZWrite", 0f);
            m.SetOverrideTag("RenderType", "Transparent");
            m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            m.renderQueue = (int)RenderQueue.Transparent - 10;
            return material = Anuario.Ambiente.EfectosGuardados.Asset(m, "M_Grieta_Muro");
        }
    }
}
