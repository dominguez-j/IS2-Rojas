# Despliegue del API Gateway en Cloud Run

Cloud Run construye este repositorio con el `Dockerfile`, publica la imagen administrada por Google y crea una revisión nueva en cada despliegue. Ejecutar los comandos desde la raíz de `api-gateway-java`.

## 1. Preparar Google Cloud

```bash
gcloud auth login
gcloud config set project PROJECT_ID
gcloud services enable run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com secretmanager.googleapis.com
```

La identidad que despliega necesita permisos para Cloud Run, Cloud Build y para usar la cuenta de servicio del runtime.

## 2. Crear los secretos

Crear cada secreto una sola vez:

```bash
gcloud secrets create discordia-gateway-jwt --replication-policy=automatic
gcloud secrets create discordia-redis-url --replication-policy=automatic
gcloud secrets create discordia-internal-identity --replication-policy=automatic
gcloud secrets create discordia-rabbitmq-url --replication-policy=automatic
```

Agregar las versiones sin escribir sus valores en el repositorio ni en el historial de la terminal:

```bash
openssl rand -base64 48 | gcloud secrets versions add discordia-gateway-jwt --data-file=-

read -rsp "Redis URL: " DISCORDIA_REDIS_URL
printf '%s' "$DISCORDIA_REDIS_URL" | gcloud secrets versions add discordia-redis-url --data-file=-
unset DISCORDIA_REDIS_URL

read -rsp "RabbitMQ URL: " DISCORDIA_RABBITMQ_URL
printf '%s' "$DISCORDIA_RABBITMQ_URL" | gcloud secrets versions add discordia-rabbitmq-url --data-file=-
unset DISCORDIA_RABBITMQ_URL

openssl rand -base64 48 | gcloud secrets versions add discordia-internal-identity --data-file=-
```

`REDIS_URL` puede ser `rediss://usuario:password@host:puerto` para un proveedor accesible por Internet. Para Memorystore con IP privada, el servicio de Cloud Run también necesita Direct VPC egress o un Serverless VPC Access connector.

## 3. Configurar variables no sensibles

```bash
cp cloudrun.env.example.yaml cloudrun.env.yaml
```

Las URLs de users-service, servers-service y del gateway ya corresponden al proyecto desplegado en `us-central1`. Editar `cloudrun.env.yaml` para que `CORS_ALLOWED_ORIGINS` contenga el origen exacto del frontend web, sin path; para varios orígenes se usa una lista separada por comas. El archivo real está ignorado por Git.

Para actualizar únicamente los destinos de una instancia del gateway que ya está desplegada:

```bash
gcloud run services update api-gateway-java-git \
  --region us-central1 \
  --update-env-vars USERS_SERVICE_URI=https://users-service-404342316712.us-central1.run.app,SERVERS_SERVICE_URI=https://servers-service-404342316712.us-central1.run.app,USERS_IDENTITY_URI=https://users-service-404342316712.us-central1.run.app
```

Las URLs de users-service y servers-service deben ser alcanzables desde el gateway. La llamada
interna de identidad usa `INTERNAL_IDENTITY_SECRET` y las rutas de negocio conservan
`Authorization` para el JWT de Discordia.

Para el registro de instalaciones push, configurar `NOTIFICATIONS_SERVICE_URI` con la URL
del Cloud Run Service privado y `NOTIFICATIONS_CLOUD_RUN_IAM_ENABLED=true`. Otorgar
`roles/run.invoker` a la cuenta de runtime del Gateway sobre ese servicio. El Gateway
obtiene un ID token con esa URL como audiencia desde el servidor de metadatos y lo envía
en `X-Serverless-Authorization`. NS recibe el JWT del usuario en `Authorization`.
Se conservan `If-Match` y `ETag` para versionar el registro. Esta ruta no requiere un
secreto nuevo en el Gateway. [Autenticación entre servicios de Cloud Run](https://docs.cloud.google.com/run/docs/authenticating/service-to-service)

`BIS_SERVICE_URI` es el origen HTTPS de BIS. Configurar `BIS_DOWNLOAD_ROUTE_ENABLED=true`
para habilitar el proxy autenticado de `/api/v1/attachments/**`. La cuenta de servicio
del Gateway necesita permiso de invocación de Cloud Run sobre BIS. BIS valida la
identidad del Gateway y autoriza cada operación de adjuntos.

`MESSAGING_WS_URI` y `MESSAGING_SERVICE_URI` apuntan al servicio de mensajería cuando esté desplegado: el primero con esquema `wss://` (Spring Cloud Gateway lo exige para el proxy de WebSocket) y el segundo `https://` para el historial REST y las conversaciones directas (`/api/v1/conversations/**`). **Sin estas dos variables la revisión no arranca**, porque `application.yml` no les da valor por defecto. Cloud Run soporta WebSockets; tener varias instancias de messaging es seguro porque el routing con RabbitMQ entrega cada mensaje solo a las instancias con conexiones interesadas.

## 4. Cuenta de servicio del runtime

```bash
gcloud iam service-accounts create discordia-gateway --display-name="Discordia API Gateway"

gcloud secrets add-iam-policy-binding discordia-gateway-jwt \
  --member="serviceAccount:discordia-gateway@PROJECT_ID.iam.gserviceaccount.com" \
  --role="roles/secretmanager.secretAccessor"

gcloud secrets add-iam-policy-binding discordia-redis-url \
  --member="serviceAccount:discordia-gateway@PROJECT_ID.iam.gserviceaccount.com" \
  --role="roles/secretmanager.secretAccessor"

gcloud secrets add-iam-policy-binding discordia-internal-identity \
  --member="serviceAccount:discordia-gateway@PROJECT_ID.iam.gserviceaccount.com" \
  --role="roles/secretmanager.secretAccessor"

gcloud secrets add-iam-policy-binding discordia-rabbitmq-url \
  --member="serviceAccount:discordia-gateway@PROJECT_ID.iam.gserviceaccount.com" \
  --role="roles/secretmanager.secretAccessor"
```

La cuenta de servicio de `users-service` también debe poder leer
`discordia-internal-identity` e inyectarlo como `INTERNAL_IDENTITY_SECRET`.

## 5. Desplegar

```bash
gcloud run deploy discordia-gateway \
  --source . \
  --region REGION \
  --service-account discordia-gateway@PROJECT_ID.iam.gserviceaccount.com \
  --allow-unauthenticated \
  --port 8080 \
  --cpu 1 \
  --memory 512Mi \
  --min-instances 0 \
  --max-instances 10 \
  --concurrency 80 \
  --env-vars-file cloudrun.env.yaml \
  --set-secrets DISCORDIA_JWT_SECRET=discordia-gateway-jwt:1,REDIS_URL=discordia-redis-url:1,INTERNAL_IDENTITY_SECRET=discordia-internal-identity:1,RABBITMQ_URL=discordia-rabbitmq-url:1 \
  --startup-probe httpGet.path=/readyz,httpGet.port=8080,initialDelaySeconds=5,periodSeconds=5,failureThreshold=24 \
  --liveness-probe httpGet.path=/livez,httpGet.port=8080,periodSeconds=30,failureThreshold=3
```

Se usa una versión numérica de cada secreto para que una rotación no cambie instancias sin crear una revisión controlada. Ajustar el número en el próximo despliegue después de agregar una versión nueva.

El gateway es público porque lo consumen navegador y aplicación mobile; Spring Security protege las rutas de negocio. Cloud Run mostrará la URL al finalizar.

## 6. Verificar

```bash
curl -i https://GATEWAY_URL/livez
curl -i https://GATEWAY_URL/readyz
gcloud run services logs read discordia-gateway --region REGION --limit 50
```

Ambos endpoints de salud deben responder `200`. Después, configurar `EXPO_PUBLIC_API_URL` del frontend con `https://GATEWAY_URL` y volver a generar el frontend o la APK.
