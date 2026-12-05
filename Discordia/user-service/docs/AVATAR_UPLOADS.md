# Carga directa de avatares a GCS

## Alcance

Para entender el recorrido completo sin empezar por los contratos técnicos, ver
[El flujo de avatar, paso a paso](AVATAR_FLOW.md).

Se implementa el flujo de carga de imágenes al proveedor de almacenamiento. Se utiliza Google Cloud Storage con dos buckets: uno para imágenes pendientes de comprobación y otro para imágenes validadas.

## Configuración

La inyección por constructor y los defaults centralizados se explican en
[CONFIGURATION_VAULTS.md](CONFIGURATION_VAULTS.md).

Variables obligatorias en el runtime de users-service mientras use el firmante
local:

```dotenv
GCS_PENDING_BUCKET=nombre-del-bucket-pendientes
GCS_VALIDATED_BUCKET=nombre-del-bucket-validados
GCS_SIGNER_SERVICE_ACCOUNT=cuenta-firmante@proyecto.iam.gserviceaccount.com
```

Los nombres son nombres de bucket sin `gs://`. Se requiere una cuenta de servicio con acceso a cada bucket y permiso de generar URL's firmadas (`signBlob`).

Con la firma delegada en FS, esas variables pertenecen solo al firmante local y
no se exigen en modo remoto. El dominio conserva el `pending_bucket` y el
`validated_bucket` persistidos en cada intento, pero no compara el bucket de
destino de una aprobación con una variable de entorno. Ver
[el modelo de datos](plans/AVATAR_SIGNING_ERD.md).

### Modo local de desarrollo

`AVATAR_LOCAL_ENABLED=true` permite probar todo el flujo de avatares sin GCS,
sin Files Service y sin BIS. El firmante devuelve URLs del propio User Service;
al terminar el PUT, el servicio simula la validación, guarda el original y genera
una miniatura local.

```dotenv
AVATAR_LOCAL_ENABLED=true
AVATAR_LOCAL_STORAGE_DIR=/app/avatar-data
AVATAR_LOCAL_PUBLIC_BASE_URL=http://localhost:8082
AVATAR_LOCAL_CORS_ORIGINS=http://localhost:8081
AVATAR_LOCAL_MAX_BYTES=5000000
AVATAR_THUMBNAIL_ENABLED=true
AVATAR_LISTENER_ENABLED=false
AVATAR_EXPIRATION_ENABLED=false
AVATAR_OUTBOX_ENABLED=false
```

`AVATAR_LOCAL_PUBLIC_BASE_URL` debe ser alcanzable desde el navegador o la app:
usar `http://localhost:8082` para web en la misma máquina o la IP de la máquina
para Expo en un teléfono. `AVATAR_LOCAL_CORS_ORIGINS` acepta una lista separada
por comas.

Este modo es exclusivo de desarrollo. Las rutas locales son públicas, no
persisten URLs firmadas y no reemplazan la validación real de BIS. El compose
local ya trae esta configuración.

### Firma remota en Files Service

`AVATAR_SIGNING_MODE=files-service` reemplaza el firmante local por el cliente
interno de FS. El valor por defecto sigue siendo `local`.

Variables del cliente:

```dotenv
AVATAR_SIGNING_MODE=files-service
FILES_SERVICE_URI=https://files-service.example
FILES_SERVICE_AUDIENCE=https://files-service.example
FILES_SERVICE_CONNECT_TIMEOUT=PT2S
FILES_SERVICE_REQUEST_TIMEOUT=PT5S
FILES_SERVICE_UPLOAD_ATTEMPTS=2
```

Variables de la federación Azure → GCP:

```dotenv
AZURE_MANAGED_IDENTITY_CLIENT_ID=
AZURE_FEDERATED_TOKEN_RESOURCE=api://AzureADTokenExchange
GCP_WORKLOAD_IDENTITY_PROVIDER=//iam.googleapis.com/projects/.../locations/global/workloadIdentityPools/.../providers/...
GCP_SERVICE_ACCOUNT=user-service@example.iam.gserviceaccount.com
IDENTITY_ENDPOINT=
IDENTITY_HEADER=
FEDERATED_IDENTITY_REQUEST_TIMEOUT=PT5S
```

`IDENTITY_ENDPOINT` e `IDENTITY_HEADER` los inyecta Azure Container Apps para la
identidad administrada. El token se cachea por audiencia y se renueva antes de
vencer. La llamada a FS envía el mismo ID token en `Authorization` y en
`X-Serverless-Authorization`: Cloud Run consume el segundo y FS valida el primero.
Si el modo remoto está activo y falta configuración, el servicio no arranca.
Las variables y las pruebas de sincronización Azure → GCP pendientes están en
[la guía de verificación](plans/AVATAR_SIGNING_REMOTE_VERIFICATION.md).

El contrato de la API queda documentado en OpenAPI. Como consideraciones:
- La imagen no puede pesar más de `5MB`.
- La imagen debe tener alguno de los siguientes formatos: `.png`, `.jpeg`, `.webp`.
- El procesamiento de la imagen es asincrónico y el usuario verá reflejado el cambio una vez consulte la imagen tras la actualización, evento que puede ser ocasionado por un reload del frontend o por un mensaje WebSocket.
- La URL firmada tiene validez por 5 minutos.
- Cada POST crea un intento independiente; el consumo de resultados de validación es idempotente.
- El POST admite `crop` opcional con dimensiones declaradas y círculo normalizado;
  se guarda por intento sin enviarlo a BIS ni GCS. Ver [recorte visual](AVATAR_CROP.md).

## Carga condicionada y cancelación

La URL autoriza PUT simple V4, no carga resumible. Enviar todos los headers
recibidos, incluido `x-goog-if-generation-match: 0`, que forma parte de la firma.
Cada carga usa otro UUID y nunca reutiliza una clave anterior.

El servicio de imágenes conserva marcadores vacíos permanentes en ambas claves
canceladas. Un PUT o copia tardía falla con 412. Consultar el estado del intento;
no intentar sobrescribir ni mostrar el marcador como imagen. Las descargas
siguen usando la generación aprobada; lifecycle debe conservar los marcadores.

## Intentos y confirmación

Cada URL se devuelve después de persistir su intento en PostgreSQL. Varios intentos
del mismo usuario pueden permanecer `UNCONFIRMED` a la vez. El único avatar `VALID`
es el intento más reciente entre los aprobados, según su secuencia de solicitud.
Una solicitud abandonada o rechazada no desplaza al avatar anterior.

`AVATAR_CONFIRMATION_GRACE` configura cuánto esperar después del vencimiento de la
URL para marcar un intento como `EXPIRED/NO_CONFIRMATION`; por defecto son 24 horas.
Esto no prolonga la URL de cinco minutos. Al vencer, el intento se cancela definitivamente
y se solicita su baja por upload_id. Una validación demorada queda como auditoría,
pero no lo convierte en avatar; el usuario debe solicitar una nueva carga. Los reemplazados llevan el motivo
`SUPERSEDED`, mientras que los archivos inválidos quedan `REJECTED`.

La [ADR 0008](adr/0008-avatar-upload-family-and-durable-outbox.md) define la regla vigente.
Ver [ADR 0003](adr/0003-avatar-upload-attempts.md) y [contratos del broker](AVATAR_EVENTS.md).

## CORS

Para admitir carga y descarga de imágenes hay que configurar el bucket. El objeto es el siguiente:

```json
[
  {
    "origin": ["https://tu-frontend.example"],
    "method": ["PUT"],
    "responseHeader": ["Content-Type"],
    "maxAgeSeconds": 3600
  }
]
```

Esto puede hacerse tanto con la Google CLI como desde la Console de Google Cloud.

## Fuentes

- [Headers XML de GCS](https://docs.cloud.google.com/storage/docs/xml-api/reference-headers)
- [Firma V4 en Java](https://docs.cloud.google.com/storage/docs/samples/storage-generate-upload-signed-url-v4)
- [Credenciales impersonadas](https://docs.cloud.google.com/java/docs/reference/google-auth-library/latest/com.google.auth.oauth2.ImpersonatedCredentials)
