# Federación de identidad de Gateway desde Azure hacia Cloud Run

## Objetivo y estado inicial

El Gateway en Azure Container Apps debe invocar el Cloud Run privado de Notifications Service (NS) para registrar, renovar y dar de baja instalaciones push. La autenticación entre plataformas usará la identidad administrada de Azure y credenciales de Google de corta duración. La selección del proveedor quedará en la configuración de Gateway.

En el código actual, [`NotificationsIdentityToken`](../../src/main/java/com/discordia/gateway/notifications/NotificationsIdentityToken.java) valida el origen HTTPS configurado. El proveedor de metadatos de GCP emite el ID token y la caché común reutiliza la credencial hasta el margen de renovación. [`NotificationsCloudRunAuthGatewayFilterFactory`](../../src/main/java/com/discordia/gateway/notifications/NotificationsCloudRunAuthGatewayFilterFactory.java) ya elimina cualquier `X-Serverless-Authorization` de entrada e inyecta el generado por Gateway si se habilita IAM. El JWT del usuario viaja en `Authorization`.

Se mantienen las rutas `/api/v1/notifications`, `/api/v1/notifications/**` y `GET /notifications/openapi.json` según [las reglas de Gateway](../GATEWAY.md). El prefijo del OpenAPI se quita antes del proxy. La autenticación de la aplicación, `If-Match` y `ETag` siguen el contrato vigente. Las fases 1–3 usan NS como piloto. Las fases 4–5 aplican la misma capacidad a FS y MS. La fase 6 define el corte por destino cuando cada servicio migre a Azure.

## Requisitos de Azure, Google Cloud y NS

| Requisito | Configuración verificada o resultado esperado |
|---|---|
| Identidad del contenedor | La identidad administrada `id-api-gateway` está asignada a Gateway en Azure. El cliente de metadatos selecciona su client ID explícitamente. |
| Recurso de Microsoft Entra | El registro `discordia-gateway-gcp-federation` usa tokens v1 y el URI `api://366af399-f1c4-4951-8ac2-a8f38dc187bb`. Verificar los campos `iss`, `aud` y `oid` del token real en ejecución y registrar solo el resultado de la validación. |
| Proveedor de Google | `projects/404342316712/locations/global/workloadIdentityPools/azure/providers/azure-discordia` está activo. El emisor y la audiencia coinciden con Entra. Mapea `google.subject` a `assertion.oid` y restringe el acceso al ID de objeto de `id-api-gateway`. |
| Permisos de Google | La identidad federada tiene `roles/iam.workloadIdentityUser` sobre `gateway-azure-invoker@project-105149da-9500-4701-9af.iam.gserviceaccount.com`. Se verificó `roles/run.invoker` para esa cuenta sobre `notifications-service`. La cuenta del Gateway de GCP también conserva acceso. |
| Contrato de NS | Cloud Run verifica el ID token de Google en `X-Serverless-Authorization`. NS valida el JWT de Discordia en `Authorization`. NS responde `204` en su readiness autenticado y `204` con `ETag` al registrar una instalación válida. |

Fuentes de configuración y contrato. [Identidad administrada de Container Apps](https://learn.microsoft.com/en-us/azure/container-apps/managed-identity) · [Federación con Azure](https://docs.cloud.google.com/iam/docs/workload-identity-federation-with-other-clouds) · [Cloud Run con identidad federada](https://docs.cloud.google.com/run/docs/authenticating/service-to-service#use_workload_identity_federation_from_outside_google_cloud)

## Fase 1 · Desacoplar la obtención de identidad del filtro

**Problema**

La obtención y caché del token para NS están acopladas al servidor de metadatos de Google. Agregar otra plataforma en el filtro duplicaría reglas de headers, errores y renovación.

**Propuesta**

Separar la emisión del token de la selección del destino y de la caché. El filtro sigue trabajando con un componente que entrega un token para el destino configurado. Ese componente delega la emisión al proveedor elegido al arrancar.

**Criterio de aceptación**

El tráfico de GCP y la ejecución local conservan su comportamiento. Se puede usar un proveedor de prueba sin cambiar el filtro ni sustituir componentes del router.

- [x] **B · 1.1 · Caracterizar el contrato actual.** Partir de `NotificationsIdentityTokenTest` y `NotificationsRouteTest`.
  - [x] **B · 1.1.1 · Headers y rutas.** Comprobar que se descarta un header IAM entrante, se inyecta uno generado por Gateway y se conservan JWT, payload, query, `If-Match` y `ETag`. Cubrir las rutas de negocio y el proxy de OpenAPI.
  - [x] **B · 1.1.2 · Fallas y compatibilidad.** Verificar `503` sin enviar la solicitud upstream cuando IAM está activo y no se obtiene token. Cubrir el modo local con IAM desactivado y comprobar que no consulta proveedores.
- [x] **B · 1.2 · Definir el puerto en `com.discordia.gateway.identity`.** Proponer `ServiceIdentityTokenProvider.issue(String audience)` con retorno `Mono<ServiceIdentityToken>`. El valor conserva credencial y vencimiento. Su representación de diagnóstico oculta el token. La configuración de cada destino separa el origen HTTP, el proveedor y la audiencia. La audiencia se selecciona en el arranque a partir de valores de confianza. En Cloud Run corresponde al origen HTTPS canónico del servicio. El filtro de cada servicio decide qué headers usar según su contrato.
- [x] **B · 1.3 · Extraer el proveedor existente.** Mover la consulta a metadatos a un adaptador `CloudRunMetadataIdentityTokenProvider`. Mantener `NotificationsIdentityToken` como componente de composición de NS o adaptar su nombre si el resultado queda más claro. Centralizar la caché por proveedor e identidad, y por audiencia. Validar el origen HTTPS al configurar el destino de Cloud Run. Mantener `NOTIFICATIONS_CLOUD_RUN_IAM_ENABLED=false` por defecto y el proveedor de metadatos como modo compatible cuando se habilita IAM en GCP.
- [x] **B · 1.4 · Verificar el ciclo de vida del token.** Con reloj controlado, cubrir reutilización hasta el margen de renovación de un minuto, concurrencia sin múltiples renovaciones para la misma audiencia, aislamiento de audiencias y recuperación tras un fallo. Verificar que no se use un token vencido o con una vigencia insuficiente para la política de caché.
- [x] **NB · 1.5 · Revisar los dobles de prueba.** Compartir fixtures HTTP o de reloj donde simplifiquen la suite y registrar cualquier duplicación que se decida conservar.

La F1 usa una caché por identidad del proveedor y por audiencia. NS selecciona su audiencia a partir del origen HTTPS configurado. La variante de metadatos es la disponible en esta fase. El reloj controlado y el doble HTTP quedan en las pruebas de sus respectivos componentes.

## Fase 2 · Emitir el token mediante federación desde Azure

**Problema**

Gateway en Azure puede solicitar un token a Entra, pero Cloud Run necesita un ID token de Google con la audiencia de NS.

**Propuesta**

Implementar `AzureFederatedIdentityTokenProvider` detrás del mismo puerto. Usar los clientes reactivos existentes cuando permitan expresar el protocolo con claridad. El intercambio queda fuera de los filtros HTTP.

| Paso | Identidad y audiencia |
|---|---|
| Container Apps | Usar `IDENTITY_ENDPOINT` y `IDENTITY_HEADER` del contenedor, `X-IDENTITY-HEADER`, la versión de API de identidad y el client ID de la identidad administrada. Pedir un token para el URI de aplicación de Entra. |
| Google STS | Intercambiar el token de Entra como JWT mediante OAuth Token Exchange. Usar el recurso canónico del proveedor WIF, con prefijo `//iam.googleapis.com/`, en el parámetro `audience`. Usar el grant de OAuth Token Exchange, tipo de sujeto JWT, tipo de respuesta access token y scope `https://www.googleapis.com/auth/cloud-platform`. Enviar el token de Entra en `subjectToken` del JSON. El request de STS va sin header `Authorization`. |
| Google IAM Credentials | Invocar `generateIdToken` sobre la cuenta de servicio autorizada con el access token de STS. La audiencia del ID token final es el origen HTTPS de NS. La solicitud incluye `includeEmail=true`. |

[Referencia de Google STS](https://docs.cloud.google.com/iam/docs/reference/sts/rest/v1/TopLevel/token) · [Identidad de Container Apps](https://learn.microsoft.com/en-us/azure/container-apps/managed-identity#rest-endpoint-reference)

**Criterio de aceptación**

Con los tres endpoints simulados, el Gateway agrega al request el ID token final para NS. Con la federación real, el contenedor de Azure invoca el readiness privado de NS.

- [x] **B · 2.1 · Definir pruebas del intercambio.**
  - [x] **B · 2.1.1 · Contratos HTTP.** Verificar método, ruta, formas de autenticación y las tres audiencias. Usar tokens sintéticos distintos por etapa. Comprobar que una credencial nunca se reenvía al endpoint incorrecto.
  - [x] **B · 2.1.2 · Errores.** Simular permiso denegado, HTTP 5xx, timeout, respuesta incompleta e ID token vencido o con audiencia incorrecta. Verificar que se corta la cadena en el paso fallido, la ruta responde `503` y los logs no contienen tokens, cabeceras sensibles ni cuerpos de error.
- [x] **B · 2.2 · Implementar el proveedor de Azure y su configuración.** Seleccionar el proveedor de NS mediante `NOTIFICATIONS_CLOUD_RUN_IDENTITY_PROVIDER` con valores propuestos `gcp-metadata` y `azure-federation`. Validar al arrancar los parámetros del modo elegido cuando IAM está activo. Usar `IDENTITY_ENDPOINT` y `IDENTITY_HEADER` aportados por Azure. Definir las propiedades propuestas `AZURE_FEDERATION_MANAGED_IDENTITY_CLIENT_ID`, `AZURE_FEDERATION_TOKEN_RESOURCE`, `GOOGLE_FEDERATION_PROVIDER_RESOURCE` y `GOOGLE_FEDERATION_SERVICE_ACCOUNT`. Documentar sus formatos y exigirlas solo en modo federado. Construir las URLs de STS e IAM desde destinos fijos de Google.
  - [x] **B · 2.2.1 · Boundaries.** Aplicar timeout acotado al intercambio y usar la caché de F1. Mantener una única renovación concurrente por audiencia y dejar el fallo disponible para reintento posterior. Conservar el rechazo del request si falta identidad válida.
  - [x] **B · 2.2.2 · Observabilidad.** Clasificar fallos por fase de emisión, correlacionarlos con el request y preservar los estados HTTP de NS cuando la identidad ya fue obtenida. No volcar credenciales en errores ni métricas.
- [x] **B · 2.3 · Probar el Gateway completo.** Arrancar Spring con dobles para Entra, STS, IAM y NS. Verificar el recorrido registrado y un caso con credencial no autorizada. Confirmar que la ruta de Swagger y la de negocio conservan sus reglas de acceso, que Redis funciona como antes y que los otros destinos no adquieren identidad de Google por este cambio.

La integración local usa respuestas HTTP simuladas para Container Apps, STS, IAM y NS. Verifica credenciales por destino, reintento después de fallos, caché, renovación cubierta en F1, timeout de tres segundos por paso, logs sanitizados, revocación simulada de sesión con Redis y proxy de MS sin identidad federada. Los formatos de configuración están en [Gateway](../GATEWAY.md#identidad-federada-de-ns-desde-azure). La prueba de readiness con credenciales reales se realiza en F3.

## Fase 3 · Habilitar y verificar el flujo en Azure

**Problema**

Poder emitir un ID token en un test no acredita que la identidad del contenedor pueda invocar NS ni que la sesión de Discordia siga siendo válida después del proxy.

**Propuesta**

Validar primero la identidad del workload desde Azure. Después, habilitar el proveedor federado para NS en una revisión de Gateway y probar el alta desde el cliente habitual.

**Criterio de aceptación**

Azure obtiene `204` del readiness privado de NS usando el ID token federado. El registro a través de Gateway responde `204` con `ETag` para una cuenta de prueba. Los logs permiten seguir fallos sin exponer tokens.

- [ ] **B · 3.1 · Documentar activación y reversión.** Actualizar [las rutas de Gateway](../GATEWAY.md) y agregar un procedimiento de despliegue en Azure con el modo de identidad, precondiciones y comandos de verificación. Conservar [el modo GCP documentado](../CLOUD_RUN.md). Identificar la revisión de Azure previa y el criterio para devolverle tráfico.
- [ ] **B · 3.2 · Validar identidad desde Container Apps.** Solicitar la credencial como `id-api-gateway`, comprobar los claims esperados de Entra, completar STS e IAM y llamar a `GET /internal/readyz` de NS. Registrar solo estado HTTP y resultados de las comprobaciones. Un `403` impide habilitar el flujo.
- [ ] **B · 3.3 · Validar la revisión de Gateway.** Confirmar `200` en `/notifications/openapi.json`. Registrar una instalación de prueba con JWT de Discordia y verificar `204` con `ETag`. Confirmar que se conserva `If-Match` al renovar o dar de baja. Un request de negocio sin JWT o con una sesión revocada debe seguir rechazado.
- [ ] **B · 3.4 · Verificar regresiones y estabilidad.** Ejecutar Maven Wrapper con tests, Spotless y el umbral JaCoCo fijado por el repo. Probar que operaciones repetidas reutilizan el ID token, que se renueva al vencer y que las rutas de login y MS siguen respondiendo. Volver a la revisión anterior si el nuevo proveedor genera fallos persistentes.
- [ ] **NB · 3.5 · Probar la entrega en un teléfono.** Con una instalación real y MS activo, enviar un DM de texto y verificar aceptación en Expo y recepción. Registrar cualquier dependencia del entorno que impida completar este caso.

## Fase 4 · Aplicar la identidad de servicio a las descargas HTTP de FS

**Problema**

Cloud Run protege FS y, además, la aplicación de FS distingue entre quien prepara una carga y quien solicita una descarga. El permiso IAM solo permite que la petición llegue a FS.

**Propuesta**

Activar el proveedor federado para la ruta general de adjuntos de FS con su propia audiencia. Conservar el filtro de FS como responsable de adaptar el contrato HTTP. La ruta de NS usa el JWT de usuario en `Authorization`. La de FS usa un ID token de Google en `Authorization` y en `X-Serverless-Authorization`, y un `X-Download-Actor` reconstruido a partir de la sesión autenticada.

**Precondiciones**

La ruta `/api/v1/attachments` y sus subrutas deben estar incorporadas al código base de Gateway. La cuenta de Google que use Gateway necesita `roles/run.invoker` sobre FS y FS debe admitir su `sub` en `BIS_MESSAGE_DOWNLOAD_GATEWAY_SUBJECT`. Conservar la identidad que usa MS para preparar cargas y coordinar el corte si otra revisión de Gateway todavía usa una identidad diferente.

- [x] **B · 4.1 · Cubrir el contrato.** Comprobar que se conserva el path completo, que se reemplazan los headers de actor e identidad aportados por el cliente y que una sesión inválida queda rechazada.
- [x] **B · 4.2 · Conectar el proveedor por destino.** Reutilizar el proveedor federado con la audiencia de FS. Cubrir que un token emitido para NS no se reutiliza en FS.
- [ ] **B · 4.3 · Verificar una descarga real.** Probar DM y canal, una denegación y un adjunto borrado. Dejar documentado el `sub` esperado y cómo revertir el cambio.

La configuración de activación está en [Adjuntos en Azure](../GATEWAY.md#adjuntos-en-azure).

## Fase 5 · Proteger el tráfico HTTP hacia MS

**Problema**

MS atiende desde GCP y la revisión actual acepta tráfico sin comprobación IAM de Cloud Run. El JWT de Discordia protege las rutas de usuario. Activar IAM en MS afecta al servicio entero, incluidas las conexiones WebSocket y los consumidores HTTP directos.

**Propuesta**

Agregar la opción federada solo a las rutas HTTP de MS, con audiencia propia, sin alterar la representación del JWT en `Authorization`. El corte del IAM de Cloud Run es una decisión de despliegue separada de incorporar el proveedor al proxy HTTP.

- [ ] **B · 5.1 · Cubrir las rutas HTTP vigentes.** Probar las operaciones REST que hoy proxifica Gateway y el contrato de OpenAPI. Verificar que se preserva la autorización de aplicación y que una falla de credenciales del Gateway evita el reenvío.
- [ ] **B · 5.2 · Configurar identidad por destino.** Reutilizar el proveedor federado, agregar el ID token de Google a `X-Serverless-Authorization` y validar que el JWT de usuario se mantenga en `Authorization`.
- [ ] **B · 5.3 · Validar precondiciones de un corte privado.** Inventariar y comprobar el handshake WebSocket y las llamadas HTTP directas de FS y de otros consumidores. Dar acceso exclusivamente a las identidades que deban invocar MS. Mantener desactivado el cambio de IAM hasta verificar los flujos y documentar la reversión.

## Fase 6 · Adaptar cada ruta cuando su destino migre a Azure

**Problema**

Una vez migrado a Azure, ese destino ya no está protegido por IAM de Cloud Run. Durante la transición Gateway tendrá destinos en ambas plataformas.

**Propuesta**

Cambiar por destino el origen y la política de identidad. Si ambos servicios están en el mismo entorno de Container Apps, evaluar ingress interno con la autenticación de aplicación vigente. Si se requiere identidad de servicio adicional, usar un proveedor de Entra con identidad administrada y establecer cómo se transportan y validan separadamente la credencial de servicio y la del usuario. Resolver explícitamente el contrato de descarga de FS porque hoy la aplicación valida un ID token de Google.

- [ ] **B · 6.1 · Definir el contrato del destino migrado.** Identificar ingress, dependencias directas, audiencia y validación de identidad. Registrar qué autenticación de usuario y de servicio requiere la aplicación y el mecanismo de transporte de cada una.
- [ ] **B · 6.2 · Probar estado mixto.** Cambiar el destino de una ruta y comprobar que las rutas hacia GCP continúan obteniendo su ID token de Google. Cubrir respuestas de autorización, readiness y reversión por ruta.
- [ ] **B · 6.3 · Retirar federación tras el último corte.** Verificar qué otros destinos todavía dependen de Google. Retirar configuración y permisos federados cuando ya no quede tráfico que los use.

[Comunicación entre apps en Azure Container Apps](https://learn.microsoft.com/en-us/azure/container-apps/connect-apps) · [Autenticación en Container Apps](https://learn.microsoft.com/en-us/azure/container-apps/authentication)
