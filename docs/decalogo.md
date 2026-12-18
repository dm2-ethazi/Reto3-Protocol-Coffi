# Decálogo del buen programa, aplicado al proyecto

| | Principio | Dónde se ve |
|---|---|---|
| 1 | **Hace lo que promete.** | Cada condición del contrato tiene una prueba (T-01 a T-36) y su evidencia |
| 2 | **Se entiende al leerlo.** | Nombres en español del dominio y documentación en clases y funciones |
| 3 | **Cada pieza hace una cosa.** | Rutas, servicios y repositorios en el backend; vista y controlador en JavaFX |
| 4 | **No se repite.** | `Ui.java` reúne los diálogos del escritorio; `AnuarioError`, los errores de la API |
| 5 | **Valida lo que entra.** | Pydantic en la API, `CHECK` en la base y validación previa en los formularios |
| 6 | **Falla con claridad.** | Error con código, mensaje y `request_id`; la app explica qué hacer |
| 7 | **No pierde datos.** | Transacciones, temporales con renombrado y copia binaria verificable |
| 8 | **Es seguro.** | SQL con parámetros, permisos por rol, sesiones con caducidad y logs sin secretos |
| 9 | **Lo puede usar cualquiera.** | Teclado, lector de pantalla, contraste, tema oscuro y 12 idiomas |
| 10 | **Se puede comprobar y mantener.** | Pruebas automáticas, análisis estático y CI en cada PR |
