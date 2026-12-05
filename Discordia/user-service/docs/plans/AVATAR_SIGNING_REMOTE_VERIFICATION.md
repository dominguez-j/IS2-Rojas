# Verificación pendiente de la firma remota de avatares

El código de US y FS está implementado y probado con dobles. Este documento
enumera lo que falta configurar y probar en un entorno real. No contiene valores
reales ni secretos.

El modo remoto está apagado por defecto: `AVATAR_SIGNING_MODE=local`. Mientras
no se active, US sigue firmando con GCS y no llama a FS.

## Orden recomendado

1. Crear o confirmar la federación Azure → GCP y sus permisos.
2. Configurar y desplegar FS con las rutas de avatar habilitadas.
3. Configurar US y desplegarlo todavía en modo `local`.
4. Probar las rutas de FS desde la identidad de US.
5. Cambiar US a `files-service` y repetir la prueba end-to-end.
6. Validar la reversión antes de retirar el firmante local.

## Variables de User Service

| Variable | Uso | Valor esperado |
|---|---|---|
| `AVATAR_SIGNING_MODE` | Selecciona el firmante | `local` o `files-service` |
| `FILES_SERVICE_URI` | Origen HTTPS de FS | URL de Cloud Run de FS |
| `FILES_SERVICE_AUDIENCE` | Audiencia del ID token | Igual al origen de FS; si falta, se usa `FILES_SERVICE_URI` |
| `FILES_SERVICE_CONNECT_TIMEOUT` | Timeout de conexión | `PT2S` por defecto |
| `FILES_SERVICE_REQUEST_TIMEOUT` | Timeout por petición | `PT5S` por defecto |
| `FILES_SERVICE_UPLOAD_ATTEMPTS` | Intentos para reservar | `2` por defecto, entre 1 y 3 |
| `AZURE_MANAGED_IDENTITY_CLIENT_ID` | Identidad administrada de US | Client ID de la identidad asignada a la Container App |
| `AZURE_FEDERATED_TOKEN_RESOURCE` | Audiencia del token de Azure | URI de aplicación de Entra usada por la federación |
| `GCP_WORKLOAD_IDENTITY_PROVIDER` | Provider de GCP | `//iam.googleapis.com/projects/.../locations/global/workloadIdentityPools/.../providers/...` |
| `GCP_SERVICE_ACCOUNT` | Cuenta Google que US impersona | Email `*.iam.gserviceaccount.com` |
| `FEDERATED_IDENTITY_REQUEST_TIMEOUT` | Timeout de STS/IAM | `PT5S` por defecto |
| `IDENTITY_ENDPOINT` | Endpoint de identidad de Azure | Lo inyecta Container Apps |
| `IDENTITY_HEADER` | Cabecera de identidad de Azure | Lo inyecta Container Apps |

`GOOGLE_STS_URI` y `GOOGLE_IAM_CREDENTIALS_URI` tienen valores oficiales por
defecto. Solo se sobrescriben para pruebas controladas.

## Variables de Files Service

| Variable | Uso | Valor esperado |
|---|---|---|
| `BIS_AVATAR_URL_ENABLED` | Habilita las tres rutas | `true` |
| `BIS_AVATAR_URL_AUDIENCE` | Audiencia del ID token de US | Igual al origen HTTPS de FS |
| `BIS_AVATAR_URL_CALLER_SUBJECT` | Sujeto autorizado | `sub` numérico de la service account de US, no su email |
| `BIS_AVATAR_URL_SIGNER` | Cuenta que firma URLs de avatar | Email `*.iam.gserviceaccount.com` |
| `BIS_TASKS_ENABLED` | Persistencia y transacciones | `true` |
| `BIS_STORAGE_ENABLED` | Cliente GCS | `true` |
| `GCS_PENDING_BUCKET` | Bucket de cargas pendientes | Nombre sin `gs://` |
| `GCS_VALIDATED_BUCKET` | Bucket de originales y miniaturas | Nombre sin `gs://` |

FS falla al arrancar si el flag está activo y falta audiencia, sujeto, firmante,
persistencia, GCS o alguno de los buckets.

## Sincronización Azure ↔ GCP

La dirección de confianza es **Azure → GCP**:

1. **Identidad de US en Azure.** Confirmar la identidad administrada asignada a
   la Container App y su client ID.
2. **Aplicación de Entra para la audiencia.** Crear o confirmar la aplicación de
   Entra cuyo Application ID URI se usa como `AZURE_FEDERATED_TOKEN_RESOURCE`.
   La identidad administrada debe poder obtener tokens para esa audiencia.
3. **Issuer de Azure.** El provider de GCP confía en el issuer del tenant:
   `https://sts.windows.net/TENANT_ID/`. Confirmar el valor exacto del token de
   la identidad administrada antes de crearlo.
4. **Workload Identity Pool y Provider en GCP.** Crear el provider OIDC con:
   - issuer del tenant de Azure;
   - audiencia permitida igual a `AZURE_FEDERATED_TOKEN_RESOURCE`;
   - mapping `google.subject=assertion.sub`;
   - condición por tenant u Object ID de la identidad administrada si se quiere
     limitar a US.
5. **Service account de destino.** Crear o confirmar la cuenta Google que US
   impersona (`GCP_SERVICE_ACCOUNT`).
6. **Permiso de impersonación.** Dar `roles/iam.workloadIdentityUser` sobre esa
   service account al principal federado de Azure. Si la organización exige
   `generateIdToken` por separado, agregar `roles/iam.serviceAccountTokenCreator`
   al mismo principal.
7. **Invocación de FS.** Dar `roles/run.invoker` sobre FS a la service account de
   destino de US.
8. **Firma en FS.** La identidad de ejecución de FS necesita
   `roles/iam.serviceAccountTokenCreator` sobre `BIS_AVATAR_URL_SIGNER`. Esa
   cuenta firmante necesita escritura en el bucket pendiente y lectura en el
   bucket validado.
9. **CORS.** El bucket pendiente debe admitir el origen del frontend y las
   cabeceras firmadas `Content-Type`, `x-goog-content-length-range` y
   `x-goog-if-generation-match`.
10. **Cloud Run.** FS debe requerir autenticación. US envía el mismo token en
    `X-Serverless-Authorization` y `Authorization`; Cloud Run valida y retira el
    primero, y FS valida el segundo.

No hace falta crear una credencial federada en Azure para esta dirección: la
confianza se configura en el provider de GCP. La aplicación de Entra solo define
la audiencia del token de Azure.

`BIS_AVATAR_URL_CALLER_SUBJECT` es el `sub` numérico del ID token de la service
account de US, no el Object ID de Azure ni el email. Se obtiene después de
completar la federación y se configura en FS.

La firma de avatares usa **GCS**, no GCR. Si también se publica la imagen en
Artifact Registry o Container Registry, esa sincronización es independiente de
este flujo.

## Pruebas pendientes

### Autenticación

- [ ] FS responde `401` sin token.
- [ ] FS responde `401` con audiencia incorrecta o token vencido.
- [ ] FS responde `403` con un sujeto válido pero ajeno a US.
- [ ] FS responde `200` con la identidad de US y audiencia correcta.
- [ ] US obtiene un token con `IDENTITY_ENDPOINT`/`IDENTITY_HEADER` reales y lo
      reutiliza hasta el margen de renovación.

### Reserva y carga

- [ ] `POST /internal/v1/avatar-uploads` devuelve `upload_id`, URL, headers,
      vencimiento y `object_reference`.
- [ ] Repetir la misma `Idempotency-Key` devuelve la misma reserva.
- [ ] Cambiar MIME o dueño con la misma clave devuelve `409`.
- [ ] Una reserva vencida devuelve `409 UPLOAD_EXPIRED`.
- [ ] El PUT a GCS exige las cabeceras firmadas y el límite de 5 MB.
- [ ] El CORS del bucket pendiente permite el PUT desde el frontend.

### Descargas

- [ ] `POST /internal/v1/avatar-downloads` firma la generación exacta.
- [ ] `POST /internal/v1/avatar-thumbnail-downloads` firma la miniatura exacta.
- [ ] Una referencia de otra familia devuelve `400`.
- [ ] Una generación inválida devuelve `400`.
- [ ] Una URL vencida deja de funcionar en GCS.
- [ ] US devuelve `503` ante falla de identidad, timeout o firma.

### Flujo completo

- [ ] POST de US → reserva de FS.
- [ ] Cliente hace PUT → GCS → Pub/Sub.
- [ ] FS valida y publica el resultado.
- [ ] US actualiza el intento y sirve el original.
- [ ] FS publica la miniatura y US la sirve.
- [ ] DELETE de US → FS limpia la familia.
- [ ] Los logs no contienen URLs firmadas, tokens ni cuerpos.

### Corte y reversión

- [ ] FS desplegado y probado antes de conmutar US.
- [ ] US en `local` sigue funcionando con el firmante anterior.
- [ ] Cambio a `files-service` sin cambios en la API pública.
- [ ] Reversión a `local` o a la revisión GCP verificada.
- [ ] Variables `GCS_*` de US retiradas solo después del corte.
- [ ] Columnas `pending_bucket`, `validated_bucket` y `thumbnail_bucket`
      conservadas.

## Criterio de cierre

Se considera terminado cuando las tres rutas responden con la identidad real,
una carga completa termina en original y miniatura servibles, una baja funciona,
la reversión está probada y los logs no exponen secretos ni URLs.
