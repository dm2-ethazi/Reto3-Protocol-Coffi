using System.Collections.Generic;
using Anuario.Interaccion;
using Anuario.Interfaz;
using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// Dobby, el elfo doméstico encadenado en la sala común. Tiene cuatro cadenas, una por casa, que van de
    /// argollas del muro a sus muñecas y tobillos: cada emblema colocado en el atril rompe la suya. Con E habla y da
    /// una pista según lo que falte. Con las cuatro rotas espera al jugador: al acercarse (o con E) se ve la liberación
    /// (se mira las manos, salta de alegría, gira entre chispas, hace una reverencia y desaparece con un chasquido).
    /// Al final, cuando se coge el anuario, reaparece junto al jugador en las criptas y abre la salida con otro chasquido
    /// (<see cref="AparecerEnSalida"/>, lo llama <see cref="SalidaCripta"/>).
    /// El prefab mira hacia -Z (la sala) con el muro detrás, en +Z. Las cadenas son piezas del modelo de eslabones de TRELLIS
    /// (Modelos/Mobiliario/eslabon, el mismo de las jaulas) colocadas a lo largo de una curva que cuelga.
    /// </summary>
    public class ElfoEncadenado : Interactuable
    {
        [Header("Modelo")]
        [Tooltip("Pieza de dos eslabones (pivote abajo, a lo largo de +Y)")]
        [SerializeField] private GameObject modeloEslabon;
        [Tooltip("Lo que mide cada pieza a lo largo de la cadena, en metros")]
        [SerializeField] private float largoEslabon = 0.07f;
        [Tooltip("Altura del elfo, en metros")]
        [SerializeField] private float alto = 0.9f;
        [Header("Sonidos")]
        [Tooltip("Sonido al romperse una cadena")]
        [SerializeField] private AudioClip sonidoRomper;
        [Tooltip("Sonido del chasquido al desaparecer")]
        [SerializeField] private AudioClip sonidoDesaparecer;
        [Header("Anclajes de las cadenas")]
        [Tooltip("Muñecas y tobillos, en metros locales (Gryffindor, Hufflepuff, Ravenclaw, Slytherin)")]
        [SerializeField] private Vector3[] grilletes = { new Vector3(-0.18f, 0.43f, 0f), new Vector3(0.18f, 0.43f, 0f), new Vector3(-0.08f, 0.05f, 0.02f), new Vector3(0.08f, 0.05f, 0.02f) };
        [Tooltip("Argollas del muro, en metros locales")]
        [SerializeField] private Vector3[] argollas = { new Vector3(-0.75f, 1.35f, 0.55f), new Vector3(0.75f, 1.35f, 0.55f), new Vector3(-0.6f, 0.12f, 0.55f), new Vector3(0.6f, 0.12f, 0.55f) };

        private readonly List<Transform>[] cadenas = { new List<Transform>(), new List<Transform>(), new List<Transform>(), new List<Transform>() };
        private readonly bool[] rotas = new bool[4];
        private Transform modelo;
        private bool libre;
        private Vector3 escalaModelo;
        private Quaternion giroModelo;   // el giro que trae del prefab (el modelo de TRELLIS va girado 180°)
        private float escalaEslabon = 0.07f;
        private readonly Vector3[] grilleteModelo = new Vector3[4];   // muñecas y tobillos en el espacio del modelo: siguen al cuerpo
        private readonly Vector3[] argollaMundo = new Vector3[4];
        private float proximoTiron, tTiron = -1f;
        private float giroMirada;

        /// <summary>El elfo de la sala (para que la salida de las criptas lo haga aparecer).</summary>
        public static ElfoEncadenado Instancia { get; private set; }
        private bool esperando, liberando, enSalida;
        private float tLib, tSal; private int frase;
        private BoxCollider caja;
        private System.Action alAbrir;
        private Vector3 losaSalida, posSalida;
        private static readonly Color ColorVoz = new Color(0.7f, 0.85f, 0.6f);

        public override string Aviso => libre ? "" : esperando ? Idioma.T("E - Hablar con Dobby, ya libre", "E - Talk to Dobby, now free") : Idioma.T("E - Hablar con Dobby", "E - Talk to Dobby");
        public override bool Disponible => !libre && !liberando;
        public bool PuedeAparecer => modelo != null;

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            modelo = transform.childCount > 0 ? transform.GetChild(0) : null;
            if (modelo != null) { escalaModelo = modelo.localScale; giroModelo = modelo.localRotation; }
            Instancia = this;
            caja = gameObject.AddComponent<BoxCollider>();
            caja.isTrigger = true; caja.center = new Vector3(0f, alto * 0.5f, 0f); caja.size = new Vector3(0.8f, alto, 0.6f);
            DetectarGrilletes();
            MontarEsqueleto();
            proximoTiron = Time.time + Random.Range(4f, 8f);
            for (int i = 0; i < 4; i++) CrearCadena(i);
            if (Progreso.ElfoLiberado) { for (int i = 0; i < 4; i++) Romper(i, false); Ocultar(); Progreso.Cambio += Comprobar; return; }
            for (int i = 0; i < 4; i++) if (Progreso.Colocado(Progreso.Orden[i])) Romper(i, false);
            if (Progreso.ElfoLibre) esperando = true;   // partida guardada sin cadenas pero sin haber ido a verle: sigue esperando
            Progreso.Cambio += Comprobar;
        }

        /// <summary>Libera lo creado y deja de escuchar eventos.</summary>
        private void OnDestroy() { Progreso.Cambio -= Comprobar; if (Instancia == this) Instancia = null; }

        /// <summary>Revisa el progreso y actúa si ya toca liberarlo.</summary>
        private void Comprobar()
        {
            for (int i = 0; i < 4; i++) if (!rotas[i] && Progreso.Colocado(Progreso.Orden[i])) Romper(i, true);
            if (Progreso.ElfoLibre && !esperando && !liberando && !libre) esperando = true;   // espera a que vaya el jugador
        }

        public override void Interactuar(InteraccionJugador jugador)
        {
            if (esperando) { EmpezarLiberacion(); return; }
            int quedan = Progreso.CadenasElfo;
            Casa? siguiente = null;
            foreach (var c in Progreso.Orden) if (!Progreso.Colocado(c)) { siguiente = c; break; }
            string pista = !siguiente.HasValue ? "" :
                Progreso.EnMano(siguiente.Value) ? Idioma.T($"¡Lleva el emblema de {siguiente} al atril del vestíbulo!", $"Take the {siguiente} emblem to the lectern in the entrance hall!") :
                Progreso.JaulaAbierta(siguiente.Value) ? Idioma.T($"La jaula de {siguiente} ya está abierta: coge su emblema.", $"The {siguiente} cage is already open: take its emblem.") :
                char.ToUpper(Progreso.PistaPrueba(siguiente.Value)[0]) + Progreso.PistaPrueba(siguiente.Value).Substring(1) + ".";
            Decir(quedan == 4 ? Idioma.T($"Cuatro cadenas atan a Dobby... una por casa. {pista}", $"Four chains bind Dobby... one for each house. {pista}") : Idioma.T($"A Dobby le quedan {quedan} cadenas. {pista}", $"Dobby has {quedan} chains left. {pista}"));
            hablando = 2.5f;
        }

        private float hablando;   // segundos que le quedan gesticulando después de hablar
        // esqueleto (hecho al arrancar sobre la malla) y la postura de este fotograma
        private EsqueletoElfo esq;
        private EsqueletoElfo.Postura postura;
        private readonly Transform[] huesoGrillete = new Transform[4];
        private readonly Vector3[] offGrillete = new Vector3[4];

        /// <summary>Une las partes del modelo a su esqueleto.</summary>
        private void MontarEsqueleto()
        {
            if (modelo == null) return;
            esq = EsqueletoElfo.Crear(modelo.GetComponentInChildren<MeshFilter>());
            if (esq == null) return;
            for (int i = 0; i < 4; i++)
            {
                var w = modelo.TransformPoint(grilleteModelo[i]);
                huesoGrillete[i] = esq.ExtremoCercano(w);
                offGrillete[i] = huesoGrillete[i].InverseTransformPoint(w);
            }
        }

        /// <summary>Agachado (aplasta &lt; 1) dobla rodillas y echa los brazos atrás; en el aire sube los brazos y encoge las piernas.</summary>
        private static void PosturaSalto(ref EsqueletoElfo.Postura p, float sube, float altoMax, float aplasta)
        {
            float c = Mathf.Clamp01((1f - aplasta) / 0.18f), aire = altoMax > 0f ? Mathf.Clamp01(sube / altoMax) : 0f;
            // ángulos dentro de lo que la malla aguanta sin deformarse (probado fuera de Unity): la manga va cosida a la
            // túnica, así que el hombro solo se adelanta (hasta ~50°) y casi no se abre hacia fuera; lo demás, los codos
            p.piernaI.x -= 25f * c + 20f * aire; p.piernaD.x -= 25f * c + 15f * aire;
            p.espinillaI.x += 40f * c + 30f * aire; p.espinillaD.x += 40f * c + 25f * aire;
            p.pecho.x += 12f * c; p.cabeza.x -= 10f * aire;
            p.brazoI.x += 25f * c; p.brazoD.x += 25f * c;
            // en el aire, brazos arriba por delante con los codos doblados (las manos quedan sobre la cabeza)
            p.brazoI.x -= 45f * aire; p.brazoD.x -= 45f * aire;
            p.brazoI.z -= 4f * aire; p.brazoD.z += 4f * aire;
            p.antebrazoI.x -= 100f * aire; p.antebrazoD.x -= 100f * aire;
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            if (enSalida) { EnSalida(); return; }
            if (libre) return;
            if (modelo != null)
            {
                if (liberando) Liberacion();
                else
                {
                    Animar(Time.time);   // respira, cambia el peso, mira al jugador
                    if (hablando > 0f)
                    {
                        // al hablar asiente, se balancea y gesticula con la mano derecha
                        hablando -= Time.deltaTime;
                        float g = Mathf.Clamp01(hablando), tt = Time.time;
                        modelo.localRotation = Quaternion.Euler(0f, 0f, Mathf.Sin(tt * 3.5f) * 3f * g) * modelo.localRotation;
                        postura.cabeza.x += Mathf.Sin(tt * 7f) * 6f * g;
                        postura.brazoD.x -= 30f * g; postura.brazoD.z += 10f * g;
                        postura.antebrazoD.x -= (45f + 20f * Mathf.Sin(tt * 6f)) * g;
                        postura.antebrazoD.y += Mathf.Sin(tt * 4f) * 20f * g;
                    }
                    if (esperando)
                    {
                        // sin cadenas: saltitos de impaciencia con un poco de estirón y aplastamiento
                        float u = Mathf.Repeat(Time.time * 1.6f, 1f);
                        float salto = Mathf.Max(0f, Mathf.Sin(u * Mathf.PI * 2f));
                        float apl = 1f + salto * 0.06f - (u > 0.5f ? Mathf.Sin((u - 0.5f) * Mathf.PI * 2f) * 0.07f : 0f);
                        Pose(salto * 0.06f, Vector3.zero, apl, true);
                        PosturaSalto(ref postura, salto * 0.06f, 0.06f, apl);
                        var cam = Camera.main;
                        if (cam != null && Vector3.Distance(cam.transform.position, transform.position) < 3.5f) EmpezarLiberacion();
                    }
                }
            }
            else if (esperando) Desaparecer();
            if (esq != null && modelo != null && modelo.gameObject.activeSelf) esq.Aplicar(postura);
            ColocarCadenas();
        }

        /// <summary>Coloca el cuerpo: altura del salto, giro (grados) y aplastamiento (1 normal, &lt;1 aplastado, &gt;1 estirado).
        /// sumar: encima de lo que ya puso Animar.</summary>
        private void Pose(float sube, Vector3 giro, float aplasta, bool sumar = false)
        {
            float lado = 1f / Mathf.Sqrt(Mathf.Max(0.3f, aplasta));
            var basePos = sumar ? modelo.localPosition : Vector3.zero;
            var baseRot = sumar ? modelo.localRotation : giroModelo;
            modelo.localPosition = basePos + Vector3.up * sube;
            modelo.localRotation = Quaternion.Euler(giro) * baseRot;
            modelo.localScale = new Vector3(escalaModelo.x * lado, escalaModelo.y * aplasta, escalaModelo.z * lado);
        }

        /// <summary>Avance suave de 0 a 1 entre dos instantes.</summary>
        private static float Suave(float a, float b, float t) => Mathf.SmoothStep(0f, 1f, Mathf.InverseLerp(a, b, t));

        /// <summary>Un salto de duración d que empieza en t0: se agacha, se estira al despegar, sube y se aplasta al caer.</summary>
        private static void Salto(float t, float t0, float d, float alto, ref float sube, ref float aplasta)
        {
            float u = (t - t0) / d;
            if (u < 0f || u > 1f) return;
            if (u < 0.2f) aplasta = 1f - Mathf.Sin(u / 0.2f * Mathf.PI) * 0.16f;                  // se agacha
            else if (u < 0.85f)
            {
                float v = (u - 0.2f) / 0.65f;
                sube = 4f * v * (1f - v) * alto;                                                    // parábola
                aplasta = 1f + 0.14f * (1f - Mathf.Abs(v - 0.5f) * 2f) * (v < 0.5f ? 1f : 0.4f);   // estirado al subir
            }
            else aplasta = 1f - Mathf.Sin((u - 0.85f) / 0.15f * Mathf.PI) * 0.18f;                  // aterriza
        }

        // ------------------------------------------------------------------ liberación (cuando el jugador llega)
        /// <summary>Inicia la liberación de Dobby.</summary>
        private void EmpezarLiberacion()
        {
            if (liberando) return;
            esperando = false; liberando = true; tLib = 0f; frase = 0;
        }

        /// <summary>Muestra una frase de Dobby.</summary>
        private void Decir(string texto) => Subtitulos.Decir("Dobby", texto, 0f, ColorVoz);

        /// <summary>
        /// Se mira las muñecas sin grilletes (gira la cabeza de un lado a otro), da dos saltos de alegría (el segundo con
        /// media vuelta), gira entre chispas subiendo, hace una reverencia larga y desaparece con un chasquido.
        /// Todo con curvas suaves, estirones y aplastamientos para que no quede tieso.
        /// </summary>
        private void Liberacion()
        {
            tLib += Time.deltaTime;
            float t = tLib, sube = 0f, aplasta = 1f;
            var giro = Vector3.zero;
            var p = new EsqueletoElfo.Postura();
            p.brazoI.z = -6f; p.brazoD.z = 6f; p.antebrazoI.x = p.antebrazoD.x = -12f;
            p.pecho.x = Mathf.Sin(t * 2.1f) * 1.5f;
            if (frase == 0) { frase = 1; Decir(Idioma.T("¿Las cadenas...? ¡Dobby ya no tiene cadenas!", "The chains...? Dobby has no more chains!")); }
            // 0 - 1.6: se mira las manos, incrédulo
            float mira = Suave(0f, 0.5f, t) * (1f - Suave(1.3f, 1.7f, t));
            float cuerpo = esq != null ? 0.35f : 1f;
            giro.x += 22f * mira * cuerpo;
            giro.y += Mathf.Sin(t * 4f) * 18f * mira * cuerpo;
            giro.z += Mathf.Sin(t * 2f) * 4f * mira;
            // levanta las dos manos delante de la cara y las mira, girándolas
            p.brazoI.x -= 55f * mira; p.brazoD.x -= 55f * mira;
            p.brazoI.z += 10f * mira; p.brazoD.z -= 10f * mira;
            p.antebrazoI.x -= 55f * mira; p.antebrazoD.x -= 55f * mira;
            p.antebrazoI.y += Mathf.Sin(t * 5f) * 30f * mira; p.antebrazoD.y -= Mathf.Sin(t * 5f + 1f) * 30f * mira;
            p.cabeza.x += 28f * mira; p.cabeza.y += Mathf.Sin(t * 2.5f) * 20f * mira;
            // 1.6 - 3.6: dos saltos; el segundo con media vuelta
            Salto(t, 1.6f, 0.9f, 0.22f, ref sube, ref aplasta);
            Salto(t, 2.6f, 1.0f, 0.32f, ref sube, ref aplasta);
            giro.y += 180f * Suave(2.8f, 3.4f, t);
            if (frase == 1 && t > 2.45f) { frase = 2; Anuario.Ambiente.Efectos.Chispas(transform.position + Vector3.up * 0.05f, new Color(1f, 0.85f, 0.5f), 20, 1f, 1f, 0.03f); }
            // 3.6 - 5.2: gira sobre sí mismo entre chispas, flotando un poco
            float vuelta = Suave(3.6f, 5.2f, t);
            giro.y += 540f * vuelta;
            sube += Mathf.Sin(Mathf.InverseLerp(3.6f, 5.2f, t) * Mathf.PI) * 0.2f * (t > 3.6f && t < 5.2f ? 1f : 0f);
            giro.z += Mathf.Sin(t * 9f) * 6f * (t > 3.6f && t < 5.2f ? 1f : 0f);
            // al girar, brazos abiertos y la cabeza hacia arriba
            float abre = Mathf.Sin(Mathf.Clamp01(Mathf.InverseLerp(3.5f, 5.3f, t)) * Mathf.PI);
            // brazos abiertos: codos doblados y antebrazos girados hacia fuera (el hombro casi no se abre)
            p.brazoI.x -= 30f * abre; p.brazoD.x -= 30f * abre; p.brazoI.z -= 9f * abre; p.brazoD.z += 9f * abre;
            p.antebrazoI.x -= 50f * abre; p.antebrazoD.x -= 50f * abre;
            p.antebrazoI.y -= 40f * abre; p.antebrazoD.y += 40f * abre; p.cabeza.x -= 20f * abre;
            p.piernaI.x -= 15f * abre; p.espinillaI.x += 30f * abre;
            if (frase == 2 && t > 3.6f)
            {
                frase = 3; Decir(Idioma.T("¡Dobby es libre! ¡Libre como el humo de la chimenea!", "Dobby is free! Free as the smoke from the chimney!"));
                Anuario.Ambiente.Efectos.Chispas(transform.position + Vector3.up * 0.5f, new Color(1f, 0.85f, 0.5f), 60, 1.4f, 1.8f, 0.035f);
            }
            // 5.4 - 8.6: reverencia lenta, se queda abajo y vuelve
            float rev = Suave(5.4f, 6.2f, t) * (1f - Suave(7.8f, 8.5f, t));
            giro.x += 40f * rev * (esq != null ? 0.3f : 1f);
            aplasta *= 1f - 0.04f * rev;
            // reverencia de verdad: se dobla por el pecho, una mano al pecho y la otra hacia atrás
            p.pecho.x += 38f * rev; p.cadera.x += 10f * rev; p.cabeza.x += 18f * rev;
            p.brazoD.x -= 45f * rev; p.brazoD.z -= 15f * rev; p.antebrazoD.x -= 85f * rev;   // mano al pecho
            p.brazoI.x += 30f * rev; p.brazoI.z -= 10f * rev;
            p.piernaD.x += 12f * rev; p.espinillaI.x += 10f * rev;
            if (frase == 3 && t > 5.5f) { frase = 4; Decir(Idioma.T("Dobby nunca olvidará esto. Baja a las criptas: la última página del anuario está en el cofre del fondo. Dobby te esperará allí.", "Dobby will never forget this. Go down to the crypts: the last page of the yearbook is in the chest at the back. Dobby will wait for you there.")); }
            // 8.6 - 9: se agacha y chasquea los dedos
            if (t > 8.6f) aplasta *= 1f - Mathf.Sin(Mathf.InverseLerp(8.6f, 9f, t) * Mathf.PI) * 0.15f;
            // chasquido: levanta la mano derecha
            float chas = Suave(8.2f, 8.6f, t);
            p.brazoD.x -= 45f * chas; p.antebrazoD.x -= 85f * chas;
            if (t > 9f) { Desaparecer(); return; }
            PosturaSalto(ref p, sube, 0.32f, aplasta);
            Pose(sube, giro, aplasta);
            postura = p;
            if (esq != null) esq.Aplicar(postura);
        }

        /// <summary>Se esconde sin desactivar el objeto (para poder reaparecer en las criptas).</summary>
        private void Ocultar()
        {
            libre = true; esperando = false; liberando = false;
            if (modelo != null) modelo.gameObject.SetActive(false);
            if (caja != null) caja.enabled = false;
        }

        // ------------------------------------------------------------------ final: abre la salida de las criptas
        private Transform raizSalida;

        /// <summary>
        /// Aparece con un chasquido delante del jugador, le da las gracias, se vuelve hacia la losa y la abre.
        /// Solo se mueve el cuerpo (a un objeto aparte): las argollas del muro se quedan en la sala común. Antes se movía el
        /// objeto entero y las argollas aparecían flotando en las criptas.
        /// </summary>
        public void AparecerEnSalida(Vector3 losa, System.Action abrir)
        {
            var cam = Camera.main;
            if (cam == null || modelo == null) { abrir?.Invoke(); return; }
            var f = cam.transform.forward; f.y = 0f; if (f.sqrMagnitude < 0.01f) f = Vector3.forward; f.Normalize();
            var p = cam.transform.position + f * 1.6f;
            if (Physics.Raycast(p + Vector3.up * 0.3f, Vector3.down, out var h, 4f, ~0, QueryTriggerInteraction.Ignore)) p = h.point;
            else p.y -= 1.6f;
            for (int i = 0; i < 4; i++) { foreach (var e in cadenas[i]) if (e != null) Destroy(e.gameObject); cadenas[i].Clear(); }
            if (raizSalida == null)
            {
                raizSalida = new GameObject("Dobby_Salida").transform;
                raizSalida.localScale = transform.lossyScale;
                modelo.SetParent(raizSalida, false);
            }
            raizSalida.SetPositionAndRotation(p, Quaternion.LookRotation(f));   // el frente (-Z) mira al jugador
            losaSalida = losa; alAbrir = abrir;
            modelo.gameObject.SetActive(true);
            Pose(0f, Vector3.zero, 1f);
            enSalida = true; tSal = 0f; frase = 0; libre = true;
            Chasquido(p + Vector3.up * alto * 0.5f);
        }

        /// <summary>Coloca al elfo junto a la salida.</summary>
        private void EnSalida()
        {
            tSal += Time.deltaTime;
            float t = tSal, sube = 0f, aplasta = 1f;
            var giro = Vector3.zero;
            var p = new EsqueletoElfo.Postura();
            p.brazoI.z = -6f; p.brazoD.z = 6f; p.antebrazoI.x = p.antebrazoD.x = -12f;
            p.pecho.x = Mathf.Sin(t * 2.1f) * 1.5f;
            // al aparecer abre los brazos
            float aparece = 1f - Suave(0f, 0.8f, t);
            p.brazoI.x -= 30f * aparece; p.brazoD.x -= 30f * aparece; p.brazoI.z -= 9f * aparece; p.brazoD.z += 9f * aparece;
            p.antebrazoI.x -= 50f * aparece; p.antebrazoD.x -= 50f * aparece;
            p.antebrazoI.y -= 40f * aparece; p.antebrazoD.y += 40f * aparece;
            // aparece estirado y se asienta
            if (t < 0.35f) aplasta = 1f + Mathf.Sin(t / 0.35f * Mathf.PI) * 0.2f;
            if (frase == 0 && t > 0.3f) { frase = 1; Decir(Idioma.T("¡Lo has encontrado! Dobby sabía que lo conseguirías.", "You found it! Dobby knew you would do it.")); }
            // 0.4 - 2.4: dos saltitos de alegría
            Salto(t, 0.4f, 0.8f, 0.14f, ref sube, ref aplasta);
            Salto(t, 1.3f, 0.8f, 0.18f, ref sube, ref aplasta);
            // 2.4 - 3.2: se vuelve hacia la losa
            var d = raizSalida.position - losaSalida; d.y = 0f;
            if (t > 2.4f && t < 3.6f && d.sqrMagnitude > 0.01f)
                raizSalida.rotation = Quaternion.Slerp(raizSalida.rotation, Quaternion.LookRotation(d.normalized), Time.deltaTime * 4f);
            // 3.2 - 3.5: se agacha y chasquea: la losa se abre
            if (t > 3.2f && t < 3.6f) aplasta *= 1f - Mathf.Sin(Mathf.InverseLerp(3.2f, 3.6f, t) * Mathf.PI) * 0.14f;
            // señala la losa con el brazo derecho y chasquea
            float senala = Suave(2.5f, 3.0f, t) * (1f - Suave(3.6f, 4.0f, t));
            p.brazoD.x -= 50f * senala; p.antebrazoD.x += 10f * senala; p.cabeza.x -= 5f * senala;
            if (frase == 1 && t > 3.45f)
            {
                frase = 2;
                Decir(Idioma.T("¡Por ahí se sale! Adiós, amigo de Dobby.", "That way out! Goodbye, Dobby's friend."));
                Anuario.Ambiente.Efectos.Chispas(raizSalida.position + Vector3.up * alto * 0.5f, new Color(1f, 0.9f, 0.6f), 30, 1.2f, 1f, 0.03f);
                Anuario.Ambiente.Efectos.Destello(losaSalida, new Color(1f, 0.9f, 0.7f), 4f, 6f, 0.5f);
                if (sonidoDesaparecer != null) AudioSource.PlayClipAtPoint(sonidoDesaparecer, raizSalida.position, 0.8f);
                alAbrir?.Invoke(); alAbrir = null;
            }
            // 3.8 - 6.6: se vuelve hacia el jugador y se despide balanceándose
            if (t > 3.8f)
            {
                var cam = Camera.main;
                if (cam != null)
                {
                    var hacia = raizSalida.position - cam.transform.position; hacia.y = 0f;
                    if (hacia.sqrMagnitude > 0.01f) raizSalida.rotation = Quaternion.Slerp(raizSalida.rotation, Quaternion.LookRotation(hacia.normalized), Time.deltaTime * 3f);
                }
                float adios = Suave(3.8f, 4.3f, t) * (1f - Suave(6.3f, 6.6f, t));
                giro.z += Mathf.Sin(t * 3.5f) * 3f * adios;
                sube += Mathf.Abs(Mathf.Sin(t * 3.5f)) * 0.03f * adios;
                // dice adiós con la mano: brazo arriba por el lado y el antebrazo va y viene
                // hombro a media altura y el codo doblado hacia arriba: la mano queda junto a la cabeza
                p.brazoD.z += 9f * adios; p.brazoD.x -= 40f * adios;
                p.antebrazoD.x -= 103f * adios;
                p.antebrazoD.z += Mathf.Sin(t * 9f) * 22f * adios;
                p.cabeza.z += Mathf.Sin(t * 3.5f) * 6f * adios; p.cabeza.x -= 6f * adios;
            }
            if (t > 6.6f && t < 7f) aplasta *= 1f - Mathf.Sin(Mathf.InverseLerp(6.6f, 7f, t) * Mathf.PI) * 0.15f;
            if (t >= 7f)
            {
                enSalida = false;
                Chasquido(raizSalida.position + Vector3.up * alto * 0.5f);
                modelo.gameObject.SetActive(false);
                return;
            }
            PosturaSalto(ref p, sube, 0.18f, aplasta);
            Pose(sube, giro, aplasta);
            postura = p;
            if (esq != null) esq.Aplicar(postura);
        }

        /// <summary>Crea el chasquido de dedos: luz, chispas y sonido.</summary>
        private void Chasquido(Vector3 p)
        {
            if (sonidoDesaparecer != null) AudioSource.PlayClipAtPoint(sonidoDesaparecer, p, 1f);
            Anuario.Ambiente.Efectos.Destello(p, new Color(1f, 0.9f, 0.7f), 4f, 5f, 0.3f);
            Anuario.Ambiente.Efectos.Chispas(p, new Color(1f, 0.88f, 0.6f), 40, 1.6f, 1f, 0.03f);
        }

        /// <summary>No está quieto: respira, cambia el peso de pie, mira al jugador cuando se acerca y de vez en cuando
        /// da un tirón de las cadenas (se inclina hacia delante, las cadenas se tensan y suenan).</summary>
        private void Animar(float t)
        {
            var cam = Camera.main;
            float objetivo = 0f;
            if (cam != null)
            {
                var d = transform.InverseTransformPoint(cam.transform.position); d.y = 0;
                if (d.magnitude < 6f && d.z < 0f) objetivo = Mathf.Clamp(Mathf.Atan2(-d.x, -d.z) * Mathf.Rad2Deg, -35f, 35f);   // el frente mira a -Z
            }
            giroMirada = Mathf.MoveTowards(giroMirada, objetivo, 60f * Time.deltaTime);
            if (tTiron < 0f && Time.time > proximoTiron && Progreso.CadenasElfo > 0) { tTiron = 0f; if (sonidoRomper != null) AudioSource.PlayClipAtPoint(sonidoRomper, transform.position, 0.25f); }
            float tiron = 0f;
            if (tTiron >= 0f)
            {
                tTiron += Time.deltaTime;
                tiron = Mathf.Sin(Mathf.Clamp01(tTiron / 1.3f) * Mathf.PI);              // sube y baja en 1,3 s
                if (tTiron > 1.3f) { tTiron = -1f; proximoTiron = Time.time + Random.Range(6f, 11f); }
            }
            float respira = Mathf.Sin(t * 2.1f), peso = Mathf.Sin(t * 0.45f);
            modelo.localScale = new Vector3(escalaModelo.x * (1f + 0.006f * respira), escalaModelo.y * (1f + 0.014f * respira), escalaModelo.z * (1f + 0.01f * respira));
            modelo.localPosition = new Vector3(peso * 0.025f, 0f, -tiron * 0.05f);
            float cuerpo = esq != null ? 0.4f : 1f;   // con esqueleto gira sobre todo la cabeza
            modelo.localRotation = Quaternion.Euler(Mathf.Sin(t * 0.8f) * 1.5f + tiron * 9f * cuerpo, giroMirada * cuerpo + Mathf.Sin(t * 0.37f) * 3f, peso * 2.5f + Mathf.Sin(t * 11f) * 0.3f * (1f - tiron)) * giroModelo;
            tension = Mathf.Max(tiron, 0f);
            // postura: respira con el pecho, mira al jugador con la cabeza, los brazos cuelgan y se mecen; el tirón los echa atrás
            var p = new EsqueletoElfo.Postura();
            p.pecho = new Vector3(respira * 1.5f + tiron * 8f, 0f, peso * 1.5f);
            p.cabeza = new Vector3(-4f + Mathf.Sin(t * 0.6f) * 3f + tiron * 12f, giroMirada * 0.6f + Mathf.Sin(t * 0.3f) * 4f, Mathf.Sin(t * 0.45f) * 3f);
            p.brazoI = new Vector3(Mathf.Sin(t * 0.9f) * 4f + tiron * 28f, 0f, -6f - tiron * 14f + Mathf.Sin(t * 1.1f) * 2f);
            p.brazoD = new Vector3(Mathf.Sin(t * 0.9f + 1f) * 4f + tiron * 28f, 0f, 6f + tiron * 14f - Mathf.Sin(t * 1.1f + 0.5f) * 2f);
            p.antebrazoI = new Vector3(-12f - tiron * 15f + Mathf.Sin(t * 0.7f) * 3f, 0f, 0f);
            p.antebrazoD = new Vector3(-12f - tiron * 15f + Mathf.Sin(t * 0.7f + 2f) * 3f, 0f, 0f);
            p.piernaI = new Vector3(-peso * 3f, 0f, 0f); p.piernaD = new Vector3(peso * 3f, 0f, 0f);
            p.espinillaI = new Vector3(3f + Mathf.Max(0f, peso) * 4f, 0f, 0f); p.espinillaD = new Vector3(3f + Mathf.Max(0f, -peso) * 4f, 0f, 0f);
            postura = p;
        }

        private float tension;

        /// <summary>Muñecas y tobillos sacados de la malla: lo más a los lados a media altura (manos) y lo más bajo de cada pie.</summary>
        private void DetectarGrilletes()
        {
            var mf = modelo != null ? modelo.GetComponentInChildren<MeshFilter>() : null;
            for (int i = 0; i < 4; i++) grilleteModelo[i] = modelo != null ? modelo.InverseTransformPoint(transform.TransformPoint(grilletes[i] * alto / 0.9f)) : grilletes[i];
            if (mf == null || mf.sharedMesh == null || !mf.sharedMesh.isReadable) return;
            var v = mf.sharedMesh.vertices;
            Vector3 manoI = Vector3.zero, manoD = Vector3.zero, pieI = Vector3.zero, pieD = Vector3.zero; float xi = 0f, xd = 0f; int ni = 0, nd = 0;
            var loc = new Vector3[v.Length];
            for (int k = 0; k < v.Length; k++) loc[k] = transform.InverseTransformPoint(mf.transform.TransformPoint(v[k]));
            foreach (var p in loc)
            {
                if (p.y > alto * 0.3f && p.y < alto * 0.55f) { if (p.x < xi) { xi = p.x; manoI = p; } if (p.x > xd) { xd = p.x; manoD = p; } }
            }
            float bajo = float.MaxValue; foreach (var p in loc) bajo = Mathf.Min(bajo, p.y);
            foreach (var p in loc)
                if (p.y < bajo + alto * 0.07f) { if (p.x < 0f) { pieI += p; ni++; } else { pieD += p; nd++; } }
            if (ni > 0) pieI /= ni; if (nd > 0) pieD /= nd;
            // la muñeca está un poco por encima de la punta de la mano; el tobillo, por encima de la planta
            Vector3[] w = { manoI + new Vector3(0.015f, alto * 0.06f, 0f), manoD + new Vector3(-0.015f, alto * 0.06f, 0f), pieI + Vector3.up * alto * 0.06f, pieD + Vector3.up * alto * 0.06f };
            for (int i = 0; i < 4; i++) grilleteModelo[i] = modelo.InverseTransformPoint(transform.TransformPoint(w[i]));
        }

        /// <summary>Cada eslabón entre la argolla del muro y el grillete (que se mueve con el cuerpo); con el tirón se tensan.</summary>
        private void ColocarCadenas()
        {
            float t = Time.time;
            for (int i = 0; i < 4; i++)
            {
                var lista = cadenas[i]; if (lista.Count == 0) continue;
                var a = argollaMundo[i];
                var b = huesoGrillete[i] != null ? huesoGrillete[i].TransformPoint(offGrillete[i])
                      : modelo != null ? modelo.TransformPoint(grilleteModelo[i]) : transform.TransformPoint(grilletes[i]);
                float largo = Vector3.Distance(a, b);
                float comba = largo * Mathf.Lerp(0.12f + 0.015f * Mathf.Sin(t * 1.7f + i), 0.02f, tension);
                int n = lista.Count - 1;
                for (int k = 0; k <= n; k++)
                {
                    float u = (float)k / n, u2 = Mathf.Min(1f, u + 1f / n);
                    var p = Vector3.Lerp(a, b, u) + Vector3.down * Mathf.Sin(u * Mathf.PI) * comba;
                    var q = Vector3.Lerp(a, b, u2) + Vector3.down * Mathf.Sin(u2 * Mathf.PI) * comba;
                    if (k == n) q = p + (b - a).normalized * 0.01f;
                    lista[k].SetPositionAndRotation(p, Pieza(p, q, k));
                }
            }
        }

        /// <summary>Hace desaparecer al elfo.</summary>
        private void Desaparecer()
        {
            Chasquido(transform.position + Vector3.up * alto * 0.6f);
            Ocultar();
            Progreso.LiberarElfo();   // ya puede abrir la salida de las criptas
            Progreso.Avisar(Idioma.T("Dobby desaparece con un chasquido. Te esperará en las criptas", "Dobby vanishes with a snap. He will wait for you in the crypts"));
        }

        // ------------------------------------------------------------------ cadenas
        /// <summary>Giro de la pieza que va de p a q: su +Y apunta a q y cada pieza gira 90° respecto a la anterior.</summary>
        private static Quaternion Pieza(Vector3 p, Vector3 q, int k)
        {
            var d = q - p;
            return Quaternion.FromToRotation(Vector3.up, d.sqrMagnitude < 1e-8f ? Vector3.up : d) * Quaternion.Euler(0f, k % 2 == 0 ? 0f : 90f, 0f);
        }

        /// <summary>Crea una de las cadenas.</summary>
        private void CrearCadena(int i)
        {
            var a = transform.TransformPoint(argollas[i]); argollaMundo[i] = a;
            if (modeloEslabon == null) { Debug.LogWarning($"{name}: falta el modelo del eslabón"); return; }
            var mf = modeloEslabon.GetComponentInChildren<MeshFilter>();
            float altoMalla = mf != null && mf.sharedMesh != null ? Mathf.Max(0.01f, mf.sharedMesh.bounds.size.y) : 1f;
            escalaEslabon = largoEslabon / altoMalla * 1.08f;   // algo más larga para que las piezas se solapen
            var b = modelo != null ? modelo.TransformPoint(grilleteModelo[i]) : transform.TransformPoint(grilletes[i] * alto / 0.9f);
            float largo = Vector3.Distance(a, b);
            int n = Mathf.Max(4, Mathf.CeilToInt(largo * 1.06f / largoEslabon));   // la comba alarga un poco la cadena
            for (int k = 0; k <= n; k++)
            {
                var e = Instantiate(modeloEslabon, transform).transform;
                e.name = $"Eslabon_{i}_{k}";
                e.localScale = Vector3.one * escalaEslabon;
                cadenas[i].Add(e);
            }
            // argolla del muro: una pieza más gruesa, de pie contra la pared
            var ar = Instantiate(modeloEslabon, transform).transform; ar.name = $"Argolla_{i}";
            ar.position = a + Vector3.down * largoEslabon; ar.rotation = transform.rotation; ar.localScale = Vector3.one * escalaEslabon * 1.6f;
        }

        /// <summary>Rompe una cadena, con animación o sin ella.</summary>
        private void Romper(int i, bool animar)
        {
            rotas[i] = true;
            if (!animar) { foreach (var e in cadenas[i]) Destroy(e.gameObject); cadenas[i].Clear(); return; }
            if (sonidoRomper != null) AudioSource.PlayClipAtPoint(sonidoRomper, transform.position, 1f);
            foreach (var e in cadenas[i])
            {
                e.SetParent(null, true);
                var col = e.gameObject.AddComponent<BoxCollider>(); col.center = new Vector3(0f, 0.48f, 0f); col.size = new Vector3(0.45f, 0.95f, 0.45f);   // en unidades del modelo (va escalado)
                var rb = e.gameObject.AddComponent<Rigidbody>(); rb.mass = 0.05f;
                rb.linearVelocity = Random.insideUnitSphere * 1.5f + Vector3.up; rb.angularVelocity = Random.insideUnitSphere * 10f;
                Destroy(e.gameObject, 5f + Random.value * 2f);
            }
            cadenas[i].Clear();
            var luz = new GameObject("Chispa").AddComponent<Light>();
            luz.transform.position = modelo != null ? modelo.TransformPoint(grilleteModelo[i]) : transform.TransformPoint(grilletes[i]); luz.type = LightType.Point;
            luz.color = new Color(1f, 0.85f, 0.5f); luz.range = 3f; luz.intensity = 4f;
            Destroy(luz.gameObject, 0.3f);
        }
    }
}
