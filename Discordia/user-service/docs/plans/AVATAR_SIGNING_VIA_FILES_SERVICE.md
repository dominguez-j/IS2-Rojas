# Autenticación con Files Service y firma delegada de avatares

Plan de implementación para User Service en Azure Container Apps. La API
pública de US sigue recibiendo las solicitudes de cuenta y perfil. FS emite
el permiso firmado y el cliente transfiere los bytes directamente con GCS.

Estado: el cliente HTTP, el adaptador remoto de `SignedUrlProvider`, la
federación Azure → GCP y el modo `avatar.signing.mode` están implementados y
cubiertos por pruebas. El valor por defecto sigue siendo `local`. Queda cargar
las credenciales y URIs reales, desplegar FS primero y ejecutar la prueba
end-to-end de F5. Ver [carga y firma remota](../AVATAR_UPLOADS.md#firma-remota-en-files-service)
y la [verificación pendiente](AVATAR_SIGNING_REMOTE_VERIFICATION.md).
Para desarrollo sin GCS ni FS, `AVATAR_LOCAL_ENABLED=true` ofrece URLs locales,
validación simulada y miniatura; ver [modo local](../AVATAR_UPLOADS.md#modo-local-de-desarrollo).

## Punto de partida y alcance

- US usa `SignedUrlProvider` para la reserva PUT, el GET de avatar y el GET
  de miniatura. El adaptador actual depende de credenciales Google de
  aplicación para firmar. La identidad administrada de US está disponible
  en Azure, y el despliegue requiere configurarla como principal de FS.
- US conserva la autorización del propietario, el orden por secuencia, los
  estados, el recorte y las referencias de objetos recibidas por eventos.
  Ver [API](../AVATAR_API.md), [recorte](../AVATAR_CROP.md),
  [miniaturas](../AVATAR_THUMBNAILS.md) y [eventos](../AVATAR_EVENTS.md).
- El dominio de US no compara el bucket de destino de una aprobación con una
  variable local: FS es la autoridad del bucket y US conserva la referencia
  recibida. `GCS_VALIDATED_BUCKET` y `GCS_PENDING_BUCKET` quedan asociadas solo
  al firmante local; en modo remoto no se exigen. El modelo de tablas y la
  interacción entre servicios está en [AVATAR_SIGNING_ERD.md](AVATAR_SIGNING_ERD.md).
- En las descargas, el cliente de FS recibe la referencia al artefacto
  aprobado, formada por `object` y `generation`. El adaptador trata
  `object` como un valor opaco. La capa de firma no resuelve ni arma rutas
  usando `uploadId`. El identificador sigue en el registro de la reserva,
  el seguimiento, el recorte y la correlación de los eventos y las bajas.
  Retirarlo de todo US requeriría versionar esos contratos y migrar los
  registros que dependen de él. Esa migración queda abierta fuera de este plan.
- La federación de este corte cubre US en Azure → FS en GCP. Las consultas
  internas actuales en la otra dirección y la integración por LavinMQ
  conservan sus contratos.

## Garantías externas requeridas

- FS ofrece los tres endpoints internos autenticados por un ID token de
  Google. Admite el sujeto de la cuenta de US, con audiencia del servicio FS.
  Cloud Run permite invocación a esa cuenta mediante `roles/run.invoker`
  acotado a FS. La federación vincula únicamente el principal administrado
  de US con su cuenta de Google.
- `POST /internal/v1/avatar-uploads` acepta `Idempotency-Key` UUID,
  `owner` y `content_type`. Devuelve `upload_id`, `method`, `url`,
  `headers`, `expires_at` y `object_reference` con `bucket` y `object`.
  Misma clave y contenido conservan la reserva y el vencimiento límite.
  Conflicto y vencimiento tienen códigos diferenciados.
- `POST /internal/v1/avatar-downloads` y
  `POST /internal/v1/avatar-thumbnail-downloads` reciben `object` y
  `generation` positiva expresada como cadena decimal. Devuelven `url` y
  `expires_at`. FS firma la generación exacta en el bucket validado y
  valida la familia por ruta. La vigencia máxima es de cinco minutos.
- FS conserva el prefijo y el bucket de pendientes, el PUT simple con
  límite de 5 MB decimales y precondición de ausencia. Los campos de
  validación y miniatura, sus routing keys y el comando de baja continúan
  según los contratos actuales. La carga directa web requiere CORS con
  las cabeceras firmadas.

## F1 · Identidad saliente hacia FS

**Problema.** La identidad administrada de Azure no basta para ingresar a
Cloud Run. US necesita una credencial para su propio principal y destino.

**Propuesta.** Agregar un puerto de identidad saliente y un adaptador con
la secuencia managed identity → Google STS → IAM Credentials
`generateIdToken`. Configurarlo por origen de FS. Reutilizar el patrón ya
probado en Gateway a través de una abstracción de destino, con la cuenta de
servicio de US. Los tokens son de corta duración y viven en memoria.

**Aceptación.** Se obtiene un ID token con audiencia de FS y se reutiliza
hasta un margen antes de vencer. Una falla transitoria se puede reintentar
en una petición posterior y carece de efectos de negocio.

- [ ] **B · US1.1** Escribir pruebas con tres endpoints simulados para selección de identidad, audiencia, caché por destino, emisión concurrente, renovación y fallas en cada paso.
- [ ] **B · US1.2** Definir `ServiceIdentityTokenProvider` en `application/port/out/` e implementar la federación en `adapter/out/identity/`. Leer `IDENTITY_ENDPOINT` y `IDENTITY_HEADER` en runtime y seleccionar el client ID de la identidad administrada de US.
- [ ] **B · US1.3** Cablear origen HTTPS, identificadores de Entra, proveedor de Google y cuenta destino a través de la configuración del módulo en `configuration/`. Al activar el modo remoto, validar parámetros al arrancar y establecer límites de tiempo por etapa. Sanitizar errores, registros y métricas.
- [ ] **B · US1.4** Implementar el cliente HTTP de FS en `adapter/out/http/`. Usar el ID token en `X-Serverless-Authorization` para Cloud Run y en `Authorization` para la validación de aplicación. Limitar el destino al origen configurado, propagar correlación y mantener las llamadas externas fuera de transacciones.
- [ ] **NB · US1.5** Evaluar si un módulo compartido con Gateway reduce el mantenimiento del intercambio de identidad sin acoplar los dos despliegues.

## F2 · Delegar la reserva PUT

**Problema.** US necesita entregar la reserva de FS sin perder su
capacidad de, posteriormente, reconocer el resultado y elegir el avatar.

**Propuesta.** `RequestAvatarUploadCommandHandlerImpl` conserva verificación
y registro. Su adaptador remoto obtiene la reserva de FS, recibe su
identificador y guarda ese intento con el propietario, MIME, recorte,
ubicación y vencimiento. La API pública conserva su forma.

**Aceptación.** US devuelve la URL, método y headers de FS después del
commit del intento. Un retry interno con la misma clave recupera la misma
reserva. Cada POST público independiente mantiene la semántica vigente de
un nuevo intento.

- [ ] **B · US2.1** Escribir pruebas de propietario inválido, MIME/recorte inválidos, retry con timeout, fallo de persistencia después de reservar y respuesta compatible con la API anterior.
- [ ] **B · US2.2** Añadir la clave de idempotencia generada una vez por operación y el DTO de reserva en el adaptador HTTP. Reusar un intento de llamada solo con la misma clave para una falla reversible y dentro del presupuesto de la petición. Mapear la respuesta de FS al resultado de aplicación. Los errores del invocador interno se reportan como fallas de integración y no como una sesión de usuario vencida.
- [ ] **B · US2.3** Reutilizar `RegisterAvatarUploadCommandHandler` y su límite transaccional para asignar secuencia y guardar el identificador devuelto. Devolver un error técnico si falla el commit. Sin URL entregada, la reserva queda sin carga.
- [ ] **B · US2.4** Probar que el evento de validación para un nuevo intento conserva la correlación y que una aprobación tardía respeta la secuencia y el avatar anterior.
- [ ] **NB · US2.5** Refinar nombres de resultados de reserva y del puerto si la firma local y el adaptador HTTP quedan más fáciles de distinguir.

## F3 · Delegar GET del original

**Problema.** El GET público solicita una URL para el avatar vigente y
necesita conservar el fallback, incluso cuando el perfil carece de foto.

**Propuesta.** `GetAvatarQueryHandlerImpl` selecciona el intento vigente,
obtiene su referencia aprobada y pide la URL a FS. El adaptador reenvía la
referencia y deja que FS valide la familia de la clave.

**Aceptación.** Se mantienen `200` con fallback, `404` de perfil ausente y
`503` reintentable de firma. Cuando falta avatar vigente, el GET devuelve
el fallback y evita llamar a FS.

- [ ] **B · US3.1** Escribir pruebas de perfil inexistente, avatar ausente, vigente con generación exacta, reemplazo, borrado lógico y respuesta del firmante fuera de servicio.
- [ ] **B · US3.2** Adaptar el puerto de firma a una lectura por referencia y usar `POST /internal/v1/avatar-downloads`. Mantener recorte, color, vencimiento, nulabilidad y `Cache-Control: no-store` del DTO público.
- [ ] **B · US3.3** Verificar que la llamada a FS sale después de leer el snapshot local, sin transacción abierta durante el HTTP. Documentar que un reemplazo o baja concurrente puede coincidir con la emisión y que una URL ya emitida conserva su vigencia.
- [ ] **NB · US3.4** Medir llamadas al firmar avatares en listas para conocer el costo del salto a GCP.

## F4 · Delegar GET de la miniatura

**Problema.** Una miniatura puede estar pendiente o invalidada aunque
exista un avatar vigente. Su referencia y sus dimensiones son propias.

**Propuesta.** `GetAvatarThumbnailQueryHandlerImpl` conserva la selección
del intento vigente y su miniatura `AVAILABLE`. Invocar el endpoint
interno de miniatura solo con esa referencia.

**Aceptación.** Una miniatura no disponible devuelve el fallback actual y
omite HTTP a FS. Si existe, FS firma la generación registrada y el cliente
recibe dimensiones y recorte en el mismo formato.

- [ ] **B · US4.1** Escribir pruebas para original vigente sin miniatura, miniatura invalidada por baja, resultado fuera de orden, miniatura vigente y falla técnica de firma.
- [ ] **B · US4.2** Integrar `POST /internal/v1/avatar-thumbnail-downloads` en la query. Dejar la selección y el recorte en US y evitar consultas adicionales a FS cuando no hay miniatura.
- [ ] **B · US4.3** Ejecutar pruebas de contrato del DTO y de eventos de validación, miniatura y baja. Verificar que la API HTTP pública conserva campos, permisos y códigos.
- [ ] **NB · US4.4** Consolidar mapeos comunes de grant remoto si el original y la miniatura pueden compartirlos conservando sus reglas.

## F5 · Convivencia, corte y retirada

**Problema.** El cambio de firmante debe coexistir con reservas emitidas,
registros anteriores y solicitudes de baja. El firmante local necesita
credenciales propias si se usa como reversión.

**Propuesta.** Desplegar primero FS con el contrato operativo. Verificar la
identidad de Azure y habilitar en US un modo explícito de firma remota.
Conservar durante la ventana de validación el modo previo para una reversión
controlada. Retirar el adaptador GCS local cuando los tres flujos estén
verificados y los consumidores restantes del módulo estén identificados.

**Aceptación.** Original y miniatura se cargan y descargan en un entorno
real desde Azure, sin cambios públicos para el frontend y con preservación
de resultados de intentos emitidos antes del corte.

- [ ] **B · US5.1** Ejecutar pruebas unitarias, de integración y de contrato, `mvnw.cmd verify spotless:check`, y comprobar cobertura. Validar un avatar previo, un nuevo upload, los dos GET y una baja durante la ventana de convivencia.
- [ ] **B · US5.2** Verificar que las rutas responden mediante FS y que los errores permiten distinguir falla de credencial, timeout y rechazo de referencia. Probar que los logs excluyen URL y token.
- [ ] **B · US5.3** Documentar activación y reversión con revisión y flags. Comprobar credenciales del firmante previo antes de usarlo como rollback. Mantener los cambios de permisos o de despliegue sujetos a su autorización.
- [ ] **B · US5.4** Retirar el firmante y sus variables locales, incluidos los buckets y la cuenta firmante, después de aceptar el corte. El dominio ya no usa los buckets para validar eventos. Retirar dependencias GCS solo si quedan sin consumidores. Conservar campos de persistencia y mensajería que siguen en uso.
- [ ] **NB · US5.5** Registrar métricas iniciales de latencia y errores del salto entre nubes.

Marcar un checkbox al guardar evidencia de aceptación y anotar el impacto de
cada bloque no bloqueante que se difiera.
