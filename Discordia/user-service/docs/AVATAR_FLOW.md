# El flujo de avatar, paso a paso

La explicación vigente, con los casos de falla y recuperación, está en
[Avatares: flujos, fallas y recuperación](AVATAR_OPERATIONS.md).

- [API HTTP](AVATAR_API.md): solicitar, consultar y eliminar avatar.
- [Carga y firma](AVATAR_UPLOADS.md): PUT/GET directos, headers y permisos.
- [Mensajes](AVATAR_EVENTS.md): validación v1, miniatura v1, baja v3 y confirmación v2.
- [Miniaturas](AVATAR_THUMBNAILS.md): almacenamiento, firma e invalidación.
- [AsyncAPI](asyncapi/README.md): schemas de transporte.
- [ADR 0008](adr/0008-avatar-upload-family-and-durable-outbox.md): decisiones actuales.

El cliente carga directamente a GCS. BIS inspecciona y promueve, perfiles selecciona
por secuencia. Vencer la espera de 24 horas desde la URL cancela definitivamente
esa carga, sin retirar el avatar anterior. Una aprobación posterior no la restaura.
La baja lógica no modifica imágenes ni cancela validaciones. BIS puede generar una
miniatura terminal para un original aprobado; users-service la guarda aparte, la
sirve solo mientras el original siga siendo el avatar `VALID` y la invalida al
eliminar, vencer o reemplazar ese original.

El outbox de avatares es independiente del compartido y recupera reservas después de
reinicios. Las obligaciones se conservan hasta confirmación física; ACK y publisher
confirm no significan que BIS ya terminó de eliminar.
