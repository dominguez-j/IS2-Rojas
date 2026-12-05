# ADR 0010 · URLs de avatar por HTTP interno

Estado: aceptado. Implementado con activación apagada por defecto.

## Contexto

El servicio de perfiles se ejecuta en Azure Container Apps y FS en Cloud Run. El
cliente necesita una URL firmada para subir o descargar un avatar dentro de la
misma petición. Un comando asíncrono requeriría correlacionar una espera o
agregar un paso al protocolo; la firma local en Azure exigiría credenciales
Google en el servicio de perfiles.

## Decisión

FS expone tres rutas HTTP internas:

- `POST /internal/v1/avatar-uploads`
- `POST /internal/v1/avatar-downloads`
- `POST /internal/v1/avatar-thumbnail-downloads`

El servicio de perfiles presenta un ID token de Google con audiencia de FS. Cloud
Run valida la invocación y FS valida firma, emisor, audiencia, vigencia y sujeto.
La reserva de carga usa `Idempotency-Key` y conserva dueño, MIME, objeto y
vencimiento. Las descargas reciben `object` y `generation`; FS firma la generación
exacta en el bucket validado y no consulta la última versión de la clave.

Esta es una excepción acotada a la [política async-first](0002-service-boundaries.md).
Los resultados de validación, miniatura y baja siguen viajando por LavinMQ.

## Alternativas

- **Comando y evento de respuesta:** agrega correlación, espera y un estado
  intermedio al protocolo. Se descarta para la firma puntual.
- **Firma local en Azure:** requiere credenciales Google de larga duración o una
  federación adicional y mantiene dos firmantes. Se conserva solo como modo de
  convivencia hasta el corte.
- **Proxy de bytes por FS:** contradice la carga y descarga directas a GCS y
  aumenta latencia y costo.

## Consecuencias

La disponibilidad de la preparación y de los GET firmados depende de FS. El salto
entre nubes agrega latencia y costo por petición. Una URL ya emitida conserva su
vigencia aunque el avatar se elimine después. No se persisten URLs ni tokens. La
tabla `avatar_upload_reservation` conserva las reservas; una reserva sin PUT no
crea trabajo de validación. La activación requiere identidad, permisos IAM y CORS
verificados en el entorno destino.

Ver el [contrato](../../contracts/AVATAR_URLS.md) y la
[configuración](../detailed/CONFIGURATION.md#urls-de-avatar).
