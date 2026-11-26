using UnityEngine;

namespace Anuario.Jugador
{
    /// <summary>
    /// Pasos del jugador según el suelo que pisa: piedra (por defecto), madera o charco.
    /// Mira el material del suelo justo debajo (también en mallas con varios materiales,
    /// por el submesh del triángulo pisado). Va junto a ControladorPrimeraPersona.
    /// </summary>
    [RequireComponent(typeof(CharacterController))]
    public class PasosJugador : MonoBehaviour
    {
        [SerializeField] private AudioClip[] piedra;
        [SerializeField] private AudioClip[] madera;
        [SerializeField] private AudioClip[] agua;
        [Tooltip("Metros entre paso y paso al andar (al correr la zancada es algo más larga)")]
        [SerializeField] private float zancada = 0.75f;
        [Range(0f, 1f)] [SerializeField] private float volumen = 0.45f;

        private CharacterController cc;
        private AudioSource fuente;
        private Vector3 anterior;
        private float recorrido;
        private int ultimo = -1;

        private void Awake()
        {
            cc = GetComponent<CharacterController>();
            fuente = gameObject.AddComponent<AudioSource>();
            fuente.playOnAwake = false;
            fuente.spatialBlend = 0f;
            anterior = transform.position;
        }

        private void Update()
        {
            var mov = transform.position - anterior; mov.y = 0f;
            anterior = transform.position;
            float v = Time.deltaTime > 0f ? mov.magnitude / Time.deltaTime : 0f;
            if (!cc.isGrounded || v < 0.3f) { recorrido = Mathf.Min(recorrido, zancada * 0.6f); return; }

            recorrido += mov.magnitude;
            float z = v > 3.5f ? zancada * 1.25f : zancada;
            if (recorrido < z) return;
            recorrido = 0f;
            Sonar(v > 3.5f);
        }

        private void Sonar(bool corriendo)
        {
            var lista = Suelo() switch { "Agua" => agua, "Madera" => madera, _ => piedra };
            if (lista == null || lista.Length == 0) return;
            int i = Random.Range(0, lista.Length);
            if (lista.Length > 1 && i == ultimo) i = (i + 1) % lista.Length;    // no repetir el mismo dos veces
            ultimo = i;
            fuente.pitch = Random.Range(0.92f, 1.08f);
            fuente.PlayOneShot(lista[i], volumen * Random.Range(0.8f, 1f) * (corriendo ? 1.25f : 1f));
        }

        /// <summary>"Agua", "Madera" o "Piedra" según el material del triángulo que hay bajo los pies.</summary>
        private string Suelo()
        {
            if (!Physics.Raycast(transform.position + Vector3.up * 0.3f, Vector3.down, out var h, 0.8f, ~0, QueryTriggerInteraction.Ignore))
                return "Piedra";
            var r = h.collider.GetComponent<Renderer>();
            if (r == null) return "Piedra";
            var mats = r.sharedMaterials;
            Material m = mats.Length > 0 ? mats[0] : null;
            if (mats.Length > 1 && h.collider is MeshCollider mc && mc.sharedMesh != null && h.triangleIndex >= 0)
            {
                int indice = h.triangleIndex * 3;
                var malla = mc.sharedMesh;
                for (int s = 0; s < malla.subMeshCount && s < mats.Length; s++)
                {
                    var d = malla.GetSubMesh(s);
                    if (indice >= d.indexStart && indice < d.indexStart + d.indexCount) { m = mats[s]; break; }
                }
            }
            if (m == null) return "Piedra";
            if (m.name.Contains("Agua")) return "Agua";
            if (m.name.Contains("Madera")) return "Madera";
            return "Piedra";
        }
    }
}
