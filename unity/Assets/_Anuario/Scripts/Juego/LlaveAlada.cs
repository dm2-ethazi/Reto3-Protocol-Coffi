using System.Collections.Generic;
using Anuario.Interaccion;
using Anuario.Interfaz;
using Anuario.Magia;
using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>
    /// Llave con alas de la sala de su casa (el objeto se llama Llave_&lt;Casa&gt;_&lt;n&gt;). Cuando se consiguen todas las de una
    /// casa se abre la jaula de su emblema (<see cref="Progreso.LlaveDerribada"/>). Cada ala tiene su prueba (<see cref="Prueba"/>):
    ///  - Gryffindor: revolotean y huyen; se derriban con el Rayo.
    ///  - Hufflepuff: duermen posadas sobre los muebles de la sala; hay que encontrarlas y cogerlas con E.
    ///  - Ravenclaw: son invisibles salvo durante la visión de la bola de cristal; vuelan despacio y se atraen con Abrir (o E).
    ///  - Slytherin: solo se ven con Lumos; con la luz encima un rato caen deslumbradas y se cogen con E antes de que despierten.
    ///  - Vuela de un punto a otro de su zona (la caja de la sala), con aleteo, balanceo e inclinación en los giros.
    ///  - Si el jugador se acerca, huye al punto de la zona más lejano a él.
    ///  - Si la apuntan, a veces da un quiebro hacia un lado (no siempre: tiene que poder acertarse).
    ///  - Algunas empiezan escondidas: dentro de un cofre (al abrirlo se queda dentro, brillando, y el jugador la
    ///    coge con E; antes salía volando y a veces se quedaba atascada en el cofre) o junto al sello del sarcófago
    ///    (sale volando al romperlo); las de Ravenclaw solo se ven con Lumos cerca.
    /// Las alas se separan de la malla al arrancar (triángulos a los lados del eje) para poder batirlas.
    /// </summary>
    public class LlaveAlada : MonoBehaviour
    {
        [Header("Zona de vuelo (mundo); vacía = la sonda de reflejos de la sala en la que está")]
        [Tooltip("Centro de la zona de vuelo, en coordenadas de mundo. Cero: se calcula a partir de la sala")]
        [SerializeField] private Vector3 centroZona;
        [Tooltip("Tamaño de la caja de vuelo, en metros (x, y, z)")]
        [SerializeField] private Vector3 tamZona = new Vector3(8f, 3f, 8f);
        [Tooltip("Altura de vuelo sobre el suelo (mín, máx)")]
        [SerializeField] private Vector2 alturaVuelo = new Vector2(1.3f, 4.2f);
        [Header("Vuelo")]
        [Tooltip("Velocidad de vuelo normal, en m/s")]
        [SerializeField] private float velocidad = 1.8f;
        [Tooltip("Velocidad al huir del jugador, en m/s")]
        [SerializeField] private float velocidadHuida = 4.2f;
        [Tooltip("Distancia del jugador a la que echa a huir, en metros")]
        [SerializeField] private float distanciaHuida = 4.5f;
        [Tooltip("Aceleración para alcanzar la velocidad deseada, en m/s²")]
        [SerializeField] private float aceleracion = 4f;
        [Tooltip("Probabilidad de esquivar cuando la apuntan (cada vez que se le puede volver a ocurrir)")]
        [SerializeField, Range(0f, 1f)] private float esquiva = 0.45f;
        [Header("Alas")]
        [Tooltip("Desde qué fracción de la media anchura (eje X local de la malla) los triángulos son ala")]
        [SerializeField, Range(0.1f, 0.9f)] private float alaDesde = 0.22f;   // la llave de TRELLIS: el ojo ocupa el 20 % central
        [Tooltip("Frecuencia base del aleteo (más: bate las alas más deprisa)")]
        [SerializeField] private float aleteo = 9f;
        [Tooltip("Ángulo máximo de batida de las alas, en grados")]
        [SerializeField] private float anguloAleteo = 38f;
        [Header("Sonido")]
        [Tooltip("Sonido del aleteo")]
        [SerializeField] private AudioClip sonidoAleteo;
        [Tooltip("Sonido al caer derribada")]
        [SerializeField] private AudioClip sonidoCaida;

        /// <summary>Las llaves en vuelo (para la ayuda a apuntar del Rayo).</summary>
        public static readonly List<LlaveAlada> Activas = new List<LlaveAlada>();

        /// <summary>Las llaves que aún no se han conseguido (para el mapa de la galería y la bola de cristal).</summary>
        public static readonly List<LlaveAlada> Todas = new List<LlaveAlada>();

        /// <summary>Prueba que hay que superar para alcanzar la llave.</summary>
        public enum Prueba { Rayo, Buscar, Vision, Lumos }
        /// <summary>Momento en que está la llave.</summary>
        private enum Estado { Escondida, EnCofre, Volando, Cayendo, Volviendo, Caida, Posada, Aturdida }
        private Prueba prueba;
        private float luzEncima;           // Slytherin: segundos con Lumos encima
        private static float ultimoAvisoRayo;
        private Color colorBrillo; private float rangoBrillo = 2.2f; private bool enVision;
        private JaulaEmblema jaula;       // la jaula de su casa: la rondan y, derribadas, vuelan a abrir uno de sus candados
        private Estado estado = Estado.Volando;
        private Casa casa;
        private Vector3 vel, destino, quiebro;
        private float hastaQuiebro, proximoQuiebro, fase, tCaida;
        private Transform alaI, alaD, modelo;
        private Renderer[] renders;
        private SphereCollider esfera;
        private Light brillo;
        private AudioSource audioAlas;
        private Cofre cofre; private Sello sello; private bool soloLumos;
        private float visibilidad = 1f;

        public Vector3 Velocidad => estado == Estado.Volando ? vel : Vector3.zero;
        public bool Derribable => estado == Estado.Volando && visibilidad > 0.5f && prueba == Prueba.Rayo;
        public Casa CasaLlave => casa;
        /// <summary>Aún no conseguida (escondida, posada, volando o aturdida).</summary>
        public bool Pendiente => estado == Estado.Escondida || estado == Estado.EnCofre || estado == Estado.Volando || estado == Estado.Posada || estado == Estado.Aturdida;
        /// <summary>Se puede coger ahora con E (o atraer con Abrir).</summary>
        public bool Cogible => estado == Estado.EnCofre || estado == Estado.Posada || estado == Estado.Aturdida
                               || (prueba == Prueba.Vision && estado == Estado.Volando && visibilidad > 0.5f);

        /// <summary>Configura el estado inicial al entrar en la escena.</summary>
        private void Start()
        {
            if (!Progreso.TryCasa(name, out casa)) { enabled = false; return; }
            if (Progreso.JaulaAbierta(casa)) { gameObject.SetActive(false); return; }   // ya se ganó esa jaula
            if (Progreso.LlaveYaCaida(name)) { Progreso.ContarLlaveGuardada(casa); gameObject.SetActive(false); return; }   // derribada en la partida guardada
            Progreso.RegistrarLlave(casa);
            if (centroZona == Vector3.zero) ZonaDeLaSala();
            if (transform.childCount == 0) ModeloProvisional();
            fase = Random.value * 10f;
            modelo = transform.childCount > 0 ? transform.GetChild(0) : transform;
            SepararAlas();
            renders = GetComponentsInChildren<Renderer>();
            foreach (var c in GetComponentsInChildren<Collider>()) Destroy(c);
            esfera = gameObject.AddComponent<SphereCollider>();
            esfera.radius = 0.3f / Mathf.Max(transform.lossyScale.x, 0.01f);   // generosa: el rayo tiene que poder darle
            brillo = new GameObject("Brillo").AddComponent<Light>();
            brillo.transform.SetParent(transform, false);
            brillo.type = LightType.Point; brillo.range = rangoBrillo; brillo.intensity = 0.8f; brillo.shadows = LightShadows.None;
            prueba = casa == Casa.Gryffindor ? Prueba.Rayo : casa == Casa.Hufflepuff ? Prueba.Buscar : casa == Casa.Ravenclaw ? Prueba.Vision : Prueba.Lumos;
            colorBrillo = prueba == Prueba.Lumos ? new Color(0.45f, 0.9f, 0.55f) : prueba == Prueba.Vision ? new Color(0.55f, 0.7f, 1f) : new Color(1f, 0.78f, 0.42f);
            brillo.color = colorBrillo;
            if (sonidoAleteo != null)
            {
                audioAlas = gameObject.AddComponent<AudioSource>();
                audioAlas.clip = sonidoAleteo; audioAlas.loop = true; audioAlas.spatialBlend = 1f; audioAlas.volume = 0.35f;
                audioAlas.minDistance = 1f; audioAlas.maxDistance = 9f; audioAlas.Play();
            }
            soloLumos = prueba == Prueba.Lumos;
            if (prueba == Prueba.Vision) { velocidad = 0.7f; esquiva = 0f; }   // con la visión se dejan atrapar: vuelan despacio y no huyen
            cofre = Cercano<Cofre>(1.2f); sello = Cercano<Sello>(2.5f);
            foreach (var j in FindObjectsByType<JaulaEmblema>(FindObjectsSortMode.None))
                if (Progreso.TryCasa(j.name, out var cj) && cj == casa) jaula = j;
            if (cofre != null || sello != null) estado = Estado.Escondida;
            Mostrar(estado == Estado.Escondida || prueba == Prueba.Vision || prueba == Prueba.Lumos ? 0f : 1f);
            if (prueba == Prueba.Vision || prueba == Prueba.Lumos) visibilidad = 0f;
            NuevoDestino(false);
            Activas.Add(this); Todas.Add(this);
            if (prueba == Prueba.Vision) gameObject.AddComponent<LlaveEnCofre>().Iniciar(this, casa);   // atrapable con E o con Abrir
            if (estado != Estado.Escondida && prueba == Prueba.Buscar) Posarse();
        }

        /// <summary>Se detiene y deja de escuchar eventos.</summary>
        private void OnDisable() { Activas.Remove(this); Todas.Remove(this); }

        private T Cercano<T>(float radio) where T : Component
        {
            T mejor = null; float d = radio;
            foreach (var x in FindObjectsByType<T>(FindObjectsSortMode.None))
            {
                float dx = Vector3.Distance(x.transform.position, transform.position);
                if (dx < d) { d = dx; mejor = x; }
            }
            return mejor;
        }

        /// <summary>La caja de la sonda de reflejos que la contiene (cada sala tiene la suya), de suelo + 1,3 m a suelo + 4,2 m.</summary>
        private void ZonaDeLaSala()
        {
            ReflectionProbe mejor = null; float vol = float.MaxValue;
            foreach (var s in FindObjectsByType<ReflectionProbe>(FindObjectsSortMode.None))
            {
                var b = new Bounds(s.transform.position + s.center, s.size);
                float v = s.size.x * s.size.y * s.size.z;
                if (b.Contains(transform.position) && v < vol) { vol = v; mejor = s; }
            }
            float suelo = Physics.Raycast(transform.position + Vector3.up * 0.5f, Vector3.down, out var h, 20f, ~0, QueryTriggerInteraction.Ignore) ? h.point.y : transform.position.y - 2f;
            var c = mejor != null ? mejor.transform.position + mejor.center : transform.position;
            var t = mejor != null ? mejor.size : new Vector3(8f, 4f, 8f);
            // sin pasar del techo de la sala (la caja de la sonda llega hasta la bóveda)
            float alto = mejor != null ? Mathf.Min(alturaVuelo.y, c.y + t.y * 0.5f - 0.7f - suelo) : alturaVuelo.y;
            alto = Mathf.Max(alto, alturaVuelo.x + 0.8f);
            centroZona = new Vector3(c.x, suelo + (alturaVuelo.x + alto) * 0.5f, c.z);
            tamZona = new Vector3(Mathf.Max(2f, t.x - 2.5f), alto - alturaVuelo.x, Mathf.Max(2f, t.z - 2.5f));
        }

        /// <summary>Llave hecha con primitivas (hasta que esté el modelo de TRELLIS): caña, ojo, dientes y dos alas.</summary>
        private void ModeloProvisional()
        {
            var raiz = new GameObject("Modelo").transform; raiz.SetParent(transform, false);
            var oro = new Color(0.75f, 0.58f, 0.25f);
            Transform Pieza(PrimitiveType tipo, Transform padre, Vector3 pos, Vector3 esc, Color col)
            {
                var g = GameObject.CreatePrimitive(tipo); Destroy(g.GetComponent<Collider>());
                g.transform.SetParent(padre, false); g.transform.localPosition = pos; g.transform.localScale = esc;
                var r = g.GetComponent<Renderer>(); r.material.color = col; return g.transform;
            }
            Pieza(PrimitiveType.Cylinder, raiz, new Vector3(0, 0, 0.02f), new Vector3(0.025f, 0.11f, 0.025f), oro).localRotation = Quaternion.Euler(90, 0, 0);
            Pieza(PrimitiveType.Sphere, raiz, new Vector3(0, 0, -0.11f), new Vector3(0.09f, 0.09f, 0.03f), oro);
            Pieza(PrimitiveType.Cube, raiz, new Vector3(0, -0.025f, 0.11f), new Vector3(0.015f, 0.05f, 0.035f), oro);
            var blanco = new Color(0.85f, 0.85f, 0.8f);
            foreach (var lado in new[] { -1f, 1f })
            {
                var ala = new GameObject(lado < 0 ? "Ala_I" : "Ala_D").transform; ala.SetParent(raiz, false); ala.localPosition = new Vector3(lado * 0.02f, 0.01f, -0.06f);
                Pieza(PrimitiveType.Sphere, ala, new Vector3(lado * 0.08f, 0.02f, 0), new Vector3(0.16f, 0.012f, 0.07f), blanco).localRotation = Quaternion.Euler(0, lado * 15f, 0);
                if (lado < 0) alaI = ala; else alaD = ala;
            }
        }

        // ------------------------------------------------------------------ alas
        /// <summary>Parte la malla en cuerpo y dos alas (por el lado de cada triángulo respecto al eje) para batirlas.</summary>
        private void SepararAlas()
        {
            if (alaI != null) return;   // el modelo provisional ya trae sus alas
            var mf = modelo.GetComponentInChildren<MeshFilter>();
            if (mf == null || mf.sharedMesh == null || !mf.sharedMesh.isReadable) return;
            var m = mf.sharedMesh; var v = m.vertices; var tris = m.triangles;
            float media = Mathf.Max(Mathf.Abs(m.bounds.min.x - m.bounds.center.x), Mathf.Abs(m.bounds.max.x - m.bounds.center.x));
            float cx = m.bounds.center.x, corte = media * alaDesde;
            var partes = new[] { new List<int>(), new List<int>(), new List<int>() };   // cuerpo, izquierda, derecha
            for (int i = 0; i < tris.Length; i += 3)
            {
                float x = (v[tris[i]].x + v[tris[i + 1]].x + v[tris[i + 2]].x) / 3f - cx;
                var p = x < -corte ? partes[1] : x > corte ? partes[2] : partes[0];
                p.Add(tris[i]); p.Add(tris[i + 1]); p.Add(tris[i + 2]);
            }
            if (partes[1].Count == 0 || partes[2].Count == 0) return;
            var mr = mf.GetComponent<MeshRenderer>();
            Transform Hacer(List<int> idx, string nombre, float lado)
            {
                var copia = Instantiate(m); copia.name = m.name + "_" + nombre;
                copia.SetTriangles(idx, 0); copia.subMeshCount = 1; copia.SetTriangles(idx, 0);
                // pivote de cada ala en la raíz (x = ±corte): así gira por donde se une a la llave
                var go = new GameObject(nombre); go.transform.SetParent(mf.transform, false);
                go.transform.localPosition = new Vector3(cx + lado * corte, m.bounds.center.y, m.bounds.center.z);
                var hijo = new GameObject("Malla"); hijo.transform.SetParent(go.transform, false);
                hijo.transform.localPosition = -go.transform.localPosition;
                hijo.AddComponent<MeshFilter>().sharedMesh = copia;
                hijo.AddComponent<MeshRenderer>().sharedMaterials = mr.sharedMaterials;
                return go.transform;
            }
            alaI = Hacer(partes[1], "Ala_I", -1f); alaD = Hacer(partes[2], "Ala_D", 1f);
            var cuerpo = Instantiate(m); cuerpo.SetTriangles(partes[0], 0); mf.sharedMesh = cuerpo;
        }

        // ------------------------------------------------------------------ vuelo
        /// <summary>Un punto donde ir: en un anillo alrededor de su jaula (la guardan), sin salir de la sala.</summary>
        private Vector3 PuntoZona()
        {
            var t = tamZona * 0.5f - new Vector3(0.6f, 0.4f, 0.6f);
            if (jaula != null)
            {
                float a = Random.value * Mathf.PI * 2f, r = Random.Range(1.8f, 4.8f);
                var j = jaula.transform.position;
                var p = new Vector3(j.x + Mathf.Cos(a) * r, centroZona.y + Random.Range(-t.y, t.y), j.z + Mathf.Sin(a) * r);
                return new Vector3(Mathf.Clamp(p.x, centroZona.x - t.x, centroZona.x + t.x), p.y, Mathf.Clamp(p.z, centroZona.z - t.z, centroZona.z + t.z));
            }
            return centroZona + new Vector3(Random.Range(-t.x, t.x), Random.Range(-t.y, t.y), Random.Range(-t.z, t.z));
        }

        /// <summary>Elige el siguiente punto de vuelo.</summary>
        private void NuevoDestino(bool huyendo)
        {
            if (!huyendo) { destino = PuntoZona(); return; }
            var jugador = Camera.main != null ? Camera.main.transform.position : transform.position;
            float mejor = -1f;
            for (int i = 0; i < 8; i++)
            {
                var p = PuntoZona(); float d = (p - jugador).sqrMagnitude;
                if (d > mejor && !Physics.Linecast(transform.position, p, ~0, QueryTriggerInteraction.Ignore)) { mejor = d; destino = p; }
            }
            if (mejor < 0f) destino = PuntoZona();
        }

        /// <summary>Actualiza el estado en cada fotograma.</summary>
        private void Update()
        {
            switch (estado)
            {
                case Estado.Escondida:
                    if (cofre != null && cofre.Abierto) { EnElCofre(); return; }
                    if (sello != null && sello.Roto)
                    {
                        estado = Estado.Volando; vel = Vector3.up * 2.5f; NuevoDestino(true);
                        Progreso.Avisar(prueba == Prueba.Lumos ? Idioma.T($"¡Una llave de {casa} sale volando hacia la oscuridad! Búscala con Lumos", $"A {casa} key flies off into the darkness! Look for it with Lumos")
                                                               : Idioma.T($"¡Una llave de {casa} sale volando!", $"A {casa} key flies away!"));
                    }
                    return;
                case Estado.EnCofre: Reposar(); return;
                case Estado.Posada: Dormir(); return;
                case Estado.Aturdida: Aturdida(); return;
                case Estado.Volando: Volar(); break;
                case Estado.Cayendo: Caer(); break;
                case Estado.Volviendo: Volver(); break;
            }
        }

        /// <summary>Mueve la llave hacia su destino.</summary>
        private void Volar()
        {
            float dt = Time.deltaTime;
            var cam = Camera.main;
            Vector3 ojo = cam != null ? cam.transform.position : transform.position + Vector3.one * 100f;
            float dJug = Vector3.Distance(ojo, transform.position);
            bool huye = dJug < distanciaHuida && prueba != Prueba.Vision;
            if (huye && (destino - ojo).magnitude < distanciaHuida * 1.2f) NuevoDestino(true);
            if ((destino - transform.position).magnitude < 0.5f) NuevoDestino(huye);
            // obstáculo delante (columnas, muros): busca otro sitio
            if (vel.sqrMagnitude > 0.01f && Physics.SphereCast(transform.position, 0.2f, vel.normalized, out _, 0.8f, ~0, QueryTriggerInteraction.Ignore))
                NuevoDestino(huye);

            // quiebro si la apuntan
            if (cam != null && Time.time > proximoQuiebro && dJug < 18f &&
                Vector3.Angle(cam.transform.forward, transform.position - ojo) < 4f)
            {
                proximoQuiebro = Time.time + 2.2f;
                if (Random.value < esquiva)
                {
                    var lado = Vector3.Cross(cam.transform.forward, Vector3.up).normalized * (Random.value < 0.5f ? -1f : 1f);
                    quiebro = (lado + Vector3.up * Random.Range(-0.3f, 0.6f)).normalized * 5.5f; hastaQuiebro = Time.time + 0.35f;
                }
            }
            float v = huye ? velocidadHuida : velocidad;
            var deseada = (destino - transform.position).normalized * v;
            if (Time.time < hastaQuiebro) deseada = quiebro;
            vel = Vector3.MoveTowards(vel, deseada, aceleracion * (Time.time < hastaQuiebro ? 4f : 1f) * dt);
            // un poco de ondulación para que no vuele en línea recta
            var onda = new Vector3(Mathf.PerlinNoise(fase, Time.time * 0.7f) - 0.5f, Mathf.Sin(Time.time * 2.3f + fase) * 0.4f, Mathf.PerlinNoise(Time.time * 0.7f, fase) - 0.5f);
            var p = transform.position + (vel + onda * 0.8f) * dt;
            // no sale de la zona
            var min = centroZona - tamZona * 0.5f; var max = centroZona + tamZona * 0.5f;
            transform.position = new Vector3(Mathf.Clamp(p.x, min.x, max.x), Mathf.Clamp(p.y, min.y, max.y), Mathf.Clamp(p.z, min.z, max.z));

            // mira hacia donde va, inclinada en los giros
            var plano = new Vector3(vel.x, 0f, vel.z);
            if (plano.sqrMagnitude > 0.01f)
            {
                float giro = Vector3.SignedAngle(transform.forward, plano, Vector3.up);
                var obj = Quaternion.LookRotation(plano) * Quaternion.Euler(-vel.y * 6f, 0f, Mathf.Clamp(-giro, -40f, 40f));
                transform.rotation = Quaternion.Slerp(transform.rotation, obj, 4f * dt);
            }
            float vRel = vel.magnitude / velocidad;
            Batir(aleteo * (0.8f + 0.5f * vRel));

            if (soloLumos)
            {
                bool ve = Hechizos.LumosActivo && Vector3.Distance(Hechizos.PosicionVarita, transform.position) < 9f;
                visibilidad = Mathf.MoveTowards(visibilidad, ve ? 1f : 0f, dt * 3f);
                Mostrar(visibilidad);
                // con la luz de Lumos encima (apuntándola de cerca) se deslumbra y cae
                bool encima = ve && cam != null && dJug < 7f && Vector3.Angle(cam.transform.forward, transform.position - ojo) < 14f;
                luzEncima = encima ? luzEncima + dt : Mathf.Max(0f, luzEncima - dt * 0.5f);
                if (luzEncima > 1.1f) Aturdir();
            }
            else if (prueba == Prueba.Vision)
            {
                visibilidad = Mathf.MoveTowards(visibilidad, Progreso.Vision ? 1f : 0f, dt * 1.5f);
                Mostrar(visibilidad);
            }
        }

        /// <summary>Bate las alas a la frecuencia indicada.</summary>
        private void Batir(float frecuencia)
        {
            if (alaI == null) return;
            float a = Mathf.Sin(Time.time * frecuencia * Mathf.PI * 2f / 3f + fase) * anguloAleteo;
            alaI.localRotation = Quaternion.Euler(0f, 0f, -a);
            alaD.localRotation = Quaternion.Euler(0f, 0f, a);
        }

        /// <summary>Muestra la llave con el avance indicado, de 0 a 1.</summary>
        private void Mostrar(float k)
        {
            bool ver = k > 0.02f;
            foreach (var r in renders) if (r != null) r.enabled = ver;
            if (esfera != null) esfera.enabled = ver;
            if (brillo != null && !enVision) brillo.intensity = 0.8f * k;
            if (audioAlas != null) audioAlas.volume = 0.35f * k;
        }

        // ------------------------------------------------------------------ llave dentro del cofre
        private Vector3 posCofre;

        /// <summary>Al abrir su cofre: aparece tumbada dentro, con las alas plegadas y brillando, para cogerla con E.</summary>
        private void EnElCofre()
        {
            estado = Estado.EnCofre;
            var caja = new Bounds(cofre.transform.position, Vector3.zero); bool hay = false;
            foreach (var r in cofre.GetComponentsInChildren<Renderer>())
            {
                if (r.transform.name == "Tapa" || r.transform.IsChildOf(transform)) continue;
                if (!hay) { caja = r.bounds; hay = true; } else caja.Encapsulate(r.bounds);
            }
            posCofre = hay ? new Vector3(caja.center.x, caja.min.y + caja.size.y * 0.75f, caja.center.z) : transform.position;
            transform.position = posCofre;
            transform.rotation = Quaternion.Euler(0f, cofre.transform.eulerAngles.y + 90f, 0f);
            if (alaI != null) { alaI.localRotation = Quaternion.Euler(0, 0, 70f); alaD.localRotation = Quaternion.Euler(0, 0, -70f); }
            if (audioAlas != null) audioAlas.Stop();
            Mostrar(1f);
            if (brillo != null) brillo.intensity = 1f;
            if (GetComponent<LlaveEnCofre>() == null) gameObject.AddComponent<LlaveEnCofre>().Iniciar(this, casa);
            Progreso.Avisar(Idioma.T($"Dentro del cofre hay una llave de {casa}: cógela", $"There is a {casa} key inside the chest: take it"));
        }

        /// <summary>Quieta dentro del cofre, flotando un poco. Si el cofre se cierra, vuelve a esconderse.</summary>
        private void Reposar()
        {
            if (cofre != null && !cofre.Abierto) { estado = Estado.Escondida; Mostrar(0f); return; }
            transform.position = posCofre + Vector3.up * (Mathf.Sin(Time.time * 2f + fase) * 0.03f);
            if (brillo != null && !enVision) brillo.intensity = 0.8f + 0.25f * Mathf.Sin(Time.time * 3f);
        }

        /// <summary>El jugador la coge (E): vuela a abrir su candado, o cuenta ya si su casa no tiene jaula.</summary>
        public void Recoger()
        {
            if (!Cogible) return;
            Activas.Remove(this); Todas.Remove(this);
            var it = GetComponent<LlaveEnCofre>(); if (it != null) Destroy(it);
            var rb0 = GetComponent<Rigidbody>(); if (rb0 != null) Destroy(rb0);
            if (audioAlas != null) audioAlas.Stop();
            Anuario.Ambiente.Efectos.Chispas(transform.position, colorBrillo, 18, 0.8f, 0.8f, 0.03f);
            if (sonidoCaida != null) AudioSource.PlayClipAtPoint(sonidoCaida, transform.position, 0.6f);
            esfera.enabled = false;
            Progreso.Avisar(Idioma.T($"Has cogido una llave de {casa}", $"You took a {casa} key"));
            if (jaula != null) { estado = Estado.Volviendo; candado = jaula.ReservarCandado(); }
            else { estado = Estado.Caida; Progreso.LlaveDerribada(casa, name); Destroy(gameObject); }
        }

        // ------------------------------------------------------------------ Hufflepuff: dormida sobre un mueble
        /// <summary>Se posa a dormir en algún mueble de la sala (encima de algo, entre 0,35 y 2,2 m del suelo, lejos de las otras).</summary>
        private void Posarse()
        {
            estado = Estado.Posada;
            Activas.Remove(this);
            posCofre = BuscarPercha();
            transform.position = posCofre;
            transform.rotation = Quaternion.Euler(0f, Random.value * 360f, 0f);
            if (alaI != null) { alaI.localRotation = Quaternion.Euler(0, 0, 70f); alaD.localRotation = Quaternion.Euler(0, 0, -70f); }
            if (audioAlas != null) audioAlas.Stop();
            Mostrar(1f);
            if (GetComponent<LlaveEnCofre>() == null) gameObject.AddComponent<LlaveEnCofre>().Iniciar(this, casa);
        }

        /// <summary>Busca un lugar libre donde posarse.</summary>
        private Vector3 BuscarPercha()
        {
            var min = centroZona - tamZona * 0.5f; var max = centroZona + tamZona * 0.5f;
            float suelo = min.y - alturaVuelo.x;
            Vector3 mejor = transform.position; float puntos = float.MinValue;
            for (int i = 0; i < 60; i++)
            {
                var p = new Vector3(Random.Range(min.x, max.x), max.y + 0.4f, Random.Range(min.z, max.z));
                if (!Physics.Raycast(p, Vector3.down, out var h, tamZona.y + 6f, ~0, QueryTriggerInteraction.Ignore)) continue;
                if (h.normal.y < 0.7f || h.collider.GetComponentInParent<LlaveAlada>() != null) continue;
                float alto = h.point.y - suelo;
                float pts = alto > 0.35f && alto < 2.2f ? 2f + Random.value : alto <= 0.35f && alto > -0.3f ? Random.value : -5f;
                foreach (var o in Todas)
                    if (o != this && o.estado == Estado.Posada && (o.posCofre - h.point).sqrMagnitude < 9f) pts -= 2f;
                if (pts > puntos) { puntos = pts; mejor = h.point + Vector3.up * 0.05f; }
            }
            return mejor;
        }

        /// <summary>Duerme: brilla muy poco (hay que buscarla) y de vez en cuando se le estremecen las alas.</summary>
        private void Dormir()
        {
            float t = Time.time + fase;
            transform.position = posCofre + Vector3.up * (0.01f * Mathf.Sin(t * 1.3f));
            if (alaI != null)
            {
                float a = 70f - (Mathf.Repeat(t, 6f) < 0.4f ? Mathf.Sin(Mathf.Repeat(t, 6f) / 0.4f * Mathf.PI * 3f) * 20f : 0f);
                alaI.localRotation = Quaternion.Euler(0, 0, a); alaD.localRotation = Quaternion.Euler(0, 0, -a);
            }
            if (brillo != null && !enVision) brillo.intensity = 0.25f + 0.1f * Mathf.Sin(t * 1.3f);
        }

        // ------------------------------------------------------------------ Slytherin: deslumbrada con Lumos
        /// <summary>Deja caer la llave deslumbrada y permite cogerla.</summary>
        private void Aturdir()
        {
            estado = Estado.Aturdida; tCaida = 0f; luzEncima = 0f;
            Activas.Remove(this);
            if (audioAlas != null) audioAlas.Stop();
            if (sonidoCaida != null) AudioSource.PlayClipAtPoint(sonidoCaida, transform.position, 0.8f);
            Mostrar(1f);
            esfera.radius *= 0.5f;
            var rb = gameObject.AddComponent<Rigidbody>();
            rb.mass = 0.2f; rb.linearVelocity = Vector3.up * 0.5f; rb.angularVelocity = Random.onUnitSphere * 6f;
            rb.collisionDetectionMode = CollisionDetectionMode.ContinuousDynamic;
            if (GetComponent<LlaveEnCofre>() == null) gameObject.AddComponent<LlaveEnCofre>().Iniciar(this, casa);
            Progreso.Avisar(Idioma.T($"¡La llave de {casa} cae deslumbrada! Cógela con E antes de que despierte", $"The {casa} key drops dazzled! Grab it with E before it wakes"));
        }

        /// <summary>Actualiza la llave mientras está aturdida.</summary>
        private void Aturdida()
        {
            tCaida += Time.deltaTime;
            if (alaI != null) { alaI.localRotation = Quaternion.Slerp(alaI.localRotation, Quaternion.Euler(0, 0, 70f), Time.deltaTime * 3f); alaD.localRotation = Quaternion.Slerp(alaD.localRotation, Quaternion.Euler(0, 0, -70f), Time.deltaTime * 3f); }
            if (brillo != null && !enVision) brillo.intensity = 0.5f + 0.2f * Mathf.Sin(Time.time * 5f);
            if (tCaida < 15f) return;
            // se despierta y vuelve a huir
            var rb = GetComponent<Rigidbody>(); if (rb != null) Destroy(rb);
            var it = GetComponent<LlaveEnCofre>(); if (it != null) Destroy(it);
            estado = Estado.Volando; vel = Vector3.up * 2.5f; NuevoDestino(true);
            transform.rotation = Quaternion.identity; esfera.radius *= 2f;
            if (!Activas.Contains(this)) Activas.Add(this);
            if (audioAlas != null) audioAlas.Play();
            Progreso.Avisar(Idioma.T($"La llave de {casa} se ha despertado y vuelve a esconderse", $"The {casa} key has woken up and hides again"));
        }

        // ------------------------------------------------------------------ visión de la bola
        /// <summary>Durante la visión de la bola, las llaves que faltan brillan en azul (también dentro de los cofres).</summary>
        private void LateUpdate()
        {
            if (brillo == null) return;
            bool v = Progreso.Vision && Pendiente;
            if (v)
            {
                brillo.color = new Color(0.45f, 0.65f, 1f);
                brillo.range = 3.5f;
                brillo.intensity = 1.2f + 0.5f * Mathf.Sin(Time.time * 3f + fase);
            }
            else if (enVision)
            {
                brillo.color = colorBrillo; brillo.range = rangoBrillo;
                brillo.intensity = estado == Estado.Escondida ? 0f : estado == Estado.Volando ? 0.8f * visibilidad : 0.8f;
            }
            enVision = v;
        }

        // ------------------------------------------------------------------ derribo
        /// <summary>La golpea el Rayo: cae dando vueltas, se apaga y cuenta para su jaula.</summary>
        public void Derribar()
        {
            if (prueba != Prueba.Rayo && estado == Estado.Volando && visibilidad > 0.5f && Time.time - ultimoAvisoRayo > 3f)
            {
                ultimoAvisoRayo = Time.time;
                Progreso.Avisar(prueba == Prueba.Vision ? Idioma.T($"El Rayo atraviesa la llave de {casa}: atráela con el hechizo Abrir", $"The Bolt passes through the {casa} key: pull it in with the Unlock spell")
                                                       : Idioma.T($"El Rayo no hace nada a las llaves de {casa}: deslúmbralas con Lumos", $"The Bolt does nothing to the {casa} keys: dazzle them with Lumos"));
            }
            if (!Derribable) return;
            estado = Estado.Cayendo; tCaida = 0f;
            Activas.Remove(this); Todas.Remove(this);
            if (audioAlas != null) audioAlas.Stop();
            if (sonidoCaida != null) AudioSource.PlayClipAtPoint(sonidoCaida, transform.position, 0.9f);
            esfera.radius *= 0.5f;
            var rb = gameObject.AddComponent<Rigidbody>();
            rb.mass = 0.2f; rb.linearVelocity = vel * 0.5f + Vector3.up * 1.2f; rb.angularVelocity = Random.onUnitSphere * 9f;
            rb.collisionDetectionMode = CollisionDetectionMode.ContinuousDynamic;
            if (jaula == null) Progreso.LlaveDerribada(casa, name);   // sin jaula cuenta ya; con jaula, al llegar a su candado
        }

        /// <summary>Hace caer la llave.</summary>
        private void Caer()
        {
            tCaida += Time.deltaTime;
            if (alaI != null) { alaI.localRotation = Quaternion.Slerp(alaI.localRotation, Quaternion.Euler(0, 0, 70f), Time.deltaTime * 3f); alaD.localRotation = Quaternion.Slerp(alaD.localRotation, Quaternion.Euler(0, 0, -70f), Time.deltaTime * 3f); }
            if (brillo != null) brillo.intensity = Mathf.MoveTowards(brillo.intensity, 0f, Time.deltaTime);
            // aturdida en el suelo; luego se levanta brillando y vuela sola a abrir un candado de su jaula
            if (tCaida > 2.2f && estado == Estado.Cayendo)
            {
                var rb = GetComponent<Rigidbody>(); if (rb != null) Destroy(rb);
                esfera.enabled = false;
                if (jaula != null) { estado = Estado.Volviendo; candado = jaula.ReservarCandado(); }
                else { estado = Estado.Caida; Destroy(gameObject, 4f); }
            }
        }

        private Transform candado;

        /// <summary>Vuela recta y deprisa hasta su candado, gira dentro como en una cerradura y lo abre.</summary>
        private void Volver()
        {
            float dt = Time.deltaTime;
            var meta = candado != null ? candado.position : jaula.transform.position + Vector3.up * 0.3f;
            if (brillo != null) brillo.intensity = Mathf.MoveTowards(brillo.intensity, 1.2f, dt * 3f);
            var d = meta - transform.position;
            if (d.magnitude > 0.06f)
            {
                transform.position += d.normalized * Mathf.Min(d.magnitude, 3.5f * dt);
                transform.rotation = Quaternion.Slerp(transform.rotation, Quaternion.LookRotation(d.normalized), 8f * dt);
                Batir(aleteo * 1.4f);
                return;
            }
            estado = Estado.Caida;
            if (sonidoCaida != null) AudioSource.PlayClipAtPoint(sonidoCaida, meta, 0.7f);
            jaula.AbrirCandado(candado);
            Progreso.LlaveDerribada(casa, name);
            Destroy(gameObject);
        }

        /// <summary>Dibuja una guía al seleccionarlo en el editor.</summary>
        private void OnDrawGizmosSelected()
        {
            Gizmos.color = new Color(1f, 0.8f, 0.3f, 0.4f);
            Gizmos.DrawWireCube(centroZona == Vector3.zero ? transform.position : centroZona, tamZona);
        }
    }

    /// <summary>Una llave que se puede coger con E (dentro del cofre, dormida, deslumbrada) o, la de Ravenclaw durante la
    /// visión, atraer con el hechizo Abrir (<see cref="LlaveAlada.Recoger"/>).</summary>
    public class LlaveEnCofre : Interactuable
    {
        private LlaveAlada llave; private Casa casa;
        /// <summary>Asocia la llave caída con su casa.</summary>
        public void Iniciar(LlaveAlada l, Casa c) { llave = l; casa = c; }
        public override string Aviso => Idioma.T($"E - Coger la llave de {casa}", $"E - Take the {casa} key");
        public override bool Disponible => llave != null && llave.Cogible;
        public override void Interactuar(InteraccionJugador jugador) { if (llave != null) llave.Recoger(); }
    }
}
