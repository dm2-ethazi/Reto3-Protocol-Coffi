# T-12 · Alta, edición y baja

**Pasos.** Crear «Aceptacion Sin Puente», editar su nombre, intentar otra alta con el nombre original (mismo slug) y borrar la ficha (después de T-13). Comprobar cada paso con curl.

**Esperado.** Los cambios se ven en la API y el slug repetido muestra el error 409.

**Obtenido: OK.**

- Alta: [formulario](alta-formulario.png) · [ficha](alta-resultado.png) · [curl](alta-curl.txt)
- Edición: [formulario](edicion-formulario.png) · [ficha](edicion.png) · [curl y log](edicion-curl.txt)
- Slug repetido: un solo POST con 409, «Ya existe un personaje con ese nombre» junto a Nombre y no se crea ninguna ficha `-2`. [Aviso](duplicado-error.png) · [curl y log](duplicado-curl.txt)
- Baja: DELETE 204 y GET posterior 404. [Confirmación](baja-confirmacion.png) · [Resultado](baja-resultado.png) · [curl y log](baja-curl.txt)
