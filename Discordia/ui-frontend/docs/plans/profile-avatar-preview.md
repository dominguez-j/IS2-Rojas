# Avatar propio inmediato y reconciliación de miniaturas

## Estado actual

El selector de perfil y HttpUserProfileRepository comprueban el formato, el tamaño, la estructura y las dimensiones del Blob antes de reservar la carga. El repositorio pide una URL firmada a US, hace PUT a GCS y descarta el uploadId. Tras guardar, useUserProfileViewModel restaura el avatar anterior y useProfileModalController muestra el toast de espera. ThumbnailReconciliation consulta cada 300.000 ms y fuerza un refresco de los perfiles retenidos al reconectar. ThumbnailRefreshCommand admite avisos ajenos.

US ya expone el intento privado en GET /api/v1/users/profiles/{username}/avatar/attempts/{uploadId}. Gateway ya enruta /api/v1/users/**. FS (BIS) valida el original y genera la TN. US publica users.profile.thumbnail-updated.v1 después del commit cuando la TN vigente es servible. MS lo convierte en el frame thumbnail-refresh con username y uploadId. El GET de avatar/TN de US ofrece URLs de hasta cinco minutos. La caché del cliente almacena bytes.

## Fase 1 · Rechazar imágenes inválidas antes del POST

**Problema.** Nombre, MIME y tamaño permiten que lleguen a FS archivos mal identificados, truncados o fuera de los límites de dimensiones.

**Propuesta.** Validar el Blob que se enviará antes de abrir el recorte y antes de reservar. Para avatares, FS admite PNG, JPEG y WebP, de 1 a 5.000.000 bytes. Aplicar límites inclusivos de 8192 px por lado y 15.000.000 de píxeles totales para el despliegue actual. Cloud Run asignaba el 100 % del tráfico a la revisión bucket-and-image-processor-00022-9z7 en la verificación del 29 de noviembre de 2026. La revisión fija BIS_VALIDATION_MAX_PIXELS=15000000 y usa el default de 8192 por lado de su commit desplegado. El default de área en el código de FS es 10.000.000. Alinear la política pública del frontend con los valores efectivos de cada entorno.

- [x] **B1.1** En AvatarImagePicker.test.ts, HttpUserProfileRepository.test.ts y UserProfileModal.test.tsx, probar PNG/JPEG/WebP válidos, firma inconsistente con MIME, estructura inválida o truncada, vacío, tamaño exacto y un byte extra, límites inclusivos de 8192 por lado y 15.000.000 píxeles de área, y un exceso de cada límite. Verificar cero POST y cero PUT ante un rechazo local.
- [x] **B1.2** Reusar los selectores de packages/design-system/src/components/user y su resultado discriminado. Validar tamaño antes de leer, firma real, estructura de contenedor y cabeceras con dimensiones antes de decodificar. Tomar los casos de StructuralImageInspectorTest de FS como referencia. Comprobar que el Blob se pueda mostrar en web, Android e iOS. Verificar la orientación EXIF de JPEG y los PNG/WebP animados admitidos. FS conserva la decisión autoritativa.
- [x] **B1.3** Mantener AvatarCropEditor y los mensajes de selección. Si cambia el Blob, validar la salida y preservar la consistencia del recorte con sus dimensiones. Conservar el PUT directo con los headers firmados, incluido x-goog-if-generation-match: 0, sin bearer del Gateway.

**Aceptación.** Los archivos detectados como inválidos quedan fuera del editor y consumen cero reservas y cero cargas. Los archivos que pasan el prechequeo conservan el flujo existente de carga y recorte.

**Verificación.** Pruebas automatizadas de bytes, selectores web y nativo, modal y repositorio. Cubren rechazo antes de reservar, límites inclusivos, orientación de presentación y PUT con los headers de la reserva. La prueba con dispositivos físicos queda en B4.3.

## Fase 2 · Mostrar el candidato y consultar el intento

El frontend publica el original local al completar el PUT, conserva ambos IDs y un original por cuenta, y vuelve a consultar el intento al vencer su plazo o al recibir un aviso propio correlacionado. La miniatura oficial se sigue leyendo del catálogo. La reducción local queda en NB2.8.

**Problema.** Al finalizar el PUT, el dueño vuelve a ver la imagen anterior. El cliente tiene acceso al resultado durable en US mediante el uploadId que recibe al reservar.

**Propuesta.** Guardar por cuenta el uploadId confirmado y el del candidato, junto con la identidad y el recorte de lo que el cliente muestra. Persistir como máximo un original y una TN, ambos del avatar visible. Al terminar el PUT, mostrar el original local del candidato y reemplazar el contenido confirmado en caché. Si US rechaza el candidato, recuperar desde US el avatar vigente.

- [x] **B2.1** Probar el PUT exitoso y fallido, los cuatro estados de US, la recuperación por polling, la recarga de un intento persistido, un candidato A seguido de B, el borrado con respuesta en vuelo y la expulsión LRU de una sexta cuenta. Cubrir perfil y proyecciones propias, sin publicar el candidato en el catálogo público.
- [x] **B2.2** Devolver el uploadId desde HttpUserProfileRepository.uploadAvatar y tiparlo en UserProfileRepository. Añadir Endpoints.users.avatarAttempt(username, uploadId) y el tipo de respuesta en packages/contracts/src/users.ts. Consultar por ApiClient a través de Gateway. Si el PUT falla con resultado incierto, conservar la vista confirmada y retener el ID de reserva para resolverlo por estado. Un nuevo intento usa una reserva nueva.
- [x] **B2.3** Componer el seguimiento en la sesión autenticada e integrarlo con ProfileProvider, useUserProfileViewModel y las proyecciones del usuario actual. Mantener el candidato fuera de la caché pública confirmada. Quitar el toast de espera en useProfileModalController y conservar el feedback de errores de selección, guardado y carga.
- [ ] **B2.4** Extender ProfileCache, UserProfileCache y SessionStorage para conservar como máximo cinco cuentas por instalación y mantener el presupuesto combinado de 50 MB, contabilizando metadatos, original y TN. Aplicar LRU al superar cualquiera de los límites. Guardar ambos uploadId y la próxima consulta, con bytes y recorte únicamente del avatar visible. Reusar IndexedDB en web y archivos en Android/iOS. Usar el mismo recurso de imagen para todas las vistas propias y evitar copias adicionales en la caché pública. Invalidar la TN anterior junto con el cambio de ID visible. En una expulsión, eliminar ambos archivos y sus metadatos, sin afectar la cuenta autenticada ni sus credenciales. Guardar bytes sin URLs firmadas, liberar URIs y temporales reemplazados y proteger escrituras con cuenta, ID y revisión de sesión. Probar lectura de datos del esquema anterior, reemplazo parcial, limpieza de huérfanos y recuperación tras reinicio. Verificar la pareja de archivos al cambiar de cuenta y recuperar la imagen vigente después de una desconexión.
- [x] **B2.5** Para UNCONFIRMED, consultar solo el estado del intento cada tres horas, con una solicitud en vuelo. Pausar en segundo plano y revisar al volver si el plazo venció. Un aviso propio del mismo ID permite anticipar esa consulta. Ante VALID, conciliar enseguida con el avatar vigente y pasar al polling de avatar/TN cada tres horas. Reemplazar el candidato con la TN o el original del mismo ID cuando sus bytes estén listos. Si el original está confirmado y falta TN, usar el original.
- [x] **B2.6** Ante REJECTED o EXPIRED, quitar el candidato en silencio y recuperar original/TN con los GET del avatar vigente de US. El uploadId confirmado local sirve para correlacionar la recuperación. Usar temporalmente el color de fallback si la copia anterior ya se reemplazó y todavía no se puede descargar, incluso sin conexión. Cuando vuelva la conectividad, recuperar la imagen vigente y actualizar el ID confirmado si hubo cambios de otro dispositivo. Ante un 404 definitivo del intento, releer el vigente y retirar el candidato desconocido. Manejar 403, pérdida de sesión y errores temporales por separado. Ante desconexión o 429, conservar lo visible y recuperar en el próximo ciclo, sin reintentar en bucle. El vencimiento local de un plazo de confirmación no decide el resultado.
- [x] **B2.7** Ignorar resultados de A cuando B es el candidato visible. Tras DELETE exitoso, retirar ambos estados y bloquear restauraciones tardías. Enviar un PATCH de recorte solo con el ID confirmado al que corresponde el recorte.
- [ ] **NB2.8** Prototipar la TN local fuera del hilo de UI. Arrancar al presentar el original local tras el PUT. En web, usar un Web Worker con createImageBitmap y OffscreenCanvas cuando estén disponibles. En Android/iOS, evaluar expo-image-manipulator de Expo SDK 57 con renderAsync y resize sobre la URI local. Redimensionar proporcionalmente dentro de 256 × 256, sin ampliar, preservar alpha y orientación y probar el primer fotograma de entradas animadas. Mantener el recorte en coordenadas del original. Acotar a un trabajo activo, probar imágenes de hasta 15 millones de píxeles en un dispositivo representativo y medir tiempo, memoria y fluidez. Descartar trabajos obsoletos tras reemplazos, cambios de cuenta o DELETE. Limitar la salida a 300.000 bytes. Si la API está ausente o la generación falla, usar el original hasta que llegue la TN de FS. La TN local sirve al dueño y se reemplaza por la de FS cuando esté disponible para el mismo ID.

**Aceptación.** El nuevo avatar aparece al completar el PUT, sin toast de demora. Un rechazo inicia la recuperación del avatar vigente desde US. El candidato solo aparece en la cuenta propietaria y la caché guarda como máximo cinco cuentas con una pareja de archivos por cuenta.

## Fase 3 · Aviso propio y polling distendido

**Problema.** Los avisos ajenos y el refresco a cinco minutos generan tráfico por perfiles que pueden tolerar una vigencia mayor.

**Propuesta.** Aceptar thumbnail-refresh solo para la cuenta activa. Actualizar los avatares ajenos visibles cada tres horas y al recargar la página. Usar la caché de bytes mientras se recuperan datos vigentes.

- [x] **B3.1** Ampliar ThumbnailReconciliation.test.ts, RealtimeCommandPipeline.test.ts y HttpPublicProfileRepository.test.tsx. Con reloj falso, verificar cero consultas a cinco minutos, una consulta a tres horas, recarga explícita con caché caliente, primer acceso sin caché, deduplicación de vistas, reconexión sin ráfagas, y datos de recorte y color actualizados.
- [x] **B3.2** En _layout.tsx y ThumbnailRefreshCommand.ts, descartar avisos de otro username antes de disparar I/O. Correlacionar el uploadId con el candidato y consultar el estado autorizado. Un aviso propio sin candidato permite refrescar el avatar confirmado desde US. Un aviso compatible sin ID solo adelanta la lectura autorizada. Un aviso duplicado o atrasado no desplaza el candidato más nuevo.
- [x] **B3.3** Cambiar ThumbnailReconciliation a tres horas, con interés por perfiles visibles y concurrencia acotada. Evitar dos pollers para el propio avatar. Al reconectar y retomar primer plano, procesar solo los vencidos. Al recargar explícitamente la página, hacer una lectura inicial de los perfiles visibles y deduplicarla. Mantener el timer independiente de PeriodicEventDispatcher para suscripciones.
- [x] **B3.4** Reusar HttpAvatarThumbnailRepository, HttpPublicProfileRepository y el catálogo de perfiles. Descargar la URL al recibirla, conservar bytes locales y aplicar recorte y fallback aunque el ID coincida. Una TN nula se interpreta junto con el ID vigente. Usar el original visible mientras se genera la TN local o mientras se descarga la TN confirmada. Actualizar [arquitectura](../architecture.md), [convenciones de caché](../cache-conventions.md) y el catálogo de componentes si cambian exports.
- [ ] **NB3.5** Medir consultas, descargas y avisos por cuenta antes y después. Evaluar omitir redescargas para un mismo ID cuando se pueda garantizar que los bytes están vigentes y siguen aplicándose los metadatos nuevos.

**Aceptación.** El dueño conserva el aviso inmediato. Los terceros ven cambios al recargar o al vencer el intervalo, sin depender de avisos ajenos.

**Verificación.** La suite completa pasó en WSL. Los casos de F3 cubren
avisos ajenos descartados antes de I/O, compatibilidad con avisos propios
sin ID, recarga, deduplicación y polling de terceros a tres horas.

## Fase 4 · Integración y despliegue

- [ ] **B4.1** Verificar POST, PUT, GET de intento privado y GET de avatar/TN por Gateway con el dueño y otra cuenta. Cubrir 403 para no propietarios, 404 de intento inexistente, TN nula y firma caducada. Confirmar en el entorno de integración que US y FS tienen habilitado el flujo de TN. Se reutilizan los contratos actuales de US, FS y Gateway.
- [ ] **B4.2** Desplegar primero el frontend con el filtro por propietario y después el cambio de audiencia de MS. Mantener el frame compatible mientras se actualizan clientes y réplicas. En rollback, el cliente anterior debe poder ignorar los datos nuevos de candidato en disco. Revertir MS restaura la distribución ajena mientras haya réplicas de la versión anterior.
- [ ] **B4.3** Ejecutar npm run check en WSL con nvm y Node 22 al implementar. Probar integración con dos cuentas y el dueño en dos sesiones, aviso perdido, TN posterior, rechazo autoritativo tras un prechequeo exitoso, recarga y retorno de segundo plano. Verificar selección, preview y fallback en web, Android e iOS, y regresión de presencia, voz y mensajes.

## Verificaciones pendientes para implementar

- Verificar la política pública de carga contra la revisión activa de FS en cada entorno antes de habilitar el prechequeo de dimensiones y área.
- Comprobar que el prototipo de TN local funciona en el build de web y en Android/iOS antes de incorporar la dependencia al cliente. [Expo ImageManipulator SDK 57](https://docs.expo.dev/versions/v57.0.0/sdk/imagemanipulator/) · [OffscreenCanvas](https://developer.mozilla.org/en-US/docs/Web/API/OffscreenCanvas).
