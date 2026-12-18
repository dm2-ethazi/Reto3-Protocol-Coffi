using System;
using System.Collections.Generic;
using Anuario.Interfaz;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;

namespace Anuario.Juego
{
    /// <summary>
    /// Ajustes del juego, como en el menú de opciones de cualquier juego de PC: preajustes de calidad
    /// (Baja, Media, Alta, Ultra) y cada opción suelta (al tocar una, el preajuste pasa a "Personalizada").
    /// Se guardan en PlayerPrefs y se aplican al arrancar. Quien dependa de ellos escucha <see cref="Cambiado"/>.
    ///
    /// En el editor, los cambios que hace al URP Asset, a los renderers y a QualitySettings se deshacen al salir
    /// de Play, para no dejar los assets del proyecto tocados.
    /// </summary>
    public static class AjustesJuego
    {
        /// <summary>Niveles de calidad gráfica.</summary>
        public enum Preajuste { Baja, Media, Alta, Ultra, Personalizada }

        /// <summary>Todos los valores de una vez (se copia para el menú: se edita la copia y se aplica al aceptar).</summary>
        [Serializable]
        public class Valores
        {
            // ---- pantalla
            public int modoPantalla;            // 0 completa, 1 ventana sin bordes, 2 ventana
            public int ancho, alto;             // 0 = la del escritorio
            public bool vsync;
            public int limiteFps = 1;           // índice de LimitesFps
            public float campoVision = 70f;
            public float brillo;                // EV que se suman a la exposición (-1 .. +1)
            public bool mostrarFps;
            // ---- gráficos
            public Preajuste preajuste = Preajuste.Alta;
            public int escalado;                // índice de Escalados (resolución de render + FSR)
            public int antialias = 2;           // 0 no, 1 FXAA, 2 SMAA
            public int texturas = 2;            // 0 baja, 1 media, 2 alta
            public bool anisotropico = true;
            public int sombras = 3;             // 0 desactivadas, 1 baja, 2 media, 3 alta, 4 ultra
            public bool oclusion = true;        // SSAO
            public bool decals = true;          // grietas de los muros
            public int efectos = 2;             // partículas: 0 bajo, 1 medio, 2 alto
            public int detalle = 2;             // distancia de detalle: 0 baja, 1 media, 2 alta, 3 ultra
            public bool bloom = true;
            // ---- controles
            public float sensibilidad = 1f;     // multiplica la del controlador
            public bool invertirY;
            // ---- sonido
            public float volumen = 1f;
            public float musica = 0.6f;
            // ---- accesibilidad
            public bool subtitulos = true;
            public bool fondoSubtitulos = true;
            public int tamTexto = 1;            // 0 pequeño, 1 normal, 2 grande, 3 muy grande
            public int idioma;                  // 0 español, 1 inglés (Interfaz/Idioma)

            /// <summary>Copia independiente de los ajustes.</summary>
            public Valores Copia() => (Valores)MemberwiseClone();
            /// <summary>Indica si todos los valores coinciden.</summary>
            public bool Igual(Valores o) => JsonUtility.ToJson(this) == JsonUtility.ToJson(o);
        }

        public static string[] NombresPreajuste => new[] { Idioma.T("Baja", "Low"), Idioma.T("Media", "Medium"), Idioma.T("Alta", "High"), "Ultra", Idioma.T("Personalizada", "Custom") };
        public static (string nombre, float escala)[] Escalados => new[]
            { (Idioma.T("Nativa (100 %)", "Native (100 %)"), 1f), (Idioma.T("FSR Ultra calidad (85 %)", "FSR Ultra quality (85 %)"), 0.85f), (Idioma.T("FSR Calidad (75 %)", "FSR Quality (75 %)"), 0.75f), (Idioma.T("FSR Equilibrado (67 %)", "FSR Balanced (67 %)"), 0.67f), (Idioma.T("FSR Rendimiento (50 %)", "FSR Performance (50 %)"), 0.5f) };
        public static readonly int[] LimitesFps = { 30, 60, 90, 120, 144, 0 };
        // sombras: resolución de las luces de punto y cuántas proyectan sombra a la vez (-1 sin límite)
        private static readonly (int res, int luces, float distancia)[] Sombras = { (256, 0, 15f), (512, 1, 15f), (1024, 1, 25f), (2048, -1, 50f), (4096, -1, 60f) };   // Media = la antigua Clase

        private const string Clave = "Anuario.Ajustes";
        private const string ClaveVieja = "Anuario.Calidad";   // el selector Alta / Clase de antes
        private const string NivelUnity = "Alta";                 // nivel de Project Settings > Quality que se usa al jugar

        private static Valores actual;

        /// <summary>Se lanza cada vez que se aplican ajustes.</summary>
        public static event Action Cambiado;

        /// <summary>Los ajustes en uso. Fuera de Play salen del nivel de calidad del editor (Clase = Media).</summary>
        public static Valores Actual
        {
            get
            {
                if (!Application.isPlaying) return DePreajuste(QualitySettings.names[QualitySettings.GetQualityLevel()] == "Clase" ? Preajuste.Media : Preajuste.Alta);
                if (actual == null) Cargar();
                return actual;
            }
        }

        // ------------------------------------------------------------------ preajustes
        /// <summary>Valores de un preajuste, conservando lo que no es de gráficos (pantalla, controles, sonido).</summary>
        public static Valores DePreajuste(Preajuste p, Valores base_ = null)
        {
            var v = base_ != null ? base_.Copia() : new Valores();
            v.preajuste = p;
            switch (p)
            {
                case Preajuste.Baja:
                    v.escalado = 4; v.antialias = 1; v.texturas = 0; v.anisotropico = false; v.sombras = 1;
                    v.oclusion = false; v.decals = false; v.efectos = 0; v.detalle = 0; v.bloom = true; break;
                case Preajuste.Media:   // la antigua calidad "Clase": PCs del aula sin gráfica
                    v.escalado = 2; v.antialias = 1; v.texturas = 1; v.anisotropico = true; v.sombras = 2;
                    v.oclusion = false; v.decals = true; v.efectos = 1; v.detalle = 1; v.bloom = true; break;
                case Preajuste.Alta:
                    v.escalado = 0; v.antialias = 2; v.texturas = 2; v.anisotropico = true; v.sombras = 3;
                    v.oclusion = true; v.decals = true; v.efectos = 2; v.detalle = 2; v.bloom = true; break;
                case Preajuste.Ultra:
                    v.escalado = 0; v.antialias = 2; v.texturas = 2; v.anisotropico = true; v.sombras = 4;
                    v.oclusion = true; v.decals = true; v.efectos = 2; v.detalle = 3; v.bloom = true; break;
            }
            return v;
        }

        /// <summary>El preajuste que coincide con los valores de gráficos, o Personalizada.</summary>
        public static Preajuste Detectar(Valores v)
        {
            for (var p = Preajuste.Baja; p <= Preajuste.Ultra; p++)
            {
                var q = DePreajuste(p, v);
                q.preajuste = v.preajuste;
                if (q.Igual(v)) return p;
            }
            return Preajuste.Personalizada;
        }

        // ------------------------------------------------------------------ guardar y cargar
        /// <summary>Carga los ajustes guardados o usa los iniciales.</summary>
        private static void Cargar()
        {
            string json = PlayerPrefs.GetString(Clave, "");
            if (json != "") { actual = JsonUtility.FromJson<Valores>(json); return; }
            // primera vez: si venía del selector viejo en "Clase", se empieza en Media
            actual = DePreajuste(PlayerPrefs.GetString(ClaveVieja, "") == "Clase" ? Preajuste.Media : Preajuste.Alta);
        }

        /// <summary>Carga y aplica los ajustes al arrancar.</summary>
        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.BeforeSceneLoad)]
        private static void AlArrancar()
        {
            actual = null; Cambiado = null;
#if UNITY_EDITOR
            Guardados.Clear(); FeaturesGuardadas.Clear(); nivelInicial = QualitySettings.GetQualityLevel();
            UnityEditor.EditorApplication.playModeStateChanged -= AlSalirDePlay;
            UnityEditor.EditorApplication.playModeStateChanged += AlSalirDePlay;
#endif
            Aplicar(Actual, guardar: false);
        }

        // ------------------------------------------------------------------ aplicar
        /// <summary>Aplica los valores, los guarda (si guardar) y avisa a quien escuche.</summary>
        public static void Aplicar(Valores v, bool guardar = true)
        {
            actual = v.Copia();
            AplicarGraficos(actual);   // primero: cambiar de nivel de calidad deshace el vsync
            AplicarPantalla(actual);
            AudioListener.volume = Mathf.Clamp01(actual.volumen);
            if (guardar) { PlayerPrefs.SetString(Clave, JsonUtility.ToJson(actual)); PlayerPrefs.Save(); }
            Cambiado?.Invoke();
        }

        /// <summary>Cambia solo el preajuste de gráficos (F1 y la medición de rendimiento).</summary>
        public static void AplicarPreajuste(Preajuste p, bool guardar = true) => Aplicar(DePreajuste(p, Actual), guardar);

        /// <summary>Aplica resolución, modo de ventana y sincronización.</summary>
        private static void AplicarPantalla(Valores v)
        {
#if !UNITY_EDITOR
            var modo = v.modoPantalla == 0 ? FullScreenMode.ExclusiveFullScreen : v.modoPantalla == 1 ? FullScreenMode.FullScreenWindow : FullScreenMode.Windowed;
            int w = v.ancho > 0 ? v.ancho : Screen.currentResolution.width, h = v.alto > 0 ? v.alto : Screen.currentResolution.height;
            if (Screen.width != w || Screen.height != h || Screen.fullScreenMode != modo) Screen.SetResolution(w, h, modo);
#endif
            Recordar();
            QualitySettings.vSyncCount = v.vsync ? 1 : 0;
            int limite = LimitesFps[Mathf.Clamp(v.limiteFps, 0, LimitesFps.Length - 1)];
            Application.targetFrameRate = v.vsync || limite <= 0 ? -1 : limite;
        }

        /// <summary>Aplica la calidad gráfica.</summary>
        private static void AplicarGraficos(Valores v)
        {
            int nivel = Array.IndexOf(QualitySettings.names, NivelUnity);
            if (nivel >= 0 && QualitySettings.GetQualityLevel() != nivel) QualitySettings.SetQualityLevel(nivel, true);
            Recordar();

            QualitySettings.globalTextureMipmapLimit = 2 - Mathf.Clamp(v.texturas, 0, 2);
            QualitySettings.anisotropicFiltering = v.anisotropico ? AnisotropicFiltering.ForceEnable : AnisotropicFiltering.Disable;
            QualitySettings.lodBias = new[] { 0.7f, 1.2f, 2f, 3f }[Mathf.Clamp(v.detalle, 0, 3)];

            if (GraphicsSettings.currentRenderPipeline is UniversalRenderPipelineAsset urp)
            {
                float escala = Escalados[Mathf.Clamp(v.escalado, 0, Escalados.Length - 1)].escala;
                urp.renderScale = escala;
                urp.upscalingFilter = escala < 0.999f ? UpscalingFilterSelection.FSR : UpscalingFilterSelection.Auto;
                urp.fsrOverrideSharpness = true; urp.fsrSharpness = 0.92f;
                var s = Sombras[Mathf.Clamp(v.sombras, 0, Sombras.Length - 1)];
                urp.additionalLightsShadowmapResolution = s.res;
                urp.mainLightShadowmapResolution = Mathf.Min(s.res, 2048);
                urp.shadowDistance = s.distancia;
                ActivarFeature(urp, "ScreenSpaceAmbientOcclusion", v.oclusion);
                ActivarFeature(urp, "DecalRendererFeature", v.decals);
            }
            AplicarCamara(Camera.main, v);
        }

        /// <summary>Campo de visión y antialiasing de la cámara (también la llama el menú al crear la cámara).</summary>
        public static void AplicarCamara(Camera cam, Valores v)
        {
            if (cam == null) return;
            cam.fieldOfView = Mathf.Clamp(v.campoVision, 55f, 100f);
            var datos = cam.GetUniversalAdditionalCameraData();
            datos.antialiasing = v.antialias == 2 ? AntialiasingMode.SubpixelMorphologicalAntiAliasing
                               : v.antialias == 1 ? AntialiasingMode.FastApproximateAntialiasing : AntialiasingMode.None;
            datos.antialiasingQuality = AntialiasingQuality.High;
        }

        /// <summary>Multiplica el tamaño de letra de subtítulos, avisos, objetivo y atril.</summary>
        public static float EscalaTexto => new[] { 0.85f, 1f, 1.25f, 1.5f }[Mathf.Clamp(Actual.tamTexto, 0, 3)];

        /// <summary>Luces de punto con sombra a la vez según la calidad de sombras (-1 sin límite).</summary>
        public static int LucesConSombra => Sombras[Mathf.Clamp(Actual.sombras, 0, Sombras.Length - 1)].luces;

        /// <summary>Factor de las partículas (fuego, polvo): 0,4 / 0,7 / 1.</summary>
        public static float FactorEfectos => new[] { 0.4f, 0.7f, 1f }[Mathf.Clamp(Actual.efectos, 0, 2)];

        /// <summary>Factor de las distancias de detalle (escombros): 0,45 / 0,6 / 1 / 1,4.</summary>
        public static float FactorDetalle => new[] { 0.45f, 0.6f, 1f, 1.4f }[Mathf.Clamp(Actual.detalle, 0, 3)];

        /// <summary>Activa o desactiva un efecto del motor gráfico.</summary>
        private static void ActivarFeature(UniversalRenderPipelineAsset urp, string tipo, bool activa)
        {
            foreach (var rd in urp.rendererDataList)
            {
                if (rd == null) continue;
                foreach (var f in rd.rendererFeatures)
                {
                    if (f == null || f.GetType().Name != tipo) continue;
#if UNITY_EDITOR
                    if (!FeaturesGuardadas.ContainsKey(f)) FeaturesGuardadas[f] = f.isActive;
#endif
                    f.SetActive(activa);
                }
            }
        }

        // ------------------------------------------------------------------ deshacer en el editor
#if UNITY_EDITOR
        /// <summary>Valores del proyecto que se recuperan al dejar de jugar.</summary>
        private class Estado
        {
            public int mip, lod; public float lodBias; public AnisotropicFiltering aniso; public int vsync;
            public UniversalRenderPipelineAsset urp; public float escala, nitidez, distancia; public UpscalingFilterSelection filtro;
            public bool sobreNitidez; public int resPrincipal, resAdicional;
        }
        private static readonly Dictionary<int, Estado> Guardados = new();
        private static readonly Dictionary<ScriptableRendererFeature, bool> FeaturesGuardadas = new();
        private static int nivelInicial;

        /// <summary>Apunta cómo estaba el nivel de calidad actual (y su URP Asset) antes de tocarlo.</summary>
        private static void Recordar()
        {
            int n = QualitySettings.GetQualityLevel();
            if (Guardados.ContainsKey(n)) return;
            var e = new Estado
            {
                mip = QualitySettings.globalTextureMipmapLimit, lodBias = QualitySettings.lodBias,
                aniso = QualitySettings.anisotropicFiltering, vsync = QualitySettings.vSyncCount,
                urp = GraphicsSettings.currentRenderPipeline as UniversalRenderPipelineAsset
            };
            if (e.urp != null)
            {
                e.escala = e.urp.renderScale; e.filtro = e.urp.upscalingFilter; e.sobreNitidez = e.urp.fsrOverrideSharpness;
                e.nitidez = e.urp.fsrSharpness; e.distancia = e.urp.shadowDistance;
                e.resPrincipal = e.urp.mainLightShadowmapResolution; e.resAdicional = e.urp.additionalLightsShadowmapResolution;
            }
            Guardados[n] = e;
        }

        /// <summary>Recupera los valores del proyecto al salir del modo de juego.</summary>
        private static void AlSalirDePlay(UnityEditor.PlayModeStateChange cambio)
        {
            if (cambio != UnityEditor.PlayModeStateChange.ExitingPlayMode) return;
            foreach (var (n, e) in Guardados)
            {
                QualitySettings.SetQualityLevel(n, false);
                QualitySettings.globalTextureMipmapLimit = e.mip; QualitySettings.lodBias = e.lodBias;
                QualitySettings.anisotropicFiltering = e.aniso; QualitySettings.vSyncCount = e.vsync;
                if (e.urp == null) continue;
                e.urp.renderScale = e.escala; e.urp.upscalingFilter = e.filtro; e.urp.fsrOverrideSharpness = e.sobreNitidez;
                e.urp.fsrSharpness = e.nitidez; e.urp.shadowDistance = e.distancia;
                e.urp.mainLightShadowmapResolution = e.resPrincipal; e.urp.additionalLightsShadowmapResolution = e.resAdicional;
            }
            foreach (var (f, activa) in FeaturesGuardadas) if (f != null) f.SetActive(activa);
            QualitySettings.SetQualityLevel(nivelInicial, false);
            Guardados.Clear(); FeaturesGuardadas.Clear();
        }
#else
        /// <summary>Fuera del editor no hay nada que recordar.</summary>
        private static void Recordar() { }
#endif
    }
}
