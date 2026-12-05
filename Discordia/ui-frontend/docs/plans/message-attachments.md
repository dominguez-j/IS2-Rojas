# Plan de adjuntos de mensajes en el frontend

**Rama** `feat/JIRA-369-carga-de-archivos`. La base de despliegue web es
`chore/migracion-netlify`. El alcance es el cliente universal para DM y canales.
El compositor `MessageInput` es común a ambos. Un mensaje admite un solo archivo.

## Contratos y precondiciones

| Dependencia | Garantía requerida |
| --- | --- |
| MS / WebSocket | `attachment.prepare` recibe `requestId`, `filename` y exactamente uno de `channelId` o `recipientUsername`. `attachment.prepared` devuelve el mismo `requestId`, `uploadId`, `method`, `url`, `headers` y `expiresAt`. Reusar `requestId` para reintentar la misma preparación y generar otro si venció la URL. |
| MS / envío de mensajes | `message.send` y `dm.send` admiten `attachmentUploadId` y `content: ""` cuando hay adjunto. El ACK, evento e historial pueden incluir `attachment: {uploadId, filename?, status: "pending" \| "confirmed"}`. El texto y el adjunto pueden coexistir. Los mensajes borrados omiten el adjunto. |
| FS / GCS | Archivo entre 1 y 30.000.000 bytes inclusive. El `PUT` firmado dura siete minutos y recibe los bytes y cabeceras devueltos en la preparación. El bucket necesita CORS para el origen oficial y el origen de pruebas web, incluyendo las cabeceras firmadas. Los permisos y validación de FS son definitivos. |
| Estado bajo demanda | `attachment.check` correlaciona con `requestId` y recibe `uploadId` y, para lectores, `messageId`. `attachment.status` responde `pending`, `confirmed` o `closed`. Un `412` en el PUT exige consultar el estado de la reserva antes de decidir si se repite. |
| Gateway / FS | `GET /api/v1/attachments/{uploadId}/download` autenticado. FS devuelve `{url, expires_in}`, `409 UPLOAD_PENDING`, `403 FORBIDDEN`, `404 NOT_FOUND` o `503 DOWNLOAD_UNAVAILABLE`. El acceso efectivo se verifica en FS y la URL dura cinco minutos. Verificar el despliegue de la ruta y la identidad de Gateway ante FS antes de validar descargas reales. |

Contratos comprobados en los checkouts de MS y FS. El estado de flags, CORS,
conexión del Gateway y permisos en los despliegues es una precondición de la
prueba real. La aplicación llama a MS y FS por Gateway. El PUT firmado se hace a
GCS directamente, sin JWT del usuario.

## F1 · Seleccionar y validar un archivo

**Problema.** El compositor usa un selector de fotos y vídeos y permite acumular
varios. Un archivo inválido debe quedar visible para que el usuario entienda cómo
corregirlo y se debe poder quitar sin perder el texto.

**Propuesta.** Reutilizar `MessageInput`, `useAttachmentPicker` y
`AttachmentList`. Elegir un archivo con el selector del sistema. La vista previa
encima del compositor muestra icono, nombre truncado, quitar y estado de
validación. La tarea de validación se resuelve tras renderizar el estado inicial
y usa metadatos. Un borrador inválido o en validación bloquea la acción de enviar.
Hasta F2, el control conserva un aviso explícito de que la carga todavía no está
conectada.

- [x] **B · 1.1 · Casos de selección.** Escribir pruebas de un único archivo, cancelación
  sin perder la selección, sustitución, retiro y fallo del selector.
- [x] **B · 1.2 · Modelo y validación.** Usar nombre y `size` del selector, permitir
  1–30.000.000 bytes, validar nombre sin rutas ni controles, máximo 255 puntos de
  código. Mostrar problemas en lista. Tamaño desconocido impide preparar la carga.
  Cubrir límites, nombre largo y selección retirada durante la validación.
- [x] **B · 1.3 · Selector y compositor.** Usar Expo DocumentPicker con selección
  única y acceso a los bytes en nativo. En web conservar el `File` sin convertirlo
  a base64. Colocar `attachFile` después de emoji, accesible como «Adjuntar
  archivo», con tooltip sobre el botón en hover/foco. Quitar el archivo por teclado
  y toque, y llevar la razón de bloqueo a lectores de pantalla. Probar en canal y DM.
- [x] **B · 1.4 · Aislar el borrador por destino.** Limpiar selección y validación
  pendiente si cambia canal o interlocutor, manteniendo el texto que administra
  la pantalla. Verificar que una selección tardía no se aplique al nuevo destino.
- [ ] **NB · 1.5 · Última ubicación.** Usar la ubicación sugerida por el selector del
  sistema. Evaluar `showOpenFilePicker` con un `id` estable y
  `startIn: "desktop"` en navegadores compatibles, con fallback al selector estándar.
  El navegador y el dispositivo administran las ubicaciones disponibles. Evitar
  guardar rutas locales en `localStorage` y conservar el selector nativo en móvil.

`colors.card` para la vista previa, `colors.textPrimary` y `colors.textMuted`
para contenido y estados, `colors.accent` para foco y el color semántico de error
del design system para validación. Usar `spacing` y `radii` existentes.
Validación y errores deben ser legibles en pantalla táctil sin hover.

**Verificación F1.** `MessageAttachmentInput.test.tsx` cubre límites, cancelación,
reemplazo, fallo del selector, resultado tardío y retirada durante la validación.
`MessageInput.test.tsx` y `DmConversationPanel.test.tsx` comprueban el compositor
común. Queda la prueba manual del diálogo y el foco en navegadores y dispositivos.
La mejora de última ubicación (1.5) se difiere. El selector del sistema conserva
el comportamiento de la plataforma hasta esa evaluación. Una APK de esta fase
requiere recompilar por el módulo nativo de DocumentPicker.

## F2 · Preparar y vincular el archivo a un mensaje

**Problema.** El envío actual por WebSocket solo transporta texto, y un mensaje
de archivo necesita vincular una reserva de MS.

**Propuesta.** Extender los frames en `packages/contracts` y la correlación en
`MessagingSocket`. En `useMessagesViewModel` y `useDirectMessages`, coordinar
`attachment.prepare` → `attachment.prepared` → envío con `attachmentUploadId`.
Mantener un mismo nonce por envío hasta confirmar resultado.

- [x] **B · 2.1 · Pruebas de protocolo.** Cubrir DM, canal, solo texto, texto con archivo,
  solo archivo y borrador vacío. Cubrir error, timeout, desconexión y respuesta de
  otro `requestId`.
- [x] **B · 2.2 · Frames y DTOs.** Tipar la preparación, sus respuestas y el adjunto opcional
  de mensajes, historial y eventos en los adaptadores existentes. Centralizar códigos de
  error y validar respuestas antes de usarlas.
- [x] **B · 2.3 · Orquestación.** Reservar al enviar, preservar texto y archivo ante un
  rechazo y evitar solicitudes duplicadas por pulsación doble. Limpiar el borrador
  al recibir el ACK que confirma el vínculo. En la implementación integrar F3 antes
  de habilitar el envío con archivo para usuarios.

**Verificación F2.** El socket correlaciona la reserva por requestId y el envío
por nonce. Un reintento de la misma operación reutiliza ambos identificadores.
La URL firmada y sus cabeceras quedan en la reserva que devuelve el repositorio.
El historial y la caché reciben solo los metadatos del adjunto. Los ViewModels
conservan el borrador ante rechazo y solo limpian el texto que corresponde al ACK,
sin sobrescribir cambios posteriores.

Los tests cubren DM y canal, archivo sin texto, texto con archivo, preparación
vencida o inválida, error correlacionado, desconexión, reintento y compatibilidad
con mensajes de texto. F3 conectará el compositor con estos ViewModels y la
transferencia a GCS antes de habilitar el envío de archivos.

## F3 · Transferir bytes a GCS y recuperar fallos

**Problema.** Vincular una reserva no transfiere el archivo. La transferencia
puede expirar o perder su respuesta mientras el mensaje ya es visible.

**Propuesta.** Encapsular la transferencia en la capa data detrás de un puerto
compartido. Usar `File` en web y los bytes de la URI local en nativo. Conservar
el estado del intento mientras el usuario cambia de chat.

- [x] **B · 3.1 · Casos de transferencia.** Probar éxito y error de PUT, vencimiento,
  desconexión, cancelación y `412`. Verificar que la URL y cabeceras firmadas se
  consumen tal como llegan y que nunca se reenvía el JWT de Discordia al bucket.
- [x] **B · 3.2 · Transferencia.** Tras el ACK del mensaje, enviar los bytes del
  archivo sin multipart y mostrar fallo de carga con recuperación del mismo
  intento según contrato. Una respuesta exitosa de GCS mantiene el estado visual
  pendiente hasta la confirmación de MS/FS.
- [x] **B · 3.3 · Recuperación.** Ante `412`, consultar `attachment.check` y
  distinguir confirmado, pendiente y cerrado. Si la URL vence, comprobar si MS
  puede renovar esa misma reserva. Si exige un nuevo `uploadId`, acordar el
  comportamiento para el mensaje ya vinculado antes de reintentar.

**Verificación F3.** Los dos compositores usan el coordinador de Home. El intento
se mantiene por canal o por destinatario de DM, aun si una conversación provisional
recibe su ID definitivo. El PUT sale después del ACK y usa el File de web o el
archivo de caché nativo. La URL firmada y las cabeceras viven en memoria por
intento. El transporte solo acepta el origen de GCS que usa el firmador de FS.

Si se corta la red o falla transitoriamente el PUT, se puede repetir la carga con
la misma reserva. Ante 412 se consulta el estado en MS. Pendiente habilita otra
comprobación manual, confirmado cierra el intento y cerrado informa que se debe
compartir el archivo en un mensaje nuevo. Un PUT exitoso avisa que la carga queda
pendiente de confirmación de MS y FS. Cancelar detiene el intento local. Cambiar de
sesión cancela sus cargas y descarta resultados tardíos.

FS conserva el vencimiento original al reintentar una preparación con la misma
clave, y MS exige que un envío repetido mantenga el adjunto vinculado. Por eso, si
vence la URL después del ACK, se verifica el estado y se conserva el vínculo. Una
reserva nueva para compartir el archivo requiere un mensaje nuevo e intención
explícita de la persona usuaria. Si el ACK se perdió y la reserva vence, el
compositor pide revisar si el mensaje ya aparece antes de reenviarlo.

Las pruebas automatizadas usan GCS y WebSocket simulados. El PUT contra el bucket
real y su CORS, la comprobación física en Android y el recorrido con descarga
quedan para la prueba de integración de F4.

## F4 · Mostrar el adjunto y descargarlo con autorización

**Problema.** El mensaje puede verse antes de que el archivo esté disponible.
El destinatario debe poder identificarlo y solicitar su descarga.

**Propuesta.** Extender `MessageList` y sus modelos para renderizar icono y nombre
encima del texto. Usar «Archivo adjunto» si falta `filename`. El nombre es un
control accesible subrayado con acento, foco, hover y presión táctil.

- [x] **B · 4.1 · Render y contrato.** Probar adjuntos pendientes y confirmados, mensajes
  de solo archivo, nombres faltantes, mensajes borrados y actualización desde
  historial o WebSocket.
- [x] **B · 4.2 · Descarga autorizada.** Incorporar la ruta a
  `packages/api-client/src/endpoints.ts` y consumirla con el cliente autenticado.
  Abrir la URL firmada inmediatamente en el navegador o sistema, sin persistirla.
  Un `409 UPLOAD_PENDING` muestra «El archivo todavía no está disponible. Volvé
  a intentar en unos minutos». Diferenciar permiso, archivo eliminado y fallo
  transitorio.
- [ ] **B · 4.3 · Prueba de punta a punta.** Verificar DM y canal en web y Android,
  copia antes y después de confirmación, descarga autorizada y denegada, y sesión
  y borrado mientras el mensaje está abierto. La imagen activa de Gateway todavía
  no declara la ruta de adjuntos. FS tiene habilitada la descarga. Antes de esta
  prueba, incorporar la ruta general de FS a Gateway y configurar la invocación
  autenticada con la identidad que espera FS.
- [ ] **NB · 4.4 · Disponibilidad proactiva.** Evaluar feedback con estado actualizado
  cuando llegue confirmación a MS. Evitar polling continuo del historial o de FS.

**Verificación F4.** La lista compartida muestra el archivo de un DM o canal con
su nombre o «Archivo adjunto». El enlace consulta por Gateway en cada apertura,
incluso cuando la copia local figura pendiente. El frontend aborta la solicitud
si se retira la fila mientras espera. En web usa la descarga firmada por FS con
Content-Disposition: attachment. En nativo abre la URL en el sistema. La URL se
valida para el origen de GCS y queda en memoria solo durante la acción de descarga.

Las pruebas automatizadas cubren el render y el enlace, el toast de pendiente
desde Home, el permiso denegado, el archivo retirado, los errores transitorios
y de sesión, la cancelación al borrar y la apertura por plataforma. La
comprobación de punta a punta contra los servicios desplegados permanece en 4.3.
