# Prueba integrada del servidor

18/12/2026. Se levanta el `compose.yaml` del repositorio desde cero, se importa PotterDB y se prueba por HTTP. Resultado:
**82 comprobaciones correctas y ningún fallo**. [Salida completa](prueba-integrada.txt)

| Qué se prueba | Resultado |
|---|---|
| Importación | 1 150 altas. Al repetirla, ninguna |
| Permisos | Unity solo lee. Una cuenta básica no llega a usuarios ni copias. Sin sesión, 401 |
| Base de datos | La cuenta de la API no puede crear, alterar ni vaciar tablas, ni ejecutar programas |
| Inyecciones | SQL, XQuery, XML con entidades externas, rutas y JSON muy anidado: rechazadas o sin efecto |
| Contraseñas | Tras varios intentos seguidos se bloquea, aunque se finja otra dirección |
| Registros | No aparecen tokens ni contraseñas |
| Copia binaria | Se crea, se verifica y se descarga (45 MB con fotos y un vídeo). Una copia dañada se rechaza |
| Recuperación | En una base vacía, 27 s. El CSV queda idéntico y vuelven las ediciones, el retrato, el vídeo y su póster |

## Ensayo del manual de instalación

El mismo día se clonó el repositorio en una carpeta nueva y se siguió el [manual](../../instalacion.md) paso a paso: configurar, arrancar, importar
dos veces, asignar roles, hacer una copia y recuperarla en un segundo servidor recién instalado. Las 36 comprobaciones salieron
bien. [Lista completa](ensayo-instalacion.txt)

Se hizo en un PC que ya tenía Docker, Git y las imágenes base descargadas.
