# Acceso HTTP de NS desde Gateway

## Decisión para F6

Gateway (GW) es responsable de autenticar al usuario y comprobar la revocación
de su sesión. Notifications Service (NS) autoriza las operaciones sobre sus
instalaciones y preferencias a partir de la identidad autenticada por GW.
NS no debe implementar una segunda autenticación del usuario, consultar la
Redis de GW ni recibir una nueva credencial breve de usuario para este fin.
El GW oficial está en Azure. El despliegue de GW en GCP es un respaldo para
reversión de la migración, no un despliegue oficial paralelo.

El acceso HTTP de negocio a NS debe pasar exclusivamente por GW. La identidad
de servicio de GW y la identidad del usuario son distintas: IAM protege la
invocación; NS conserva las reglas de titularidad, sesión cuando corresponda,
versión de instalación y entorno. El logout push sigue siendo best-effort y
no reemplaza la comprobación de revocación de acceso a la API en GW.

## Auditoría de solo lectura · 25 de noviembre de 2026

Proyecto: `project-105149da-9500-4701-9af`. Región: `us-central1`.
Servicio: `notifications-service`, revisión lista `notifications-service-00018-djr`
con el 100 % del tráfico. Esta es una fotografía del recurso existente en GCP;
no acredita el despliegue ni la aceptación de la feature JIRA-370.

Consultas realizadas con `gcloud`: descripción e IAM del servicio, IAM del
proyecto y de la organización, políticas y claves de las cuentas de GW,
configuración del proveedor federado y permisos incluidos en los roles.
No se modificaron recursos ni permisos y no se leyeron claves privadas.

### Controles encontrados

- La solicitud anónima directa a `/internal/livez` devolvió HTTP 403.
- No se encontró `allUsers` ni `allAuthenticatedUsers` en las políticas
  consultadas del servicio, proyecto y organización. No se encontró la
  anotación que deshabilita la comprobación IAM.
- La política propia de NS concede `roles/run.invoker` a
  `gateway-sa@project-105149da-9500-4701-9af.iam.gserviceaccount.com` y
  `gateway-azure-invoker@project-105149da-9500-4701-9af.iam.gserviceaccount.com`.
- El proveedor WIF `azure/providers/azure-discordia` está activo, limita
  `assertion.oid` a `ea5b79b9-7e36-4204-b145-1365c408aaaf` y admite una
  audiencia de Entra específica. Ese sujeto federado tiene
  `roles/iam.workloadIdentityUser` sobre `gateway-azure-invoker`.
- No se encontraron claves administradas por el usuario en las dos cuentas
  de GW. El GW existente en Cloud Run utiliza `gateway-sa`.
- `ingress=all`: el endpoint es alcanzable desde Internet y está protegido
  por IAM. Esto permite invocar desde Azure; no significa acceso anónimo.

### Accesos que impiden afirmar «solo GW»

| Alcance | Identidad | Hallazgo |
| --- | --- | --- |
| Proyecto | `404342316712-compute@developer.gserviceaccount.com` | `roles/run.admin` incluye `run.routes.invoke`. Varios microservicios usan esta cuenta. |
| Proyecto | `notifications-worker@project-105149da-9500-4701-9af.iam.gserviceaccount.com` | `roles/firebase.admin` también incluye `run.routes.invoke`, `run.services.update` y `run.services.setIamPolicy`. |
| Proyecto | `github-action-1377649993@project-105149da-9500-4701-9af.iam.gserviceaccount.com` | `roles/cloudfunctions.developer` también incluye `run.routes.invoke` y `run.services.update`. |
| Proyecto | `users-service-ac` y `firebase-adminsdk-fbsvc` del proyecto | `roles/iam.serviceAccountTokenCreator` incluye `iam.serviceAccounts.getOpenIdToken` sobre cuentas del proyecto, incluidas las de GW. |
| Proyecto | `gateway-azure-invoker` | Tiene `roles/run.invoker` para todo el proyecto además del binding específico en NS. También tiene `roles/iam.workloadIdentityUser` a nivel proyecto. |

El propietario del proyecto y el agente de Cloud Run también conservan
permisos amplios. Los accesos de administración y plataforma deben distinguirse
de los de aplicaciones al revisar la política objetivo. No se probaron llamadas
impersonando otras identidades ni un recorrido de negocio real desde Azure.

Los dos hallazgos adicionales de `firebase.admin` y `cloudfunctions.developer`
se verificaron al precisar la propuesta de cambios. La revisión debe considerar
los permisos incluidos en todos los roles asignados, no solo bindings llamados
`roles/run.invoker`. `roles/run.developer` también incluye `run.routes.invoke`:
no sirve como sustituto para eliminar la capacidad de invocación.

## Pendientes antes del corte

Por decisión del usuario, los cambios en cuentas de servicio y permisos quedan
diferidos. Esta auditoría no autoriza a aplicarlos.

La implementación local de F6 fue autorizada con el contrato de cabeceras,
sin cambiar cuentas ni agregar pruebas de seguridad de invocación. Esa
autorización no equivale a un corte desplegado. Antes de desplegar:

1. Revisar permisos efectivos, incluidos los heredados y los que permiten
   emitir tokens como GW. Limitar el acceso de aplicaciones a las identidades
   de GW y resolver el acceso operativo a probes sin abrir rutas de negocio.
2. Desplegar coordinadamente el [contrato de cabeceras](push-installations.md):
   GW reconstruye `X-Discordia-Username` y `X-Discordia-Session-Id` desde su
   principal autenticado y elimina el JWT de usuario del request saliente.
   NS exige identidad presente y bien formada, sin reautenticar al usuario.
   Los valores del cliente nunca se usan para construir el principal interno.
3. Probar en conjunto rechazo de JWT vencido o revocado en GW, fallo cerrado
   cuando GW no puede consultar revocación, rechazo de invocación no autorizada
   en Cloud Run y autorización de recursos y entorno en NS.
4. Mantener el HTTP opcional de SS deshabilitado. Darle `run.invoker` abriría
   el servicio entero: requiere resolver autorización por ruta antes de
   habilitarlo. LavinMQ sigue siendo su transporte base.

No se debe interpretar el 403 anónimo como evidencia suficiente de exclusividad
de GW. Los cambios locales no alteran los controles de la revisión desplegada.

## Principales públicos de IAM

`allUsers` representa a cualquiera, incluso sin credenciales. Si recibe permiso
de invocación, NS admite llamadas anónimas. `allAuthenticatedUsers` representa
identidades autenticadas con cuentas de Google o cuentas de servicio, sin
limitarse a miembros del proyecto ni a usuarios de Discordia. Autenticarse en
GW con un JWT de Discordia no convierte al usuario en una identidad IAM.
Ninguno de esos principales debe recibir permiso de invocación de NS.

[Identificadores de principales IAM](https://docs.cloud.google.com/iam/docs/principal-identifiers)

Referencias: [plan F6](plans/plan-push-sin-redis.md#f6--corte-y-retiro-de-redis-y-timers-viejos-en-ns),
[despliegue](cloud-run-service.md),
[autenticación entre servicios de Cloud Run](https://docs.cloud.google.com/run/docs/authenticating/service-to-service).
