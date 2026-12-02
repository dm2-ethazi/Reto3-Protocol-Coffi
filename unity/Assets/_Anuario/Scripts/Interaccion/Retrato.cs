using UnityEngine;

namespace Anuario.Interaccion
{
    /// <summary>
    /// Retrato tapado por una cortina de terciopelo de dos paños (hijo "Cortina", <see cref="Anuario.Ambiente.CortinaTerciopelo"/>;
    /// si no la hay, el "Velo" viejo de un solo paño). Con E la cortina se recoge a los lados,
    /// un foco ilumina el cuadro y la cámara se acerca a "Punto_Retrato". Con E o Esc se vuelve:
    /// la cámara regresa al jugador y la cortina se cierra.
    /// El prefab mira hacia -Z (el muro está en z = 0 y la sala delante).
    /// </summary>
    public class Retrato : InteractuableConFoco
    {
        [SerializeField] private Transform velo;
        [SerializeField] private Transform punto;
        [Tooltip("Foto o cuadro de este retrato. Vacío: se ve el óleo de relleno")]
        [SerializeField] private Texture imagen;
        [Tooltip("Distancia de la cámara al cuadro, en metros")]
        [SerializeField] private float distanciaFoco = 1.25f;
        [Tooltip("Media anchura de la cortina en su espacio local")]
        [SerializeField] private float medioAncho = 0.72f;
        [Tooltip("Parte de la cortina que queda recogida en el lateral")]
        [SerializeField] private float recogida = 0.13f;
        [SerializeField] private Color colorLuz = new Color(1f, 0.82f, 0.6f);
        [SerializeField] private float intensidadLuz = 3.5f;

        private Vector3 veloEscala, veloPos;
        private Anuario.Ambiente.CortinaTerciopelo cortina;
        private Light luz;

        public override string Aviso => "E - Ver retrato";

        /// <summary>Hacia dónde mira el cuadro (hacia la sala).</summary>
        private Vector3 Salida => -transform.forward;
        protected override Vector3 PuntoFoco => punto.position;
        protected override Vector3 PosicionCamara => punto.position + Salida * distanciaFoco * Escala;

        private void Awake()
        {
            if (velo == null) velo = transform.Find("Velo");
            if (punto == null) punto = transform.Find("Punto_Retrato");
            if (punto == null) punto = transform;
            if (velo != null) { veloEscala = velo.localScale; veloPos = velo.localPosition; }
            cortina = GetComponentInChildren<Anuario.Ambiente.CortinaTerciopelo>(true);
            if (cortina != null) velo = null;   // la barra (Velo) se queda quieta: lo que se mueve es la tela
            if (imagen != null) PonerImagen(imagen);

            CrearVolumen(new Vector3(0f, 0f, -0.25f), new Vector3(1.9f, 1.9f, 0.5f));

            // foco que ilumina el cuadro mientras se mira; apagado el resto del tiempo
            var go = new GameObject("Luz_Retrato");
            go.transform.SetParent(transform, false);
            go.transform.position = punto.position + Salida * 1.4f * Escala + Vector3.up * 0.9f * Escala;
            go.transform.rotation = Quaternion.LookRotation(punto.position - go.transform.position);
            luz = go.AddComponent<Light>();
            luz.type = LightType.Spot;
            luz.color = colorLuz;
            luz.range = 4f * Escala;
            luz.spotAngle = 55f;
            luz.innerSpotAngle = 30f;
            luz.shadows = LightShadows.None;
            luz.intensity = 0f;
            luz.enabled = false;
        }

        /// <summary>Cambia la imagen del lienzo (hijo "Lienzo") sin tocar el material compartido.</summary>
        public void PonerImagen(Texture tex)
        {
            imagen = tex;
            var lienzo = transform.Find("Lienzo");
            var r = lienzo != null ? lienzo.GetComponentInChildren<Renderer>() : null;
            if (r == null) return;
            var bloque = new MaterialPropertyBlock();
            r.GetPropertyBlock(bloque);
            bloque.SetTexture("_BaseMap", tex);
            r.SetPropertyBlock(bloque);
        }

        protected override void AlEmpezar() => luz.enabled = true;
        protected override void AlTerminar() => luz.enabled = false;

        protected override void AlAvanzar(float k)
        {
            if (cortina != null) cortina.Apertura = k;
            if (velo != null)
            {
                // se recoge hacia el lado izquierdo con una leve ondulación, como una tela al correrse
                float s = Mathf.Lerp(1f, recogida, k);
                float onda = Mathf.Sin(k * Mathf.PI) * 0.04f;
                velo.localScale = new Vector3(veloEscala.x * s, veloEscala.y * (1f - onda * 0.5f), veloEscala.z * (1f + onda * 6f));
                velo.localPosition = veloPos + new Vector3(-medioAncho * (1f - s) * veloEscala.x, 0f, 0f);
            }
            luz.intensity = intensidadLuz * k;
        }
    }
}
