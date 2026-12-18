using Anuario.Interfaz;

namespace Anuario.Juego
{
    /// <summary>
    /// Lo que cuentan las páginas sueltas del anuario (una en cada cofre). Se leen en el atril: un trozo de la historia
    /// de la mazmorra y una pista útil para la partida.
    /// </summary>
    public static class Recuerdos
    {
        /// <summary>Texto y pista de una página.</summary>
        public struct Recuerdo { public string titulo, texto, pista; }

        private static Recuerdo[] lista => new[]
        {
            new Recuerdo {
                titulo = Idioma.T("La noche del derrumbe", "The night of the collapse"),
                texto = Idioma.T("La última promoción se reunió en la mazmorra para firmar el anuario. Alguien pronunció mal un hechizo de " +
                           "protección y la bóveda se vino abajo. Los alumnos escaparon; el libro quedó en el atril, pero sus páginas " +
                           "se esparcieron por los cofres. La última, la de las firmas, quedó en el cofre de las criptas.",
                           "The last class gathered in the dungeon to sign the yearbook. Someone mispronounced a protection spell " +
                           "and the vault came crashing down. The students escaped; the book stayed on the lectern, but its pages " +
                           "were scattered among the chests. The last one, the page of signatures, ended up in the chest in the crypts."),
                pista = Idioma.T("Los montones de cascotes se rompen con el Rayo: a veces esconden cofres.",
                                 "Piles of rubble can be broken with the Bolt: sometimes they hide chests.") },
            new Recuerdo {
                titulo = Idioma.T("Lo que saben los retratos", "What the portraits know"),
                texto = Idioma.T("Los cuadros vieron caer la bóveda y no han vuelto a hablar con nadie. Quien corre su cortina se gana su " +
                           "confianza: desde entonces la dejan abierta y cuentan lo que saben.",
                           "The paintings saw the vault fall and have not spoken to anyone since. Whoever draws their curtain earns their " +
                           "trust: from then on they leave it open and tell what they know."),
                pista = Idioma.T("Cada retrato conoce la prueba de su ala. Escúchalos antes de empezarla.",
                                 "Each portrait knows the trial of its wing. Listen to them before starting it.") },
            new Recuerdo {
                titulo = Idioma.T("Dobby, el elfo de la sala común", "Dobby, the elf of the common room"),
                texto = Idioma.T("Dobby servía a la última promoción. Cuando se hundió la bóveda, cuatro cadenas lo ataron al muro, una por " +
                           "casa, y solo los emblemas devueltos al anuario pueden romperlas. Dicen que conoce el camino de salida.",
                           "Dobby served the last class. When the vault collapsed, four chains bound him to the wall, one for each " +
                           "house, and only the emblems returned to the yearbook can break them. They say he knows the way out."),
                pista = Idioma.T("Con las cuatro cadenas rotas, ve a verle: un elfo libre siempre devuelve el favor.",
                                 "With all four chains broken, go see him: a free elf always returns the favor.") },
            new Recuerdo {
                titulo = Idioma.T("La bola de la torre", "The tower's crystal ball"),
                texto = Idioma.T("Los alumnos de Ravenclaw usaban la bola de cristal para encontrar lo que perdían. Lo escondido brilla en " +
                           "azul mientras dura la visión, y las llaves invisibles de su ala se dejan ver.",
                           "The Ravenclaw students used the crystal ball to find what they had lost. Hidden things glow " +
                           "blue while the vision lasts, and the invisible keys of their wing become visible."),
                pista = Idioma.T("Mira la bola antes de buscar: en el mapa de la galería también aparecen las llaves.",
                                 "Look into the ball before searching: the keys also show up on the gallery map.") },
            new Recuerdo {
                titulo = Idioma.T("Las llaves aladas", "The winged keys"),
                texto = Idioma.T("Cada casa encerró su emblema en una jaula y soltó sus llaves con alas. Cada una se esconde a su manera: las " +
                           "de Gryffindor plantan cara, las de Hufflepuff se duermen, las de Ravenclaw se vuelven invisibles y las de " +
                           "Slytherin huyen de la luz.",
                           "Each house locked its emblem in a cage and released its winged keys. Each one hides in its own way: " +
                           "Gryffindor's stand their ground, Hufflepuff's fall asleep, Ravenclaw's turn invisible and " +
                           "Slytherin's flee from the light."),
                pista = Idioma.T("Las llaves de Slytherin caen deslumbradas si las sigues un momento con Lumos.",
                                 "Slytherin keys drop dazzled if you follow them with Lumos for a moment.") },
        };

        public static int Cuantos => lista.Length;
        /// <summary>Recuerdo de la página indicada.</summary>
        public static Recuerdo De(int pagina) => lista[((pagina % lista.Length) + lista.Length) % lista.Length];
    }
}
