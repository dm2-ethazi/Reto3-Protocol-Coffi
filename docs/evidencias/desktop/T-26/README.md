# T-26 · Windows y Linux

**Pasos.** Compilar con Temurin 21, ejecutar `java -jar desktop/target/anuario-desktop.jar` en Windows y revisar el job Ubuntu del CI.

**Esperado.** El JAR arranca en Windows y las mismas pruebas e informes pasan en Linux.

**Obtenido: OK**, con dos salvedades.

- Windows: el JAR de `2aa7862` abre. [Portada](windows-login.png)
- Linux: el job [`desktop (ubuntu-latest)`](https://github.com/dm2-ethazi/Reto3-Protocol-Coffi/actions/runs/49792202413/job/153402387751) terminó bien, con 61 pruebas y JaCoCo. Corresponde a `cd7924d`, un commit de arreglos posterior a `2aa7862`. En Linux no se abrió el JAR con pantalla.
- El inicio de sesión contra la API servida directamente por HTTP falla con `HTTP_400` (ver el [índice](../README.md)). [Captura](login-validacion.png) · [Comparación HTTP/2 y HTTP/1.1](login-java-http.txt)
