# T-12 · Alta, edición y baja

**Pasos.** Crear «Aceptacion Demo Cofii», editar su nombre, intentar otra alta con el mismo nombre (mismo slug) y borrar el duplicado desde la ficha. Comprobar cada paso con curl.

**Esperado.** Los cambios se ven en la API y el slug repetido muestra el error 409.

**Obtenido: PARCIAL.**

- Alta y edición: correctas. [Formulario](alta-formulario.png) · [Resultado](alta-resultado.png) · [curl del alta](alta-curl.txt) · [Edición](edicion.png) · [curl de la edición](edicion-curl.txt)
- Slug repetido: la API responde 409 `SLUG_ALREADY_EXISTS`, pero **la aplicación no lo muestra**. `EditorController.create` reintenta con `-2` y crea la ficha (409 y después 201). [Formulario](duplicado-formulario.png) · [Ficha creada](duplicado-resultado-ficha.png) · [curl y log](duplicado-curl.txt)
- Baja: confirmación, DELETE 204 y GET posterior 404. [Confirmación](baja-confirmacion.png) · [Resultado](baja-resultado.png) · [curl y log](baja-curl.txt)
