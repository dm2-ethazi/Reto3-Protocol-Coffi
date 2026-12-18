using System.IO;
using System.Text;
using Anuario.Api;
using NUnit.Framework;

namespace Anuario.Tests
{
    /// <summary>La conexión con la API va cifrada en la build y no admite cambios.</summary>
    public class SelloApiTests
    {
        private const string Texto = "{\"url\":\"https://ejemplo.test\",\"token\":\"clave-de-prueba-ñ\"}";

        [Test]
        public void IdaYVuelta_DevuelveElMismoTexto() => Assert.AreEqual(Texto, SelloApi.Abrir(SelloApi.Cerrar(Texto)));

        [Test]
        public void Cerrar_NoDejaElTokenEnClaro()
        {
            string crudo = Encoding.UTF8.GetString(SelloApi.Cerrar(Texto));
            StringAssert.DoesNotContain("clave-de-prueba", crudo);
            StringAssert.DoesNotContain("ejemplo.test", crudo);
        }

        [Test]
        public void Cerrar_DosVeces_DaResultadosDistintos() => CollectionAssert.AreNotEqual(SelloApi.Cerrar(Texto), SelloApi.Cerrar(Texto));

        [Test]
        public void Abrir_ConUnByteCambiado_LoRechaza()
        {
            var bueno = SelloApi.Cerrar(Texto);
            foreach (int i in new[] { 0, 5, 20, 40, bueno.Length - 1 })
            {
                var malo = (byte[])bueno.Clone();
                malo[i] ^= 1;
                Assert.Throws<InvalidDataException>(() => SelloApi.Abrir(malo), $"byte {i}");
            }
        }

        [Test]
        public void Abrir_VacioOCortado_LoRechaza()
        {
            Assert.Throws<InvalidDataException>(() => SelloApi.Abrir(null));
            Assert.Throws<InvalidDataException>(() => SelloApi.Abrir(new byte[10]));
        }

        [TestCase("https://ejemplo.test", true)]
        [TestCase("http://localhost:8000", true)]
        [TestCase("http://ejemplo.test", false)]
        [TestCase("https://ejemplo.test@otro.test", false)]
        [TestCase("file:///c:/x", false)]
        [TestCase("", false)]
        public void Direccion_SoloHttpsOElPropioEquipo(string url, bool valida) => Assert.AreEqual(valida, ConfigApi.DireccionValida(url));
    }
}
