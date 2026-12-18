using Anuario.Juego;
using Anuario.Magia;
using UnityEngine;
using UnityEngine.Rendering;
using Anuario.Interfaz;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Sello mágico sobre la tapa del sarcófago de Slytherin: el reto de los tres hechizos.
    ///  1. Oculto: con Lumos encendido y cerca aparece una runa verde.
    ///  2. Con el hechizo Abrir la runa gira y se vuelve dorada (la cerradura cede).
    ///  3. Con el Rayo el sello se rompe y aparece el emblema de Slytherin.
    /// Si el emblema ya se encontró en otra partida guardada, empieza roto.
    /// La runa (hijo "Runa_Sello") está guardada en el prefab con su material y su textura (menú Anuario > Guardar
    /// efectos en los prefabs); si no está guardada, se crea al empezar.
    /// </summary>
    public class Sello : Interactuable, Anuario.Ambiente.IEfectoGuardable
    {
        private const string NombreRuna = "Runa_Sello";
        [Tooltip("Distancia máxima de la varita con Lumos a la que aparece la runa, en metros")]
        [SerializeField] private float distanciaLumos = 4.5f;
        private int estado;                 // 0 oculto, 1 runa visible, 2 abierto, 3 roto
        private Transform runa;
        private Material mat;
        private float giro;

        public bool Roto => estado == 3;
        public override bool Disponible => estado == 1 || estado == 2;
        public override string Aviso => estado == 1 ? Idioma.T("Una runa sella el sarcófago", "A rune seals the sarcophagus") : estado == 2 ? Idioma.T("El sello está agrietado", "The seal is cracked") : "";

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            runa = transform.Find(NombreRuna);
            if (Progreso.Encontrado(Casa.Slytherin))
            {
                estado = 3;
                if (runa != null) Destroy(runa.gameObject);   // la runa guardada en el prefab sobra
                runa = null;
                return;
            }
            if (runa == null) runa = CrearRuna();
            mat = runa.GetComponent<MeshRenderer>().material;   // copia propia: el color cambia en juego sin tocar el asset guardado
            Tenir(new Color(0.3f, 1f, 0.45f, 0f));
        }

        /// <summary>Monta la runa en el prefab (menú Anuario > Guardar efectos en los prefabs).</summary>
        public void Guardar()
        {
            var vieja = transform.Find(NombreRuna);
            if (vieja != null) DestroyImmediate(vieja.gameObject);
            CrearRuna();
        }

        /// <summary>Crea la runa del sello.</summary>
        private Transform CrearRuna()
        {
            var q = GameObject.CreatePrimitive(PrimitiveType.Quad).transform;
            q.name = NombreRuna;
            if (Application.isPlaying) Destroy(q.GetComponent<Collider>()); else DestroyImmediate(q.GetComponent<Collider>());
            q.SetParent(transform, false);
            q.localPosition = Vector3.up * 0.02f; q.localRotation = Quaternion.Euler(90f, 0f, 0f); q.localScale = Vector3.one * 0.7f;
            var sh = Anuario.Ambiente.ShadersJuego.Particulas;
            var m = new Material(sh);
            m.SetFloat("_Surface", 1f); m.SetFloat("_Blend", 2f);
            m.SetOverrideTag("RenderType", "Transparent");
            m.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha); m.SetInt("_DstBlend", (int)BlendMode.One);
            m.SetInt("_ZWrite", 0); m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT"); m.renderQueue = (int)RenderQueue.Transparent;
            m.SetTexture("_BaseMap", Anuario.Ambiente.EfectosGuardados.Asset(Runa(128), "T_Sello_Runa"));
            m.SetColor("_BaseColor", new Color(0.3f, 1f, 0.45f, 0f));
            m = Anuario.Ambiente.EfectosGuardados.Asset(m, "M_Sello_Runa");
            var rend = q.GetComponent<MeshRenderer>();
            rend.sharedMaterial = m;
            rend.shadowCastingMode = ShadowCastingMode.Off;
            return q;
        }

        /// <summary>Cambia el color de la runa.</summary>
        private void Tenir(Color c) { if (mat != null) mat.SetColor("_BaseColor", c); }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            if (runa == null || estado == 3) return;
            if (estado == 0 && Hechizos.LumosActivo && Vector3.Distance(Hechizos.PosicionVarita, transform.position) < distanciaLumos)
            {
                estado = 1; Progreso.Avisar(Idioma.T("Lumos revela una runa en la tapa del sarcófago", "Lumos reveals a rune on the sarcophagus lid"));
            }
            float a = estado == 0 ? 0f : 0.75f + 0.25f * Mathf.Sin(Time.time * 3f);
            giro += Time.deltaTime * (estado == 2 ? 60f : 12f);
            runa.localRotation = Quaternion.Euler(90f, giro, 0f);
            Tenir(estado == 2 ? new Color(1f, 0.78f, 0.3f, a) : new Color(0.3f, 1f, 0.45f, a));
        }

        public override void Interactuar(InteraccionJugador jugador)
        {
            Progreso.Avisar(estado == 1 ? Idioma.T("La runa no cede con la mano: prueba con el hechizo Abrir", "The rune won't yield to your hand: try the Unlock spell") : Idioma.T("Las grietas del sello brillan: rómpelo con el Rayo", "The cracks in the seal glow: break it with the Bolt"));
        }

        /// <summary>Hechizo Abrir.</summary>
        public void Abrir()
        {
            if (estado != 1) return;
            estado = 2; Progreso.Avisar(Idioma.T("La runa gira y se agrieta", "The rune turns and cracks"));
        }

        /// <summary>Impacto del Rayo.</summary>
        public void Rayo()
        {
            if (estado != 2) { if (estado == 1) Progreso.Avisar(Idioma.T("El rayo rebota en la runa: primero hay que abrirla", "The bolt bounces off the rune: it must be unlocked first")); return; }
            estado = 3; Progreso.Avisar(Idioma.T("¡El sello se rompe!", "The seal breaks!"));
            if (runa != null) Destroy(runa.gameObject);
        }

        /// <summary>Dibuja la textura de la runa.</summary>
        private static Texture2D Runa(int n)
        {
            var t = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            var c = new Vector2(n / 2f, n / 2f);
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                {
                    var p = new Vector2(x + 0.5f, y + 0.5f) - c; float r = p.magnitude / (n / 2f), ang = Mathf.Atan2(p.y, p.x);
                    float aro = Mathf.Clamp01(1f - Mathf.Abs(r - 0.86f) / 0.04f) + Mathf.Clamp01(1f - Mathf.Abs(r - 0.7f) / 0.025f);
                    float rayos = r < 0.68f && r > 0.2f ? Mathf.Clamp01(1f - Mathf.Abs(Mathf.Sin(ang * 3f)) / 0.06f) : 0f;   // tres trazos
                    float serp = Mathf.Clamp01(1f - Mathf.Abs(r - (0.4f + 0.12f * Mathf.Sin(ang * 5f))) / 0.03f);           // trazo ondulado
                    float a = Mathf.Clamp01(aro + rayos + serp);
                    t.SetPixel(x, y, new UnityEngine.Color(1, 1, 1, a));
                }
            t.Apply();
            return t;
        }
    }
}
