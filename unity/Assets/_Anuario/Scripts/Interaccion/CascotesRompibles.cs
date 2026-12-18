using UnityEngine;
using UnityEngine.SceneManagement;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Montones de cascotes de las salas (modelos SM_Cascotes_A/B de TRELLIS, objetos "Cascotes_*" que coloca
    /// Herramientas/salas.py). No traían colisión, así que el Rayo los atravesaba. Al cargar la escena, cada montón
    /// recibe una caja de colisión a su medida y este componente; el Rayo (<see cref="Anuario.Magia.Hechizos"/>) lo
    /// revienta en pedazos con física y polvo, igual que los escombros del cofre (<see cref="Rompible"/>).
    /// </summary>
    public class CascotesRompibles : MonoBehaviour
    {
        private bool roto;

        /// <summary>Se apunta a la carga de escenas al arrancar.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void AlArrancar()
        {
            Preparar();
            SceneManager.sceneLoaded -= AlCargar;
            SceneManager.sceneLoaded += AlCargar;
        }

        /// <summary>Prepara la escena recién cargada.</summary>
        private static void AlCargar(Scene s, LoadSceneMode m) => Preparar();

        /// <summary>Busca los montones (el objeto "Cascotes_*" más alto de cada uno) y los hace rompibles.</summary>
        public static void Preparar()
        {
            foreach (var t in FindObjectsByType<Transform>(FindObjectsInactive.Exclude, FindObjectsSortMode.None))
            {
                if (!t.name.StartsWith("Cascotes")) continue;
                if (t.parent != null && t.parent.name.StartsWith("Cascotes")) continue;   // pieza de un montón ya contado
                if (t.GetComponent<CascotesRompibles>() != null) continue;
                var rs = t.GetComponentsInChildren<Renderer>();
                if (rs.Length == 0) continue;
                t.gameObject.AddComponent<CascotesRompibles>().Colision(rs);
            }
        }

        /// <summary>Caja de colisión en el espacio local del montón, un poco más pequeña que su malla (los bordes son irregulares).</summary>
        private void Colision(Renderer[] rs)
        {
            if (GetComponentInChildren<Collider>() != null) return;   // ya tenía colisión propia
            var inv = transform.worldToLocalMatrix;
            Vector3 min = Vector3.positiveInfinity, max = Vector3.negativeInfinity;
            foreach (var r in rs)
            {
                var b = r.bounds;
                for (int i = 0; i < 8; i++)
                {
                    var p = inv.MultiplyPoint3x4(new Vector3(i % 2 == 0 ? b.min.x : b.max.x, (i / 2) % 2 == 0 ? b.min.y : b.max.y, i / 4 == 0 ? b.min.z : b.max.z));
                    min = Vector3.Min(min, p); max = Vector3.Max(max, p);
                }
            }
            var caja = gameObject.AddComponent<BoxCollider>();
            caja.center = (min + max) * 0.5f;
            caja.size = Vector3.Scale(max - min, new Vector3(0.8f, 0.85f, 0.8f));
        }

        /// <summary>Lo golpea el Rayo: el montón desaparece y saltan pedazos desde el punto del impacto.</summary>
        public void Romper(Vector3 impacto)
        {
            if (roto) return;
            roto = true;
            var caja = new Bounds(transform.position, Vector3.one); bool hay = false;
            foreach (var r in GetComponentsInChildren<Renderer>())
            {
                if (!r.enabled) continue;
                if (!hay) { caja = r.bounds; hay = true; } else caja.Encapsulate(r.bounds);
            }
            int n = Mathf.Clamp(Mathf.RoundToInt(caja.extents.magnitude * 10f), 10, 40);
            Rompible.Reventar(caja, impacto, n);
            gameObject.SetActive(false);
        }
    }
}
