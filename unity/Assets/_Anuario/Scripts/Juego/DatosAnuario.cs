using System.Collections.Generic;
using UnityEngine;

namespace Anuario.Juego
{
    /// <summary>Un alumno de la clase tal como sale en el anuario.</summary>
    public class Alumno
    {
        public string nombre;
        public string casa;
        public string frase;
        public Texture foto;   // null: se dibuja un retrato de relleno
    }

    /// <summary>
    /// De dónde salen los alumnos y sus fotos. Hoy, del asset local (Datos/IndiceAnuario.asset); cuando esté la API del
    /// anuario, basta con escribir otra fuente que implemente esto (pide los datos y las fotos al servidor) y ponerla en
    /// <see cref="DatosAnuario.Fuente"/> al arrancar. El resto del juego (páginas sueltas, atril, retratos) no cambia.
    /// </summary>
    public interface IFuenteAnuario
    {
        /// <summary>Verdadero cuando ya hay datos (la de la API tardará un poco en tenerlos).</summary>
        bool Lista { get; }
        IReadOnlyList<Alumno> Alumnos { get; }
    }

    /// <summary>Fuente local: los nombres de los retratos de cada casa del IndiceAnuario, sin fotos.</summary>
    public class FuenteLocal : IFuenteAnuario
    {
        private readonly List<Alumno> alumnos = new List<Alumno>();
        public bool Lista => true;
        public IReadOnlyList<Alumno> Alumnos => alumnos;

        public FuenteLocal(Anuario.Interaccion.IndiceAnuario indice)
        {
            if (indice == null) return;
            foreach (var c in indice.casas)
                foreach (var r in c.retratos)
                    alumnos.Add(new Alumno { nombre = r, casa = c.nombre, frase = c.lema });
        }
    }

    /// <summary>Acceso único a los datos del anuario. Las páginas sueltas reparten a los alumnos entre ellas.</summary>
    public static class DatosAnuario
    {
        private static IFuenteAnuario fuente;

        /// <summary>La fuente en uso. Para la API: DatosAnuario.Fuente = new FuenteApi(...) antes de abrir la sala.</summary>
        public static IFuenteAnuario Fuente { get => fuente; set => fuente = value; }

        /// <summary>Si nadie ha puesto otra fuente, la local (la llama el atril, que tiene el IndiceAnuario).</summary>
        public static void UsarLocalSiFalta(Anuario.Interaccion.IndiceAnuario indice)
        {
            if (fuente == null) fuente = new FuenteLocal(indice);
        }

        /// <summary>Los alumnos de la página suelta n (de 0 a total-1): la clase repartida a partes iguales.</summary>
        public static List<Alumno> DePagina(int n, int total)
        {
            var lista = new List<Alumno>();
            if (fuente == null || !fuente.Lista || total <= 0) return lista;
            var a = fuente.Alumnos;
            for (int i = 0; i < a.Count; i++) if (i % total == n) lista.Add(a[i]);
            return lista;
        }
    }
}
