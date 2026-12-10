namespace Anuario.Juego
{
    /// <summary>
    /// Lo que cuentan las páginas sueltas del anuario (una en cada cofre). Se leen en el atril: un trozo de la historia
    /// de la mazmorra y una pista útil para la partida.
    /// </summary>
    public static class Recuerdos
    {
        public struct Recuerdo { public string titulo, texto, pista; }

        private static readonly Recuerdo[] lista =
        {
            new Recuerdo {
                titulo = "La noche del derrumbe",
                texto = "La última promoción se reunió en la mazmorra para firmar el anuario. Alguien pronunció mal un hechizo de " +
                        "protección y la bóveda se vino abajo. Los alumnos escaparon; el libro quedó en el atril, pero sus páginas " +
                        "se esparcieron por los cofres. La última, la de las firmas, quedó en el cofre de las criptas.",
                pista = "Los montones de cascotes se rompen con el Rayo: a veces esconden cofres." },
            new Recuerdo {
                titulo = "Lo que saben los retratos",
                texto = "Los cuadros vieron caer la bóveda y no han vuelto a hablar con nadie. Quien corre su cortina se gana su " +
                        "confianza: desde entonces la dejan abierta y cuentan lo que saben.",
                pista = "Cada retrato conoce la prueba de su ala. Escúchalos antes de empezarla." },
            new Recuerdo {
                titulo = "Dobby, el elfo de la sala común",
                texto = "Dobby servía a la última promoción. Cuando se hundió la bóveda, cuatro cadenas lo ataron al muro, una por " +
                        "casa, y solo los emblemas devueltos al anuario pueden romperlas. Dicen que conoce el camino de salida.",
                pista = "Con las cuatro cadenas rotas, ve a verle: un elfo libre siempre devuelve el favor." },
            new Recuerdo {
                titulo = "La bola de la torre",
                texto = "Los alumnos de Ravenclaw usaban la bola de cristal para encontrar lo que perdían. Lo escondido brilla en " +
                        "azul mientras dura la visión, y las llaves invisibles de su ala se dejan ver.",
                pista = "Mira la bola antes de buscar: en el mapa de la galería también aparecen las llaves." },
            new Recuerdo {
                titulo = "Las llaves aladas",
                texto = "Cada casa encerró su emblema en una jaula y soltó sus llaves con alas. Cada una se esconde a su manera: las " +
                        "de Gryffindor plantan cara, las de Hufflepuff se duermen, las de Ravenclaw se vuelven invisibles y las de " +
                        "Slytherin huyen de la luz.",
                pista = "Las llaves de Slytherin caen deslumbradas si las sigues un momento con Lumos." },
        };

        public static int Cuantos => lista.Length;
        public static Recuerdo De(int pagina) => lista[((pagina % lista.Length) + lista.Length) % lista.Length];
    }
}
