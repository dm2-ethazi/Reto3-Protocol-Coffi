using Anuario.Interfaz;
using UnityEngine;
using UnityEngine.SceneManagement;

namespace Anuario.Juego
{
    /// <summary>
    /// Salida de la cripta (final del juego). Una losa de piedra (hijo "Losa") tapa el paso hasta que se coge la última página del anuario
    /// perdido con el elfo ya libre: entonces se hunde en el suelo y deja ver la luz de fuera. Al entrar en el volumen
    /// (este objeto, con su caja) la pantalla se funde a blanco y sale el final: tiempo de la partida, jugar otra vez o salir.
    /// El resplandor del fondo (plano y halos) está guardado en el prefab (hijo "Resplandor_Final", menú Anuario > Guardar
    /// efectos en los prefabs) y se retoca en el inspector; si no está guardado, se crea al arrancar.
    /// </summary>
    public class SalidaCripta : MonoBehaviour, Anuario.Ambiente.IEfectoGuardable
    {
        [Header("Losa y volumen")]
        [Tooltip("Tamaño de la caja que detecta al jugador, en metros (x, y, z)")]
        [SerializeField] private Vector3 tamVolumen = new Vector3(2f, 2.6f, 1.5f);
        [Tooltip("Metros que se hunde la losa (mide 3,1 m: que no quede escalón)")]
        [SerializeField] private float hundir = 3.3f;
        [Tooltip("Sonido de la losa al hundirse")]
        [SerializeField] private AudioClip sonidoLosa;
        [Header("Luz del final (tapa la pared del fondo del túnel)")]
        [Tooltip("Metros desde la losa hasta la pared que cierra el túnel. Cambiar esto o el brillo pide volver a pasar Anuario > Guardar efectos en los prefabs")]
        [SerializeField] private float fondoTunel = 8.7f;
        [Tooltip("Altura del centro del hueco al final de la escalera, en metros (sube 2,8 m)")]
        [SerializeField] private float alturaFondo = 4.6f;
        [Tooltip("Brillo HDR del fondo: aunque la niebla lo apague, sigue saturando a blanco")]
        [SerializeField] private float brilloFondo = 24f;
        [Tooltip("Intensidad de la luz de salida (la del prefab, 9, se queda corta para deslumbrar)")]
        [SerializeField] private float intensidadLuz = 28f;
        [Header("Subida hacia la luz")]
        [Tooltip("Metros de túnel desde la losa en los que salta el final, arriba de la escalera")]
        [SerializeField] private float finalEn = 7f;
        [Tooltip("Lo blanca que se pone la pantalla justo antes del final (0-1)")]
        [Range(0f, 1f)]
        [SerializeField] private float blancoMax = 0.8f;

        private Transform losa; private Vector3 losaPos;
        private Light luzFuera;
        private GameObject resplandor;
        private Transform jugador;
        private float abierta, fundido, subida;
        private bool abriendo, final;
        private GUIStyle titulo, texto;
        private const string Contenedor = "Resplandor_Final";

        // sin la liberación de Dobby (ir a verle a la sala común) la losa no se abre: es él quien la abre
        private bool Puede => Progreso.ElfoLiberado && Progreso.AnuarioEncontrado && Progreso.UltimaPagina;

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            losa = transform.Find("Losa");
            var cfp = FindAnyObjectByType<Anuario.Jugador.ControladorPrimeraPersona>();
            if (cfp != null) jugador = cfp.transform;
            if (losa != null) losaPos = losa.localPosition;
            luzFuera = GetComponentInChildren<Light>();
            if (luzFuera != null) { luzFuera.intensity = intensidadLuz; luzFuera.range = Mathf.Max(luzFuera.range, 18f); }
            var guardado = transform.Find(Contenedor);
            if (guardado != null) resplandor = guardado.gameObject;   // el resplandor guardado en el prefab
            else CrearResplandor();
            var caja = gameObject.AddComponent<BoxCollider>();
            // arriba de la escalera (sube 2,8 m entre 1,2 y 8 m de túnel): antes saltaba a 3 m y casi no se veía la luz
            float suelo = Mathf.Clamp01((finalEn - 1.2f) / 6.8f) * 2.8f;
            caja.isTrigger = true; caja.size = new Vector3(tamVolumen.x, 4f, tamVolumen.z); caja.center = new Vector3(0f, suelo + 1f, finalEn);
            if (Puede) abierta = 1f;
            Colocar();
            Progreso.Cambio += Comprobar;
        }

        /// <summary>Libera lo creado y deja de escuchar eventos.</summary>
        private void OnDestroy() => Progreso.Cambio -= Comprobar;

        private bool pedida;

        /// <summary>Con el anuario y el elfo libre: el elfo aparece y abre la losa con un chasquido (si no está, se abre sola).</summary>
        private void Comprobar()
        {
            if (!Puede || abriendo || abierta >= 1f || pedida) return;
            pedida = true;
            var elfo = ElfoEncadenado.Instancia;
            if (elfo != null && elfo.PuedeAparecer) elfo.AparecerEnSalida(losa != null ? losa.position : transform.position, AbrirLosa);
            else AbrirLosa();
        }

        /// <summary>Abre la losa de la salida.</summary>
        private void AbrirLosa()
        {
            abriendo = true;
            Progreso.Avisar(Idioma.T("Una losa se hunde en la pared del fondo: ¡la salida!", "A slab sinks into the far wall: the exit!"));
            if (sonidoLosa != null && losa != null) AudioSource.PlayClipAtPoint(sonidoLosa, losa.position, 1f);
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            if (abriendo) { abierta = Mathf.MoveTowards(abierta, 1f, Time.deltaTime / 3f); Colocar(); if (abierta >= 1f) abriendo = false; }
            if (final) fundido = Mathf.MoveTowards(fundido, 1f, Time.unscaledDeltaTime / 2.5f);
            else
            {
                // al subir por la escalera la luz lo llena todo: la pantalla se va poniendo blanca hasta el final
                float objetivo = 0f;
                if (abierta > 0.9f && jugador != null)
                {
                    var l = transform.InverseTransformPoint(jugador.position);
                    if (Mathf.Abs(l.x) < 2f && l.z > 0f) objetivo = Mathf.SmoothStep(0f, blancoMax, Mathf.InverseLerp(1.5f, finalEn, l.z));
                }
                subida = Mathf.MoveTowards(subida, objetivo, Time.deltaTime * 1.5f);
            }
        }

        /// <summary>Coloca la losa según su avance.</summary>
        private void Colocar()
        {
            if (losa != null) losa.localPosition = losaPos + Vector3.down * hundir * Mathf.SmoothStep(0f, 1f, abierta);
            if (luzFuera != null) luzFuera.enabled = abierta > 0.05f;
            if (resplandor != null) resplandor.SetActive(abierta > 0.05f);
        }

        /// <summary>
        /// Al fondo del túnel no se ve la pared: un plano blanco sin iluminar (más que blanco, para que la niebla no lo apague)
        /// tapa todo el hueco, y delante unos halos aditivos lavan las paredes de los últimos metros. Solo se ve luz.
        /// </summary>
        public void Guardar()
        {
            var viejo = transform.Find(Contenedor);
            if (viejo != null) DestroyImmediate(viejo.gameObject);
            CrearResplandor();
        }

        /// <summary>El collider del plano sobra; en el editor (al guardar) Destroy no vale.</summary>
        private static void QuitarCollider(GameObject q)
        {
            var col = q.GetComponent<Collider>();
            if (Application.isPlaying) Destroy(col); else DestroyImmediate(col);
        }

        /// <summary>Crea la luz de la salida.</summary>
        private void CrearResplandor()
        {
            resplandor = new GameObject(Contenedor);
            resplandor.transform.SetParent(transform, false);

            // plano opaco que tapa la pared del fondo; más ancho y alto que el túnel (2,6 m): lo que sobra queda tras los muros
            var fondo = GameObject.CreatePrimitive(PrimitiveType.Quad);
            fondo.name = "Fondo_Luz";
            QuitarCollider(fondo);
            fondo.transform.SetParent(resplandor.transform, false);
            fondo.transform.localPosition = new Vector3(0f, alturaFondo, fondoTunel);
            fondo.transform.localScale = new Vector3(4f, 5f, 1f);
            var mFondo = new Material(Anuario.Ambiente.ShadersJuego.Unlit) { name = "M_Luz_Final" };
            mFondo.SetColor("_BaseColor", new Color(1f, 0.97f, 0.9f) * brilloFondo);
            var rf = fondo.GetComponent<Renderer>(); rf.sharedMaterial = Anuario.Ambiente.EfectosGuardados.Asset(mFondo, "M_Salida_Luz");
            rf.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off; rf.receiveShadows = false;

            // halos aditivos cada vez más grandes hacia la losa: el final del túnel se funde en la luz
            var mHalo = new Material(Anuario.Ambiente.ShadersJuego.Particulas) { name = "M_Halo_Final" };
            mHalo.SetFloat("_Surface", 1f); mHalo.SetFloat("_Blend", 2f);
            mHalo.SetFloat("_SrcBlend", (float)UnityEngine.Rendering.BlendMode.SrcAlpha);
            mHalo.SetFloat("_DstBlend", (float)UnityEngine.Rendering.BlendMode.One);
            mHalo.SetFloat("_ZWrite", 0f);
            mHalo.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            mHalo.renderQueue = (int)UnityEngine.Rendering.RenderQueue.Transparent;
            mHalo.SetTexture("_BaseMap", Anuario.Ambiente.EfectosGuardados.Asset(Anuario.Ambiente.Efectos.Suave(), "T_Efecto_Suave"));
            mHalo.SetColor("_BaseColor", new Color(1f, 0.96f, 0.88f, 1f) * 3f);
            mHalo = Anuario.Ambiente.EfectosGuardados.Asset(mHalo, "M_Salida_Halo");
            for (int i = 0; i < 4; i++)
            {
                var h = GameObject.CreatePrimitive(PrimitiveType.Quad);
                h.name = $"Halo_{i}";
                QuitarCollider(h);
                h.transform.SetParent(resplandor.transform, false);
                float z = fondoTunel - 0.35f - i * 0.8f;
                h.transform.localPosition = new Vector3(0f, alturaFondo - i * 0.3f, z);   // bajan con la escalera
                h.transform.localScale = new Vector3(2.6f, 3.2f, 1f);   // del tamaño del túnel: más grandes se colaban por las juntas de la bóveda
                var rh = h.GetComponent<Renderer>(); rh.sharedMaterial = mHalo;
                rh.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off; rh.receiveShadows = false;
            }
        }

        /// <summary>Responde cuando algo entra en la zona.</summary>
        private void OnTriggerEnter(Collider otro)
        {
            if (final || abierta < 0.9f || otro.GetComponentInParent<Anuario.Jugador.ControladorPrimeraPersona>() == null) return;
            final = true;
            fundido = subida;   // sigue desde lo blanca que ya estaba la pantalla
            Progreso.Escapar();
            var jugador = otro.GetComponentInParent<Anuario.Jugador.ControladorPrimeraPersona>();
            jugador.Bloqueado = true; jugador.BloquearCursor(false);
        }

        /// <summary>Dibuja la interfaz en pantalla.</summary>
        private void OnGUI()
        {
            if (!final)
            {
                if (subida <= 0.001f) return;
                GUI.color = new Color(1f, 0.97f, 0.9f, subida);
                GUI.DrawTexture(new Rect(0, 0, Screen.width, Screen.height), Texture2D.whiteTexture);
                GUI.color = Color.white;
                return;
            }
            Anuario.Interfaz.EstiloUI.Empezar(Anuario.Interfaz.EstiloUI.Estilo.Piedra);   // pantalla final: losa como el menú principal
            float w = Screen.width, h = Screen.height;
            GUI.color = new Color(1f, 0.97f, 0.9f, fundido);
            GUI.DrawTexture(new Rect(0, 0, w, h), Texture2D.whiteTexture);
            GUI.color = Color.white;
            if (fundido < 0.95f) return;
            if (titulo == null)
            {
                titulo = Anuario.Interfaz.EstiloUI.Titulo(0.05f);
                texto = Anuario.Interfaz.EstiloUI.Texto(0.028f, TextAnchor.MiddleCenter);
            }
            int seg = Mathf.RoundToInt(Progreso.TiempoJugado);   // toda la partida, también lo jugado antes de guardar
            string tiempo = seg >= 3600 ? $"{seg / 3600}:{seg / 60 % 60:00}:{seg % 60:00}" : $"{seg / 60}:{seg % 60:00}";
            var panel = new Rect(w * 0.18f, h * 0.2f, w * 0.64f, h * 0.55f);
            Anuario.Interfaz.EstiloUI.Panel(panel);
            GUI.Label(new Rect(panel.x, h * 0.25f, panel.width, h * 0.1f), Idioma.T("Has escapado de la cripta", "You escaped the crypt"), titulo);
            Anuario.Interfaz.EstiloUI.Separador(panel.x + panel.width * 0.2f, h * 0.355f, panel.width * 0.6f);
            GUI.Label(new Rect(w * 0.22f, h * 0.38f, w * 0.56f, h * 0.14f),
                Idioma.T($"Con el anuario completo bajo el brazo y Dobby libre, sales a la luz.\n{Progreso.NumPaginas} de {Progreso.TotalPaginas} páginas sueltas · {Anuario.Interaccion.FichaPersonaje.Descubiertos} de {Anuario.Interaccion.FichaPersonaje.Total} retratos\nTiempo: {tiempo}",
                          $"With the complete yearbook under your arm and Dobby free, you step into the light.\n{Progreso.NumPaginas} of {Progreso.TotalPaginas} loose pages · {Anuario.Interaccion.FichaPersonaje.Descubiertos} of {Anuario.Interaccion.FichaPersonaje.Total} portraits\nTime: {tiempo}"), texto);
            float bw = w * 0.25f, bh = h * 0.07f;
            var rJugar = new Rect(w / 2 - bw - 10, h * 0.58f, bw, bh); var rSalir = new Rect(w / 2 + 10, h * 0.58f, bw, bh);
            if (Anuario.Interfaz.EstiloUI.Boton(rJugar, Idioma.T("Jugar otra vez", "Play again")))
            {
                Progreso.Borrar();
                Progreso.OlvidarLlaves();
                MenuPrincipal.SaltarLaProximaVez = true;   // directamente a la caída, sin el menú
                SceneManager.LoadScene(SceneManager.GetActiveScene().buildIndex);
            }
            if (Anuario.Interfaz.EstiloUI.Boton(rSalir, Idioma.T("Salir", "Quit")))
            {
#if UNITY_EDITOR
                UnityEditor.EditorApplication.isPlaying = false;
#else
                Application.Quit();
#endif
            }
        }
    }
}
