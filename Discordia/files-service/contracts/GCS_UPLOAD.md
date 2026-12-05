# Carga finalizada en GCS

Google → FS mediante la suscripción Pub/Sub pull configurada para el bucket pendiente.
Formato recibido por el SDK: atributos y `data` de Pub/Sub; `data` es JSON de metadatos GCS.
Los nombres mostrados son ejemplos, no recursos creados por FS.

```json
{
  "attributes": {
    "eventType": "OBJECT_FINALIZE",
    "payloadFormat": "JSON_API_V1",
    "bucketId": "bucket-pendientes",
    "objectId": "pending/9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
    "objectGeneration": "123456789"
  },
  "data": {
    "bucket": "bucket-pendientes",
    "name": "pending/9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
    "generation": "123456789",
    "timeCreated": "2026-10-08T12:00:00Z"
  }
}
```

Precondiciones: tipo y formato indicados; bucket pendiente permitido; nombre
`pending/<upload_id>` para avatares, `pending/emojis/<upload_id>` para emojis o
`pending/server-icons/<upload_id>` para íconos de servidor,
con UUID, generación positiva y coincidencia de atributos y metadatos.
La carga corresponde a un intento previamente autorizado, con clave única.
Carga simple PUT V4; debe incluir la condición firmada `x-goog-if-generation-match: 0`.
Una carga nueva siempre usa otro UUID. Marcadores de bajas ocupan permanentemente
las claves canceladas: un PUT o una copia tardía debe fallar con 412.
El tamaño y MIME declarados no prueban validez: FS comprueba la generación y bytes reales.
El formato se verifica por firma, estructura y cabeceras, sin decodificar todos los píxeles.

Admisión: conservar inbox y tarea durable juntos y después ACK. El ACK no acredita
contenido válido ni procesamiento terminado. Una falla antes de confirmar la
admisión exige reentrega; una tarea admitida se recupera sin depender de Pub/Sub.

Procesamiento: validar de 1 a 5.000.000 bytes y contenido PNG/JPEG/WebP. Copiar la
aprobación a `avatars/<upload_id>`, `emojis/<upload_id>` o `server-icons/<upload_id>`
según la familia, con
creación exclusiva. Registrar resultado, inbox,
cierre de tarea y outbox juntos con reclamo vigente. El primer negativo concluyente
genera REJECTED. El servicio consumidor del resultado solicita la baja cuando corresponde.

Duplicado: identidad `(bucket, objeto, generación)`, aunque cambie el ID de Pub/Sub.
Puede repetirse validación concurrente; existe un solo resultado durable. Baja ya
admitida impide aprobar; una copia anterior que termine tarde se recupera y limpia.
La validación respeta esa marca; el consumo de bajas y limpieza están implementados
con marcadores permanentes en ambas claves. Las cargas y copias tardías no pueden
reemplazarlos con la condición de creación exclusiva acordada.
Error técnico de procesamiento: reintento durable de la tarea con backoff; al agotar
cinco fallos se conservan tarea e inbox sin fingir resultado ni reactivar por duplicados. Entrada ajena al bucket/tipo configurado se ignora
y confirma; una entrada malformada del flujo autorizado se registra como error,
se confirma para evitar bucles y no produce decisiones de contenido.
