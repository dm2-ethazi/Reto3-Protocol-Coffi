using Anuario.Api;
using NUnit.Framework;

namespace Anuario.Tests
{
    /// <summary>T-10 del contrato: normalización de los textos de la ficha (espacios, tildes y campos vacíos).</summary>
    public class TextoFichaTests
    {
        [Test]
        public void Limpiar_EspaciosRepetidosYBordes_QuedaUnoSolo()
        {
            Assert.AreEqual("Harry James Potter", TextoFicha.Limpiar("  Harry \t James\n\nPotter  "));
        }

        [Test]
        public void Limpiar_TildeDescompuesta_SeCompone()
        {
            string descompuesta = "Herm" + "í" + "one";      // i + acento combinante
            Assert.AreEqual("Hermíone", TextoFicha.Limpiar(descompuesta));
        }

        [Test]
        public void Limpiar_Mayusculas_SeRespetan()
        {
            Assert.AreEqual("Albus DUMBLEDORE", TextoFicha.Limpiar("Albus DUMBLEDORE"));
        }

        [TestCase(null)]
        [TestCase("")]
        [TestCase("   ")]
        public void Campo_Vacio_SinDatos(string valor)
        {
            Assert.AreEqual(TextoFicha.SinDatos, TextoFicha.Campo(valor));
        }

        [Test]
        public void Casa_EnMinusculasYConEspacios_NombreCorrecto()
        {
            Assert.AreEqual("Gryffindor", TextoFicha.Casa("  gryffindor "));
        }

        [Test]
        public void Casa_Nula_SinDatos()
        {
            Assert.AreEqual(TextoFicha.SinDatos, TextoFicha.Casa(null));
        }

        [TestCase(0, null, "Sin conexión")]
        [TestCase(401, "UNAUTHORIZED", "token")]
        [TestCase(404, "CHARACTER_NOT_FOUND", "no está")]
        [TestCase(503, null, "no responde")]
        public void MensajeError_SegunCodigo_MensajeClaro(long http, string codigo, string contiene)
        {
            StringAssert.Contains(contiene, TextoFicha.MensajeError(http, codigo));
        }
    
        [Test]
        public void Alias_QuitaNotasEntreParentesisYRepetidos()
        {
            var a = new[] { "The Boy Who Lived", "Potty (by Peeves and Slytherins)", " potty ", "The Chosen One" };
            Assert.AreEqual("The Boy Who Lived, Potty, The Chosen One", TextoFicha.Alias(a, 5, out int resto));
            Assert.AreEqual(0, resto);
        }

        [Test]
        public void Alias_MasDeLaCuenta_DiceCuantosQuedanFuera()
        {
            var a = new[] { "A", "B", "C", "D", "E" };
            Assert.AreEqual("A, B, C", TextoFicha.Alias(a, 3, out int resto));
            Assert.AreEqual(2, resto);
        }

        [Test]
        public void Alias_Nulo_Vacio()
        {
            Assert.AreEqual("", TextoFicha.Alias(null, 3, out int resto));
            Assert.AreEqual(0, resto);
        }
    
        [TestCase("Human", "Humano")]
        [TestCase("  stag ", "Ciervo")]
        [TestCase("Dragon", "Dragon")]
        [TestCase(null, "")]
        public void Traducir_EspecieYPatronus(string api, string esperado)
        {
            Assert.AreEqual(esperado, TextoFicha.Traducir(api));
        }
    }
}
