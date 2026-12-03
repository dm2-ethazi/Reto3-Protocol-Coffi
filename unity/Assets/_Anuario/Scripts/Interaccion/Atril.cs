using UnityEngine;
using UnityEngine.InputSystem;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Atril con el libro del anuario. Con E la cámara se acerca al libro y se abre en pantalla
    /// el índice (portada y una página por casa, datos en un IndiceAnuario). A/D o flechas pasan
    /// página; E o Esc cierran.
    /// </summary>
    public class Atril : InteractuableConFoco
    {
        [SerializeField] private IndiceAnuario indice;
        [Tooltip("Altura del libro sobre la base del atril, en metros")]
        [SerializeField] private float alturaLibro = 1.15f;
        [SerializeField] private float distanciaFoco = 0.9f;

        private int pagina;            // 0 = portada, 1.. = casas
        private float aparicion;       // 0..1 para el fundido del libro en pantalla
        private float giroPagina;      // animación al pasar página
        private GUIStyle titulo, cuerpo, pie;
        private Texture2D papel;


        private Vector3 Libro => transform.position + Vector3.up * alturaLibro * Escala;
        protected override Vector3 PuntoFoco => Libro;
        // el lector se pone en el lado del atril desde el que llega el jugador (no siempre el -Z del prefab: hay atriles
        // girados) y un poco por encima, mirando el libro inclinado
        private float lado = 1f;
        protected override Vector3 PosicionCamara => Libro - transform.forward * lado * distanciaFoco * Escala + Vector3.up * 0.55f * Escala;

        private void Awake()
        {
            CrearVolumen(new Vector3(0f, 0.7f, 0f), new Vector3(1f, 1.4f, 1f));
            Anuario.Juego.DatosAnuario.UsarLocalSiFalta(indice);   // la API, cuando esté, pone su fuente antes
        }

        // portada + una página por casa + las páginas sueltas (coleccionables de los cofres)
        private int TotalPaginasLibro => (indice != null ? indice.casas.Count : 0) + 1 + Anuario.Juego.Progreso.TotalPaginas;

        protected override void AlEmpezar()
        {
            pagina = 0;
            var cam = Camera.main;
            if (cam != null) lado = Vector3.Dot(cam.transform.position - Libro, -transform.forward) >= 0f ? 1f : -1f;
            Anuario.Juego.Progreso.ColocarEnAtril();
        }
        public override string Aviso
        {
            get
            {
                foreach (var c in Anuario.Juego.Progreso.Orden)
                    if (Anuario.Juego.Progreso.EnMano(c)) return "E - Colocar el emblema en el anuario";
                return "E - Leer el anuario";
            }
        }
        protected override void AlAvanzar(float k) => aparicion = k;

        protected override void Update()
        {
            base.Update();
            if (!Mirando || indice == null) return;
            int paginas = TotalPaginasLibro;
            var t = Keyboard.current;
            var nav = Anuario.Jugador.Entrada.Navegar();   // cruceta o stick del mando, flechas
            if ((t != null && t.dKey.wasPressedThisFrame) || nav.x > 0) Pasar(+1, paginas);
            if ((t != null && t.aKey.wasPressedThisFrame) || nav.x < 0) Pasar(-1, paginas);
            giroPagina = Mathf.MoveTowards(giroPagina, 0f, Time.deltaTime * 4f);
        }

        private void Pasar(int d, int paginas)
        {
            int nueva = Mathf.Clamp(pagina + d, 0, paginas - 1);
            if (nueva != pagina) { pagina = nueva; giroPagina = 1f; }
        }

        private void Estilos()
        {
            if (titulo != null) return;
            int h = Screen.height;
            titulo = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.UpperCenter, fontSize = Mathf.RoundToInt(h * 0.042f), fontStyle = FontStyle.Bold, wordWrap = true };
            cuerpo = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.UpperLeft, fontSize = Mathf.RoundToInt(h * 0.024f), wordWrap = true, richText = true };
            pie = new GUIStyle(GUI.skin.label) { alignment = TextAnchor.LowerCenter, fontSize = Mathf.RoundToInt(h * 0.018f), richText = true, wordWrap = true };
            titulo.normal.textColor = new Color(0.25f, 0.13f, 0.06f);
            cuerpo.normal.textColor = new Color(0.18f, 0.11f, 0.06f);
            pie.normal.textColor = new Color(0.35f, 0.25f, 0.15f);
            // papel envejecido procedural (sin texturas extra)
            papel = new Texture2D(64, 64) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < 64; y++)
                for (int x = 0; x < 64; x++)
                {
                    float bx = Mathf.Abs(x - 31.5f) / 32f, by = Mathf.Abs(y - 31.5f) / 32f;
                    float borde = Mathf.Clamp01(Mathf.Max(bx, by) * 1.3f - 0.55f);
                    float n = Mathf.PerlinNoise(x * 0.15f, y * 0.15f) * 0.12f;
                    papel.SetPixel(x, y, Color.Lerp(new Color(0.86f, 0.78f, 0.6f), new Color(0.55f, 0.42f, 0.25f), borde + n));
                }
            papel.Apply();
        }

        private void OnGUI()
        {
            if (!Abierto || aparicion <= 0.01f || indice == null) return;
            Estilos();
            float w = Screen.width, h = Screen.height;
            float pw = Mathf.Min(w * 0.38f, h * 0.62f), ph = h * 0.78f;
            var izq = new Rect(w / 2 - pw, h * 0.1f, pw, ph);
            var der = new Rect(w / 2, h * 0.1f, pw, ph);
            var col = GUI.color;
            GUI.color = new Color(1, 1, 1, aparicion);
            GUI.DrawTexture(izq, papel); GUI.DrawTexture(der, papel);
            GUI.color = new Color(0.2f, 0.12f, 0.05f, 0.6f * aparicion);
            GUI.DrawTexture(new Rect(w / 2 - 2, h * 0.1f, 4, ph), Texture2D.whiteTexture);   // lomo
            GUI.color = new Color(1, 1, 1, aparicion * (1f - giroPagina * 0.8f));

            float m = pw * 0.1f;
            var ai = new Rect(izq.x + m, izq.y + m, izq.width - 2 * m, izq.height - 2 * m);
            var ad = new Rect(der.x + m, der.y + m, der.width - 2 * m, der.height - 2 * m);
            if (pagina == 0)
            {
                GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.25f, ai.width, ai.height * 0.3f), indice.titulo, titulo);
                GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.5f, ai.width, ai.height * 0.3f), indice.subtitulo, cuerpo);
                string lista = "<b>Índice</b>\n\n";
                for (int i = 0; i < indice.casas.Count; i++) lista += $"{i + 1}.  {indice.casas[i].nombre}  ·  {indice.casas[i].ala}\n";
                GUI.Label(ad, lista, cuerpo);
            }
            else if (pagina > indice.casas.Count)
            {
                PaginaSuelta(pagina - indice.casas.Count - 1, ai, ad);
            }
            else
            {
                var c = indice.casas[pagina - 1];
                if (Anuario.Juego.Progreso.TryCasa(c.nombre, out var casa) && !Anuario.Juego.Progreso.Colocado(casa))
                {
                    GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.3f, ai.width, ai.height * 0.4f), c.nombre, titulo);
                    GUI.Label(ad, $"<i>La página está en blanco.</i>\n\nFalta el emblema de {c.nombre}: búscalo en su ala y tráelo al atril.", cuerpo);
                    GUI.color = new Color(1, 1, 1, aparicion);
                    GUI.Label(new Rect(izq.x, izq.yMax - h * 0.05f, pw * 2, h * 0.04f),
                        $"Página {pagina + 1} de {TotalPaginasLibro}   ·   A / D pasar página   ·   E / Esc cerrar", pie);
                    GUI.color = col;
                    return;
                }
                var tc = titulo.normal.textColor;
                titulo.normal.textColor = Color.Lerp(c.color, new Color(0.2f, 0.1f, 0.05f), 0.45f);
                GUI.Label(new Rect(ai.x, ai.y, ai.width, ai.height * 0.25f), c.nombre, titulo);
                titulo.normal.textColor = tc;
                GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.22f, ai.width, ai.height * 0.6f), $"<i>«{c.lema}»</i>\n\nSus retratos están en {c.ala}.", cuerpo);
                string lista = "<b>Retratos</b>\n\n";
                foreach (var r in c.retratos) lista += "·  " + r + "\n";
                GUI.Label(ad, lista, cuerpo);
            }
            GUI.color = new Color(1, 1, 1, aparicion);
            GUI.Label(new Rect(izq.x, izq.yMax - h * 0.05f, pw * 2, h * 0.04f),
                $"Página {pagina + 1} de {TotalPaginasLibro}   ·   A / D pasar página   ·   E / Esc cerrar", pie);
            GUI.color = col;
        }

        /// <summary>Una página suelta: si se ha encontrado, las fotos y nombres de los alumnos que lleva; si no, dónde buscarla.</summary>
        private void PaginaSuelta(int n, Rect ai, Rect ad)
        {
            int total = Anuario.Juego.Progreso.TotalPaginas;
            GUI.Label(new Rect(ai.x, ai.y, ai.width, ai.height * 0.2f), $"Página suelta {n + 1}", titulo);
            if (!Anuario.Juego.Progreso.PaginaEncontrada(n))
            {
                GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.25f, ai.width, ai.height * 0.6f),
                    $"<i>Arrancada.</i>\n\nLas páginas sueltas están guardadas en los cofres de la mazmorra.\n\nEncontradas: {Anuario.Juego.Progreso.NumPaginas} de {total}.", cuerpo);
                return;
            }
            var alumnos = Anuario.Juego.DatosAnuario.DePagina(n, total);
            GUI.Label(new Rect(ai.x, ai.y + ai.height * 0.22f, ai.width, ai.height * 0.6f),
                $"<i>Recuperada.</i>\n\n{alumnos.Count} alumnos de la promoción.\n\nEncontradas: {Anuario.Juego.Progreso.NumPaginas} de {total}.", cuerpo);
            // fotos en rejilla de 2 columnas, con el nombre y la casa debajo
            int cols = 2; float fw = (ad.width - 12f) / cols, fh = fw * 1.15f;
            for (int i = 0; i < alumnos.Count; i++)
            {
                var a = alumnos[i]; var r = new Rect(ad.x + (i % cols) * (fw + 12f), ad.y + (i / cols) * (fh + 34f), fw, fh);
                if (r.yMax > ad.yMax) break;
                var c = GUI.color;
                GUI.color = new Color(0.25f, 0.18f, 0.1f, c.a); GUI.DrawTexture(r, Texture2D.whiteTexture);
                GUI.color = c;
                var foto = new Rect(r.x + 4, r.y + 4, r.width - 8, r.height - 8);
                if (a.foto != null) GUI.DrawTexture(foto, a.foto, ScaleMode.ScaleAndCrop);
                else GUI.Label(foto, "<i>sin foto</i>", pie);
                GUI.Label(new Rect(r.x, r.yMax + 2, r.width, 30f), $"<b>{a.nombre}</b>  ·  {a.casa}", pie);
            }
        }

    }
}
