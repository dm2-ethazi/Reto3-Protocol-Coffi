using System;
using System.IO;
using System.Security.Cryptography;
using System.Text;

namespace Anuario.Api
{
    /// <summary>
    /// Cifra y descifra la conexión con la API (dirección y token) que va dentro del juego: AES-256-CBC con
    /// HMAC-SHA256 sobre todo el contenido. Así no aparece en claro en la build y cualquier cambio se rechaza.
    /// Límite: el juego tiene que poder descifrarlo, de modo que alguien con conocimientos puede llegar a él. Por eso
    /// el token de Unity solo tiene permiso de lectura y se puede revocar en el servidor.
    /// Formato: versión (1) · sal (16) · IV (16) · HMAC (32) · datos cifrados.
    /// </summary>
    public static class SelloApi
    {
        private const byte Version = 1;
        private const int Sal = 16, Iv = 16, Mac = 32, Cabecera = 1 + Sal + Iv + Mac, Vueltas = 20000;

        // Partes de la clave; la otra mitad es la sal, distinta en cada build
        private static readonly byte[] Parte1 = { 0x5b, 0x13, 0xe7, 0x42, 0x9a, 0x0c, 0xd1, 0x68, 0x27, 0xbf, 0x74, 0x3e, 0x85, 0xf0, 0x19, 0xac };
        private static readonly byte[] Parte2 = { 0xc4, 0x7d, 0x21, 0x96, 0x0b, 0xe8, 0x53, 0xfa, 0x31, 0x6c, 0xa7, 0x1d, 0x48, 0xd2, 0x8e, 0x05 };

        /// <summary>Cifra el texto con una sal y un IV nuevos.</summary>
        public static byte[] Cerrar(string texto)
        {
            var salida = new byte[Cabecera];
            salida[0] = Version;
            using (var azar = RandomNumberGenerator.Create()) azar.GetBytes(salida, 1, Sal + Iv);
            Claves(salida, out var cifrado, out var firma);
            byte[] datos;
            using (var aes = Crear(cifrado, salida))
            using (var c = aes.CreateEncryptor())
            {
                var claro = Encoding.UTF8.GetBytes(texto);
                datos = c.TransformFinalBlock(claro, 0, claro.Length);
            }
            Array.Resize(ref salida, Cabecera + datos.Length);
            Buffer.BlockCopy(datos, 0, salida, Cabecera, datos.Length);
            Buffer.BlockCopy(Firmar(firma, salida), 0, salida, 1 + Sal + Iv, Mac);
            return salida;
        }

        /// <summary>Descifra el contenido. Lanza <see cref="InvalidDataException"/> si está dañado o modificado.</summary>
        public static string Abrir(byte[] sello)
        {
            if (sello == null || sello.Length <= Cabecera || sello[0] != Version) throw new InvalidDataException("Formato de conexión desconocido.");
            Claves(sello, out var cifrado, out var firma);
            var esperada = Firmar(firma, sello);
            int diferencia = 0;
            for (int i = 0; i < Mac; i++) diferencia |= esperada[i] ^ sello[1 + Sal + Iv + i];
            if (diferencia != 0) throw new InvalidDataException("La conexión guardada está dañada.");
            using (var aes = Crear(cifrado, sello))
            using (var d = aes.CreateDecryptor())
                return Encoding.UTF8.GetString(d.TransformFinalBlock(sello, Cabecera, sello.Length - Cabecera));
        }

        /// <summary>Clave de cifrado y clave de firma a partir de las dos partes fijas y de la sal.</summary>
        private static void Claves(byte[] sello, out byte[] cifrado, out byte[] firma)
        {
            var secreto = new byte[Parte1.Length];
            for (int i = 0; i < secreto.Length; i++) secreto[i] = (byte)(Parte1[i] ^ Parte2[(i * 7 + 3) % Parte2.Length]);
            var sal = new byte[Sal];
            Buffer.BlockCopy(sello, 1, sal, 0, Sal);
            using (var kdf = new Rfc2898DeriveBytes(secreto, sal, Vueltas, HashAlgorithmName.SHA256))
            {
                cifrado = kdf.GetBytes(32);
                firma = kdf.GetBytes(32);
            }
        }

        /// <summary>AES-256-CBC con el IV guardado en la cabecera.</summary>
        private static Aes Crear(byte[] clave, byte[] sello)
        {
            var iv = new byte[Iv];
            Buffer.BlockCopy(sello, 1 + Sal, iv, 0, Iv);
            var aes = Aes.Create();
            aes.Mode = CipherMode.CBC; aes.Padding = PaddingMode.PKCS7; aes.Key = clave; aes.IV = iv;
            return aes;
        }

        /// <summary>HMAC de la versión, la sal, el IV y los datos (todo menos la propia firma).</summary>
        private static byte[] Firmar(byte[] clave, byte[] sello)
        {
            using (var h = new HMACSHA256(clave))
            {
                h.TransformBlock(sello, 0, 1 + Sal + Iv, null, 0);
                h.TransformFinalBlock(sello, Cabecera, sello.Length - Cabecera);
                return h.Hash;
            }
        }
    }
}
