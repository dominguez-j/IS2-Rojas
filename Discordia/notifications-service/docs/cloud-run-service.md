# Despliegue en Cloud Run Service

## Condición para retirar la autenticación de usuario de NS

La [auditoría IAM del 25/11/2026](gateway-access-audit.md) registra el acceso
actual y los permisos heredados que impiden garantizar acceso exclusivo de GW.
Los cambios de cuentas y permisos y las pruebas de seguridad de invocación
quedaron diferidos por el usuario. La implementación local de F6 puede avanzar;
esta guía no acredita un corte desplegado ni autoriza esos cambios de IAM.
Antes del corte, verificar también impersonación y acceso operativo a probes:
`roles/run.invoker` permite invocar todas las rutas del servicio.

GW oficial corre en Azure; GW en GCP se conserva como respaldo. Desplegar GW
y NS coordinadamente para el contrato `X-Discordia-Username` y
`X-Discordia-Session-Id`. El frontend sigue enviando JWT únicamente a GW.
NS ya no consume `JWT_SECRET`, `JWT_ISSUER`, `REDIS_URL` ni las variables del
barrido de revocaciones o del reconciliador global. Los consumidores push se
habilitan explícitamente por ámbito y requieren SS v2 y PostgreSQL directo.
No retirar secretos remotos ni eliminar tablas antiguas durante la ventana de
reversión. Una revisión anterior de NS requiere recuperar su configuración JWT
y Redis y un GW compatible con su contrato anterior de `Authorization`.

## Crear el servicio y verificarlo en pruebas

Usar una imagen identificada por SHA, una cuenta de runtime con acceso a las referencias
de Secret Manager y una base, broker y SMTP de pruebas. Definir en el entorno local
`CLOUD_RUN_SERVICE`, `GCP_PROJECT_ID`, `GCP_REGION`, `IMAGE`,
`RUNTIME_SERVICE_ACCOUNT`, `NS_ENV_FILE` y `NS_SECRET_REFS`. El archivo de entorno
contiene las variables no secretas de NS. `NS_SECRET_REFS` contiene el mapeo
`VARIABLE=SECRET:VERSION` para `RABBITMQ_URL`, `DATABASE_URL` y, si aplica,
`SMTP_PASSWORD` y `WEB_PUSH_VAPID_PRIVATE_KEY`. Para Web Push, el archivo de entorno define
`PUSH_WEB_ENABLED=true` y `WEB_PUSH_VAPID_SUBJECT=mailto:...`; la clave pública correspondiente
se configura en el build de la Web UI. Mantener las credenciales y los archivos de despliegue locales
fuera del repositorio.

```bash
gcloud run deploy "${CLOUD_RUN_SERVICE}" \
  --project="${GCP_PROJECT_ID}" --region="${GCP_REGION}" \
  --image="${IMAGE}" --service-account="${RUNTIME_SERVICE_ACCOUNT}" \
  --env-vars-file="${NS_ENV_FILE}" --set-secrets="${NS_SECRET_REFS}" \
  --no-allow-unauthenticated --invoker-iam-check \
  --port=8080 --no-cpu-throttling --min=1 --max=1 \
  --startup-probe=httpGet.path=/internal/readyz,timeoutSeconds=3,periodSeconds=5,failureThreshold=24 \
  --readiness-probe=httpGet.path=/internal/readyz,timeoutSeconds=3,periodSeconds=10,failureThreshold=3 \
  --liveness-probe=httpGet.path=/internal/livez,timeoutSeconds=3,periodSeconds=10,failureThreshold=3
```

Asignar `roles/run.invoker` en el Service a las identidades operativas necesarias.
Consultar la URL desde un origen permitido. Gateway aún no necesita acceso.

```bash
url="$(gcloud run services describe "${CLOUD_RUN_SERVICE}" \
  --project="${GCP_PROJECT_ID}" --region="${GCP_REGION}" --format='value(status.url)')"
curl --fail-with-body -i -H "Authorization: Bearer $(gcloud auth print-identity-token)" "$url/internal/livez"
curl --fail-with-body -i -H "Authorization: Bearer $(gcloud auth print-identity-token)" "$url/internal/readyz"
curl -i "$url/internal/livez"
```

Con las dependencias sanas, las solicitudes autenticadas deben devolver 204 y la
solicitud anónima debe ser rechazada. Simular una interrupción transitoria de LavinMQ
o PostgreSQL en pruebas. En la app, readiness debe pasar a 503 y recuperarse.
La plataforma puede responder 503 si no tiene una instancia lista para enrutar;
verificar la señal de liveness también a través del estado del contenedor. Con el
servicio estable y sin solicitudes HTTP, publicar un correo de prueba por la ruta
existente y verificar su procesamiento en el SMTP de pruebas.

## Corte de producción y rollback

1. Revisar la configuración del Worker Pool en Cloud Run y trasladar variables,
   referencias a secretos, identidad y conectividad al Service. Verificar que la identidad
   de GitHub pueda actualizar el Service y usar la cuenta de runtime.
2. En la ventana de corte, detener el consumidor del Worker Pool y comprobar que cerró
   antes de arrancar el Service con la configuración de producción. Conservar el recurso
   y su configuración para rollback. La cola durable sigue recibiendo trabajo durante
   la ventana, sujeto a la vigencia de cada mensaje.
3. Consultar ambos probes con IAM, revisar el arranque del consumidor y verificar un
   correo de recuperación. Confirmar que la cola se procesa con el Service como único
   consumidor de NS en producción.
4. Si el Service falla, detener su consumo antes de reactivar el Worker Pool.
   Esperar a que el consumidor anterior vuelva a procesar. Usar la configuración previa
   y verificar entregas y backlog. Evitar reiniciar ambos despliegues en paralelo.
5. Conservar el Worker Pool escalado a cero como respaldo para rollback.
6. Configurar [despliegue continuo desde el repositorio](https://docs.cloud.google.com/run/docs/continuous-deployment)
   con un trigger habilitado para pushes a `^main$` y el `Dockerfile` de la raíz. Verificar
   en Cloud Build que un merge produce una revisión de NS con el SHA correspondiente.

[Comando de despliegue](https://docs.cloud.google.com/sdk/gcloud/reference/run/deploy) · [Probes de Cloud Run](https://docs.cloud.google.com/run/docs/configuring/healthchecks)
