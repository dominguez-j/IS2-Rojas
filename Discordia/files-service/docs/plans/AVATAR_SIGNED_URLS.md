# Firma de URLs de avatares en Files Service

Plan de implementación. Desplegar la API interna en FS mientras el servicio de
perfiles conserva su firmante. El corte del consumidor se hace después de
verificar carga, avatar y miniatura con la identidad de Azure.

Estado: las tres rutas, la reserva V26, la autenticación y la firma están
implementadas con pruebas unitarias, de persistencia, controller y seguridad.
Quedan la verificación con GCS/IAM/CORS reales, la prueba de secuencia completa y
el corte coordinado de F5.

## Estado actual y alcance

- El servicio de perfiles firma el PUT de avatares y los GET de originales y
  miniaturas. Conserva el propietario, la secuencia, la selección del avatar,
  el recorte y los intentos. FS valida, promueve, genera la miniatura y borra
  las generaciones. Ver [ciclo de vida](../adr/0001-avatar-lifecycle.md) y
  [procesamiento](../detailed/OPERATION_COORDINATION.md).
- FS ya firma adjuntos y el acceso del transformador a originales. Tomar
  de esos flujos la integración con GCS y las precondiciones. El contrato
  nuevo conserva los nombres de objeto, los buckets de imágenes y los límites
  de avatar.
- Continúan Pub/Sub, el despacho interno y los contratos
  [AvatarValidationCompleted.v1](../../contracts/AVATAR_VALIDATION.md),
  [AvatarThumbnailCompleted.v1](../../contracts/AVATAR_THUMBNAIL.md) y
  [baja por familia](../../contracts/AVATAR_DELETION.md). La propuesta incorpora
  tres solicitudes HTTP directas de Azure a Cloud Run. El cliente necesita el
  permiso firmado durante su petición. Los resultados de procesamiento siguen
  viajando por broker.
- Las descargas reciben una referencia al objeto aprobado por el servicio de
  perfiles. El consumidor puede pasar esa referencia como dato opaco. El
  `upload_id` sigue siendo la identidad del intento y de la familia en los
  contratos vigentes. Una eventual retirada de ese identificador del ciclo de
  vida implica un alcance adicional.

## Contrato HTTP propuesto

Los tres endpoints son internos. Comparten `Cache-Control: no-store`, un ID token
de Google para FS y un sujeto de aplicación exclusivo del servicio de perfiles.
La carga y las descargas se completan en GCS mediante URLs firmadas.

| Operación | Entrada | Respuesta 200 |
| --- | --- | --- |
| `POST /internal/v1/avatar-uploads` | `Idempotency-Key` UUID y JSON con `owner` y `content_type` | `upload_id`, `method: PUT`, `url`, `headers`, `expires_at` y `object_reference` con `bucket` y `object` pendientes |
| `POST /internal/v1/avatar-downloads` | JSON con `object` y `generation` de un original aprobado | `url`, `expires_at` |
| `POST /internal/v1/avatar-thumbnail-downloads` | JSON con `object` y `generation` de una miniatura disponible | `url`, `expires_at` |

Las generaciones se representan como cadenas decimales positivas y se convierten
a `long` con validación de rango. El bucket de descarga proviene de ConfigVault.
El original usa `avatars/<uuid>` y la miniatura `thumbnails/<uuid>.webp`. Aplicar
validación exacta de forma y familia. El llamador autorizado selecciona y conserva
la referencia otorgada por los eventos. Una firma concede acceso a esa generación
durante su vigencia. Si la generación ya desapareció, GCS devuelve el error al
usar la URL.

Errores propuestos con código estable. `401` para ID token ausente o inválido,
`403` para sujeto válido ajeno al contrato, `400 INVALID_REQUEST` para datos
inválidos, `409 IDEMPOTENCY_CONFLICT` o `UPLOAD_EXPIRED` para la reserva y
`503 SIGNING_UNAVAILABLE` o `RESERVATION_UNAVAILABLE` para fallas técnicas.
La misma clave y contenido recuperan el mismo intento hasta su vencimiento.
El firmante puede emitir otra URL para ese intento dentro del plazo original.

## Modelo de la reserva

La tabla nueva es `avatar_upload_reservation`:

| Columna | Regla |
|---|---|
| `upload_id` | UUID, PK; identidad del intento y de la familia |
| `owner` | Propietario canónico recibido de US; no se usa para autorizar |
| `idempotency_key` | UUID; único junto con `owner` |
| `content_type` | PNG, JPEG o WebP |
| `object_key` | `pending/<upload_id>`, único |
| `expires_at` | Vencimiento UTC de la reserva |
| `created_at` | Alta UTC |

`upload_control`, `promotion`, `deletion_request` y `thumbnail_generation`
conservan sus claves por `upload_id`. US comparte únicamente ese identificador;
no hay claves foráneas entre servicios.

## Garantías y precondiciones externas

- La identidad administrada del servicio de perfiles se federa con una cuenta de
  Google propia y ese principal tiene `roles/run.invoker` sobre FS. El token
  tiene como audiencia el origen HTTPS configurado en FS. FS admite el `sub`
  numérico de esa cuenta exclusivamente en las tres rutas de avatares.
- El servicio de perfiles verifica al propietario antes de reservar y persiste
  el intento antes de entregar la URL al cliente. Para descargar comprueba que
  el original sigue vigente o que la miniatura pertenece a ese original y
  está disponible. Envía la referencia conservada a partir del evento.
- El firmante de FS puede firmar por IAM y operar en los buckets privados con los
  permisos de escritura de pendientes y lectura de generaciones validadas. La
  configuración de Pub/Sub recibe el mismo objeto y tipo que antes. El CORS
  conserva los orígenes web y las cabeceras firmadas. Validar con recursos
  de prueba y comparar las ubicaciones efectivas con las del firmante actual.
- El servicio de perfiles conserva la referencia recibida y no compara el bucket
  de destino con una variable local. FS valida el bucket y la familia en las tres
  rutas, y es la autoridad sobre las ubicaciones firmadas.

## F1 · Contrato y autenticación entrante

**Problema.** Las rutas de adjuntos admiten identidades distintas. Habilitar
avatares requiere autenticar al llamador sin ampliar otros permisos.

**Propuesta.** Añadir un flag y un sujeto exclusivos en ConfigVault. Reutilizar
`ServiceIdentityVerifier` y su validación de emisor, firma, audiencia y vigencia.
Registrar seguridad y controller de avatares sin cambiar el alcance de las
cadenas HTTP vigentes. El verificador debe estar disponible también con solo
la API de avatares habilitada. Hoy su registro depende del flag de adjuntos.

**Aceptación.** La identidad correcta accede mediante el ingress de Cloud Run.
Las credenciales faltantes, inválidas, vencidas o de otro servicio se rechazan.

- [ ] **B · FS1.1** Escribir pruebas de activación, audiencia ajena, sujeto de adjuntos en una ruta de avatar y sujeto de avatar en una ruta de adjuntos. Cubrir las tres rutas.
- [ ] **B · FS1.2** Configurar el sujeto, el flag desactivado por defecto y la cadena en `security/`. Validar configuración incompleta al arrancar cuando está habilitado.
- [ ] **B · FS1.3** Registrar la excepción HTTP en un ADR con el costo del salto y la alternativa de correlacionar una respuesta asíncrona. Dejar el contrato HTTP detallado y actualizar la documentación de arquitectura cuando se implemente.
- [ ] **NB · FS1.4** Extraer validación común de las cadenas si elimina duplicación y cada ruta conserva su sujeto.

## F2 · Reserva y URL PUT

**Problema.** Un timeout de firma o de respuesta puede dejar incierto qué
reserva se creó. Cargas antiguas y nuevas deben activar la misma validación.

**Propuesta.** Reservar con un UUID de FS por clave de idempotencia y huella
de propietario y MIME. Persistir solo la reserva y su vencimiento. Firmar
sobre la clave pendiente de avatar definida por `UploadKind`.

**Aceptación.** El mismo pedido recupera la misma identidad, la URL vence
en hasta cinco minutos y un PUT tardío o sobre clave ocupada queda sujeto a
la precondición de ausencia. Una reserva sin PUT carece de objeto y de trabajo
para el validador.

- [ ] **B · FS2.1** Escribir pruebas de MIME, propietario inválido, duplicado concurrente, conflicto de huella, vencimiento, fallo después del commit y ausencia de trabajo de validación para una reserva sin carga.
- [ ] **B · FS2.2** Crear modelo de reserva, puerto dedicado, migración y adaptador JPA con unicidad de `request_id`. Guardar identidad, propietario, MIME, fechas UTC a microsegundos y vínculo a la clave pendiente. Dejar la llamada a IAM/GCS fuera de la transacción.
- [ ] **B · FS2.3** Implementar `application/usecase/avatarUrl/prepareUpload/` y el adaptador PUT en `adapter/out/storage/`. Configurar PNG, JPEG y WebP, `Content-Type`, `x-goog-content-length-range: 1,5000000` y `x-goog-if-generation-match: 0`. Usar el plazo restante al reintentar.
- [ ] **B · FS2.4** Mapear DTO y errores en `adapter/in/http/`. Devolver la reserva tras el commit. Verificar una carga con el Pub/Sub vigente y el evento de aprobación o rechazo esperado.
- [ ] **NB · FS2.5** Documentar volumen y estrategia futura de retención de reservas sin carga. La fase conserva registros y evita añadir un poller periódico.

## F3 · URL GET del original

**Problema.** La firma debe limitarse al original aprobado indicado por el
servicio de perfiles, incluso si la clave tiene varias generaciones.

**Propuesta.** Firmar un GET V4 de hasta cinco minutos para la referencia
recibida, con el bucket validado configurado en FS. La autorización vigente se
decide en el servicio de perfiles. Mantener el original accesible en navegador
según su contenido firmado.

**Aceptación.** Se firma exactamente la generación solicitada. Se rechazan
claves ajenas a la familia de avatares y generaciones inválidas.

- [ ] **B · FS3.1** Escribir pruebas con referencia actual e histórica, clave pendiente, miniatura, emoji, generación ausente, no positiva o fuera de rango y fallo del firmante.
- [ ] **B · FS3.2** Implementar `application/usecase/avatarUrl/signAvatarDownload/` y el puerto de firma. Mapear respuesta y errores HTTP. Firmar sin cargar bytes ni consultar la última generación de la clave.
- [ ] **NB · FS3.3** Evaluar extraer la construcción común de URLs V4 de imagen y adjunto después de verificar sus diferencias de cabeceras, vigencia y presentación.

## F4 · URL GET de miniatura

**Problema.** La miniatura tiene familia y generación propias. La descarga debe detenerse en la generación indicada en el evento de
miniatura, aunque exista una generación más nueva con la misma clave.

**Propuesta.** Reservar una ruta específica y reutilizar el firmante GET con
la política de nombres de miniaturas. Mantener la notificación de generación y
el estado de miniatura disponible en los contratos vigentes.

**Aceptación.** La URL autoriza la generación exacta de la miniatura indicada.
Las referencias de original y de otras familias se rechazan.

- [ ] **B · FS4.1** Escribir pruebas de descarga WebP, separación entre rutas y expiración de la URL. Cubrir el control de acceso con un sujeto ajeno.
- [ ] **B · FS4.2** Implementar `application/usecase/avatarUrl/signThumbnailDownload/` y adaptar el DTO interno. Mantener una sola fachada de URLs de avatar si las tres operaciones necesitan fachada.
- [ ] **B · FS4.3** Probar la secuencia carga → Pub/Sub → validación → miniatura → ambos GET. Verificar eventos y fencing de baja con la suite vigente.

## F5 · Convivencia y entrega para el corte

**Problema.** Las reservas de ambos firmantes pueden coexistir mientras se
despliega y valida el contrato entre nubes.

**Propuesta.** Activar el endpoint de FS primero. Probar desde la identidad de
Azure autorizada y conservar los buckets y eventos para ambas fuentes. Habilitar
el consumo público después de esa prueba.

**Aceptación.** Las cargas que ya tenían URL siguen validándose. El consumidor
puede volver a su modo previo mientras ese firmante disponga de credenciales.

- [ ] **B · FS5.1** Ejecutar tests relacionados, `mvnw.cmd verify spotless:check` y la suite de integración con broker cuando corresponda.
- [ ] **B · FS5.2** Probar el contrato en un entorno con identidad real, subida y descarga con firma, y dos negativas de identidad. Confirmar que los logs registran códigos e IDs de correlación sin URL ni token.
- [ ] **B · FS5.3** Registrar revisión, flags y compatibilidad de la reversión. Habilitar FS antes de conmutar el consumidor.
- [ ] **NB · FS5.4** Medir latencia y coste de firma por operación durante la prueba. Conservar el resultado en notas de la fase.

Registrar junto a cada ID la evidencia y el efecto de los NB diferidos.
