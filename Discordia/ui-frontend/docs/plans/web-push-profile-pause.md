# SCRUM-392 - Pausa de notificaciones en el perfil web

**Problema.** El perfil web monta el control solo cuando la asociación
multicuenta ya fue confirmada. En sesión única no tiene acceso a la instalación
registrada y, en multicuenta, la ausencia de la asociación deja la sección vacía.

**Propuesta.** Mostrar el estado de Web Push en el perfil propio y usar el
interruptor del sistema de diseño cuando NS confirme el estado de pausa.
El alcance es la cuenta actual en este navegador.

| Contrato | Evidencia |
| --- | --- |
| Multicuenta | NS ofrece GET y PATCH de `/destinations/{id}/association`. |
| Sesión única | NS ofrece GET y PATCH de `/installations/{id}`. PATCH requiere `If-Match` y un ETag anterior devuelve 412. |
| Configuración web | El registro requiere Web Push habilitado, navegación compatible y una clave pública VAPID. |

## F1 - Estado y pausa en el perfil

- [x] **B · 1.1 · Tests.** Cubrir una asociación lista y los estados de carga,
  permiso y error de registro. Comprobar en sesión única que el perfil dispone
  del estado confirmado y que el PATCH usa el ETag vigente. Pasaron los 42 tests
  dirigidos de push.
- [x] **B · 1.2 · Implementación.** Reutilizar el estado multicuenta y exponer
  desde el registro web el control de la instalación legada. En el perfil,
  mostrar estado de carga, activación o reintento cuando corresponda.
  Pedir permiso solo después de una acción. El interruptor conserva el último
  estado confirmado y se deshabilita durante la escritura. Releer el ETag y
  reintentar una vez si NS devuelve 412. Descartar respuestas al cambiar de cuenta.
  Los tests de registro y del control cubren la escritura, el ETag y la cancelación.
- [x] **B · 1.3 · Documentación y regresión.** Documentar las precondiciones
  del control en `docs/environments.md`. Pasaron los 1.949 tests, el chequeo de
  tipos y el build estático. Lint terminó con ocho advertencias y cero errores.
