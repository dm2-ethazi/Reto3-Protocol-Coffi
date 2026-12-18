using System;

namespace Anuario.Api
{
    /// <summary>
    /// Lo que la ficha de Unity necesita de GET /api/v1/characters/{slug}. Solo los campos que se usan: JsonUtility
    /// ignora el resto (ubicación, varita, trazas...). Los nombres coinciden con el JSON de la API, por eso van en minúscula.
    /// </summary>
    [Serializable]
    public class Personaje
    {
        public string slug;
        public string nombre;
        public string casa;
        public string rol;
        public string descripcion;
        public string especie;
        public string patronus;
        public string retrato_ref;
        public string[] alias;
    }

    /// <summary>Cuerpo de los errores de la API: {"code": "CHARACTER_NOT_FOUND", "message": "..."}.</summary>
    [Serializable]
    public class ErrorApi
    {
        public string code;
        public string message;
    }
}
