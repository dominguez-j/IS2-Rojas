# Consultar, eliminar y personalizar el avatar

Esta guía explica el GET y DELETE del avatar y cómo se relacionan con los intentos
de carga, el color de fallback y el broker. Para seguir la carga y la validación
desde el principio, ver [AVATAR_FLOW.md](AVATAR_FLOW.md).

## Rutas disponibles

Todas las rutas parten de `/api/v1/users/profiles/{username}` y requieren
autenticación. Solo el propietario puede cargar, eliminar, cambiar el color y
consultar sus intentos. Otros usuarios autenticados pueden consultar su avatar.

| Operación | Ruta relativa | Respuesta |
|---|---|---|
| Pedir permiso para cargar | `POST /avatar` | `200`: identificador del intento, URL PUT, vencimiento y headers obligatorios. |
| Obtener avatar y color | `GET /avatar` | `200`: `uploadId`, `url`, `expiresAt`, `fallbackColor`, `crop`. |
| Obtener miniatura | `GET /avatar/thumbnail` | `200`: `uploadId`, `url`, `expiresAt`, `width`, `height`, `crop`, `fallbackColor`; los campos de imagen son `null` si aún no hay miniatura servible. |
| Editar el recorte vigente | `PATCH` del perfil | `200`. Grupo `avatarCrop` completo con `uploadId`; ver [recorte visual](AVATAR_CROP.md). |
| Eliminar el avatar | `DELETE /avatar` | `204`, incluso si ya estaba eliminado. |
| Cambiar el color | `PATCH /avatar` | `204`. Body: `{"fallbackColor":"#AB12EF"}`. |
| Consultar un intento | `GET /avatar/attempts/{uploadId}` | `200`: estado, motivo y plazos del intento. |

## GET: obtener la imagen actual

1. Users-service comprueba que exista un usuario y perfil activos y que el
   solicitante esté autenticado.
2. Busca el intento con estado `VALID`. Hay como máximo uno por usuario: es el
   avatar seleccionado entre las cargas aprobadas, según el orden de solicitud.
3. Si existe, toma el bucket, nombre y generación del objeto validado guardados
   en la base. Una generación identifica una versión exacta del archivo.
4. Genera una URL firmada GET por cinco minutos y la devuelve junto con su
   vencimiento, el identificador del intento y el color de fallback.
5. El cliente descarga directamente desde GCS. Los bytes no pasan por users-service.

El GET no elige simplemente el último intento: uno nuevo pendiente o rechazado no
desplaza al avatar vigente. Tampoco entrega archivos del bucket pendiente.

Si no encuentra ningún `VALID`, devuelve `200` con esta forma:

```json
{
  "uploadId": null,
  "url": null,
  "expiresAt": null,
  "fallbackColor": "#5865F2",
  "crop": null
}
```

La URL es `null`, no una cadena vacía. El cliente puede dibujar su avatar de
fallback usando el color. El GET no consume ni publica mensajes: inbox y outbox
no intervienen en esta consulta. La respuesta usa `Cache-Control: no-store`.

## GET: obtener la miniatura del avatar vigente

`GET /avatar/thumbnail` tiene la misma autorización y el mismo `404` que
`GET /avatar`. Solo firma la miniatura del avatar `VALID` actual y nunca firma el
original y la miniatura juntos. La URL de la miniatura vence en cinco minutos como
máximo y se sirve desde el bucket validado.

| Situación | Respuesta `200` |
|---|---|
| No hay avatar vigente | `uploadId`, `crop`, `url` y dimensiones en `null`; se conserva `fallbackColor`. |
| Hay avatar vigente sin miniatura terminal, fallida o invalidada | `uploadId` y `crop` del avatar; `url`, `expiresAt`, `width` y `height` en `null`; se conserva `fallbackColor`. |
| Hay miniatura `AVAILABLE` del avatar vigente | Se agregan `url`, `expiresAt`, `width` y `height`; `crop` y `fallbackColor` se conservan. |

Si la firma falla, la respuesta es `503` sin detalles de credenciales. Qué se
considera una miniatura servible y cómo se invalida está en
[AVATAR_THUMBNAILS.md](AVATAR_THUMBNAILS.md).

## DELETE: retirar la imagen y cancelar cargas anteriores

DELETE sí modifica registros de intentos existentes. No agrega un nuevo intento
que represente una baja, ni hace que GET busque una baja entre los registros.

| Registro existente | Resultado del DELETE |
|---|---|
| Avatar vigente (`VALID`) | Pasa a `EXPIRED`, con motivo `REMOVED`. |
| Intentos pendientes (`UNCONFIRMED`) | Pasan a `EXPIRED`, con motivo `REMOVED`. |
| Intentos ya expirados o rechazados | Conservan su estado y motivo. |
| Miniatura de cualquier carga del propietario | Pasa a `INVALIDATED`; la fila se conserva para auditoría y no se sirve. |

`REJECTED` se reserva para archivos que el worker determina que son inválidos.
Eliminar una imagen aprobada no cambia su resultado de validación: cambia su
estado como avatar vigente y conserva la referencia al archivo para limpiarlo.

Además, se guarda `removedThroughSequence` en `avatar_settings`. Significa:
**quedan canceladas las solicitudes hasta este número**. Esto protege también
contra resultados tardíos de intentos que ya habían expirado antes del DELETE.
No es un historial de bajas; es una marca por usuario que se actualiza.

Por ejemplo, A está vigente y B está pendiente. Al eliminar, ambas pasan a
`EXPIRED/REMOVED`. Se solicita su baja aunque todavía no se conozcan generaciones. Si después llega la aprobación de B, no se convierte en avatar:
se registra el resultado y se solicita limpiar sus archivos. Una solicitud C
creada después del DELETE sí puede aprobarse normalmente.

El bloqueo del usuario ordena DELETE, registro de solicitudes y procesamiento de
resultados concurrentes. Los cambios de estado, la marca de eliminación y el
pedidos de limpieza de cada carga afectada se guardan en una sola transacción. Si
falla el guardado del outbox, se revierte la eliminación completa.

Después del DELETE, GET no encuentra un `VALID` y devuelve el fallback. Repetir
DELETE devuelve `204` sin duplicar el pedido de limpieza del avatar retirado.

## Cuándo se borra de GCS: outbox y broker

La referencia deja de estar vigente al guardar DELETE, pero el archivo se borra
asincrónicamente. Users-service guarda el pedido en el outbox; el publicador lo
envía a `avatar.commands` con routing key `avatar.delete.v3`. BIS
admite el pedido y, desde not_before, instala marcadores y limpia las generaciones autorizadas. `204` confirma la
operación local, no que GCS haya terminado de borrar el objeto.

La baja permanece pendiente hasta que el servicio de imágenes confirma la limpieza de la familia del upload. Sin respuesta, se solicita otro ciclo por defecto cada 24 horas desde el más
tardío entre `not_before` y publicación confirmada. Esto no cambia el resultado
del GET ni vuelve a activar el avatar eliminado.

Un intento cancelado sin resultado solicita su baja inmediatamente por upload_id,
sin esperar generaciones. BIS descubre y limpia su familia de objetos cuando llega
not_before. Si después llega una validación, se conserva para auditoría sin restaurar
el avatar ni duplicar la obligación de limpieza. No depende de recibir ese resultado
para poder limpiar los archivos.

Una URL de descarga ya entregada puede seguir funcionando hasta su vencimiento
o la eliminación física del objeto. DELETE no revoca firmas emitidas anteriormente.
El contrato de limpieza y su plazo `not_before` están en
[AVATAR_EVENTS.md](AVATAR_EVENTS.md).

## Color por usuario y seguimiento de intentos

El color elegido se guarda en `avatar_settings` y se conserva al eliminar o
reemplazar la imagen. PATCH acepta `#RRGGBB` y lo normaliza a mayúsculas. Si el
usuario no eligió uno, se usa `AVATAR_DEFAULT_FALLBACK_COLOR`, inicialmente
`#5865F2`. GET siempre incluye ese color, incluso cuando hay una imagen vigente.

El POST entrega `uploadId`. Después del PUT a GCS, el propietario puede consultar
`GET /avatar/attempts/{uploadId}` para conocer el estado, motivo, fecha de solicitud,
vencimiento de la URL y plazo de confirmación. Los estados son `UNCONFIRMED`,
`VALID`, `EXPIRED` y `REJECTED`. `REMOVED` identifica una eliminación solicitada;
`NO_CONFIRMATION` indica que venció la espera del resultado. El éxito del PUT a
GCS por sí solo no significa que el avatar fue aprobado.

Los perfiles inexistentes o inactivos y los intentos que no pertenecen al perfil
devuelven `404`. Acceder a operaciones privadas de otro propietario devuelve
`403`; colores inválidos, `422`; un fallo temporal al firmar, `503` sin detalles
de credenciales. Sin autenticación, la respuesta es `401`.

## Dónde seguirlo en el código

Las rutas son relativas a `src/main/java/com/discordia/user`:

| Responsabilidad | Archivo o paquete |
|---|---|
| Comprobar acceso | `application/service/AvatarProfileAccessImpl.java` |
| Consultar y firmar descarga | `application/query/getavatar/` y `adapter/out/storage/GcsSignedUrlProvider.java` |
| Consultar y firmar miniatura | `application/query/getavatarthumbnail/` |
| Procesar evento de miniatura | `application/command/processavatarthumbnail/` |
| Invalidar miniaturas | `application/service/avatar/AvatarThumbnailInvalidator.java` |
| Eliminar y cancelar intentos | `application/command/deleteavatar/` |
| Guardar color y marca de eliminación | `domain/model/AvatarSettings.java` y `domain/port/out/AvatarSettingsRepositoryPort.java` |
| Impedir restauraciones tardías | `application/command/processavatarvalidation/` |
| Cambiar color | `application/command/updateavatarcolor/` |
| Consultar intento | `application/query/getavatarattempt/` |
| Aplicar transacciones | `configuration/transactionalWrappers/avatar/` |

La decisión está documentada en el [ADR 0005](adr/0005-avatar-read-delete-fallback.md).
BIS recibe eventos GCS por Pub/Sub y ejecuta validación y bajas; verificar su despliegue
junto con la topología de LavinMQ. La baja lógica del propietario conserva sus imágenes.

## Tests y contrato versionado

Los tests comparten contextos de Spring. `src/test/resources/spring.properties`
desactiva su pausa automática para evitar que, al reanudarlos, el registro de
Rabbit inicie consumidores que tienen `autoStartup=false`. Se conserva el test
que comprueba que el consumidor permanezca detenido; la configuración solo
afecta a tests. Ver [pausa de contextos en Spring 7](https://docs.spring.io/spring-framework/reference/testing/testcontext-framework/ctx-management/context-pausing.html).

Al modificar rutas o DTO públicos, regenerar la especificación versionada:

```bash
./mvnw -Djacoco.skip=true -Dtest=OpenApiSpecificationExportIntegrationTest -Dopenapi.output=docs/openapi/openapi.json test
```

El job de contratos compara ese archivo con el generado desde los controllers.
Agregar endpoints requiere actualizar el archivo; no implica por sí solo un
cambio incompatible con clientes existentes.

Schemathesis inicia `ContractTestApplication` con `spring-boot:test-run` y el perfil
`contract`. Mantiene la configuración principal, PostgreSQL, autenticación y
casos de uso reales; sustituye únicamente `SignedUrlProvider` por una fixture
de `src/test/java`. Sus URLs de `storage.example.test` no autorizan operaciones
reales. Así se prueba también el POST exitoso sin credenciales ni llamadas a Google.
La fixture no se incluye en el JAR de producción y no se habilita en otros tests.
La firma real se verifica por separado en los tests de `GcsSignedUrlProvider`.

El OpenAPI distingue respuestas vacías (`401` y `204`) de errores JSON
`ProblemDetail`. Los campos de imagen ausente y el motivo opcional del intento
admiten `null` explícitamente en OpenAPI 3.1.
