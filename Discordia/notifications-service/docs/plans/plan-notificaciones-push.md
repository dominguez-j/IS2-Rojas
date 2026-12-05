# Plan de backend para notificaciones push en Notifications Service

## Introducción

Discordia necesita poder enviar un aviso a una instalación móvil aunque esa instalación no
tenga una conexión WebSocket abierta. Messaging Service (MS) conserva el mensaje y sigue
actualizando a los clientes conectados. Notifications Service (NS) recibirá por LavinMQ un
evento de mensaje persistido, resolverá qué instalaciones están habilitadas y solicitará la
entrega al proveedor de la instalación. Para Android, NS envía directamente a Firebase Cloud Messaging. La
presencia de un socket queda fuera de la decisión de envío de NS.

El alcance de este plan es **el backend de NS**. Incluye el registro HTTP de instalaciones,
el consumo AMQP, la entrega al proveedor y la migración del despliegue a **Cloud Run Service**.
Gateway, MS y Server Service (SS) son dependencias de contrato. Su implementación pertenece a
sus repositorios. En esta etapa se pueden verificar esos límites con solicitudes HTTP
autenticadas, fixtures AMQP y dobles de los servicios externos.

### Consideraciones

- **Despliegue.** El Cloud Run Service va a exponer HTTP y mantener el consumidor LavinMQ
  en el mismo proceso. Hoy `src/app/main.py` ya monta `/internal/livez` y
  `/internal/readyz` en la app ASGI, pero el Worker Pool no ofrece una URL balanceada
  consultable. La migración debe conservar y completar esos probes, configurar quién
  puede consultarlos y verificar su comportamiento en la URL desplegada. Mantener CPU
  fuera de solicitudes con facturación por instancia y un mínimo inicial de una instancia
  para consumir aunque no haya tráfico HTTP. [ADR de Cloud Run Service](../adr/0007-cloud-run-service.md) · [Facturación de Cloud Run](https://docs.cloud.google.com/run/docs/configuring/billing-settings) · [Instancias mínimas](https://docs.cloud.google.com/run/docs/configuring/min-instances)
- **Fronteras.** NS es dueño de sus instalaciones y entregas. Gateway aporta identidad
  autenticada y vigencia de sesión. MS aporta el alta persistida y el destinatario del DM.
  SS resuelve permisos efectivos de canal. Los contratos externos se acuerdan antes de
  habilitar la integración real. NS usa APIs o eventos acordados y su propio PostgreSQL.
- **Audiencia propuesta.** DMs al destinatario. Canales a usuarios con permiso efectivo
  de lectura. NS excluye al autor, verifica las ON activas y aplica los silencios de
  cada destinatario. [ADR de eventos push](../adr/0008-chat-push-events.md)
- **Entrega del MVP.** MS publica después del commit y NS hace un intento por
  instalación elegible. El flujo push es best effort y admite pérdidas y duplicados.
- **Datos.** El aviso puede mostrar `contentSlice`, un recorte de hasta 40 puntos de código
  Unicode. Tokens y contenido quedan fuera de los logs.

## Criterios de aceptación

- [x] NS funciona como Cloud Run Service. Un operador autorizado puede consultar
  `GET /internal/livez` y `GET /internal/readyz` en el despliegue. Los probes no se
  publican por el Gateway.
- [x] En las pruebas de la aplicación, `livez` devuelve 204 mientras el proceso responde. `readyz` devuelve 204 tras
  inicializar y 503 si LavinMQ o PostgreSQL no están disponibles. Una caída transitoria
  de esos sistemas no hace fallar `livez`.
- [ ] El servicio consume correo por LavinMQ sin solicitudes HTTP y conserva la política
  de entrega, retries e idempotencia existente durante la migración.
- [ ] La API autenticada permite alta, renovación, rotación y baja idempotentes de
  instalaciones. Soporta varias por cuenta y protege el registro frente a operaciones
  tardías, otras cuentas y cruces de entorno.
- [ ] Una instalación revocada o vencida deja de ser elegible. NS envía solo cuando
  puede verificar su vigencia.
- [ ] Un evento válido de DM o canal genera un intento por instalación elegible por
  procesamiento y excluye al autor. NS descarta un `contentSlice` que exceda 40 caracteres.
- [ ] NS aplica silencios temporales o indefinidos por cuenta. En DM evalúa el autor.
  En canal exige permiso de lectura y evalúa servidor, canal y autor.
- [ ] Las réplicas de NS consumen de dos colas compartidas de push. Los bindings por
  receptor o servidor reflejan el conjunto de instalaciones activas.
- [ ] Se puede ejecutar la ruta completa de NS con HTTP, PostgreSQL, LavinMQ y un proveedor
  simulado. Es posible desactivar push sin interrumpir correo, registro HTTP ni probes.

## Fase 1. Hacer consultables los probes desde Cloud Run Service

- [x] Registrar la migración en un ADR que reemplace la decisión de despliegue del
  [ADR 0003](../adr/0003-cloud-run-worker-pool.md). Actualizar `README.md`,
  `AGENTS.md` y `docs/architecture.md` en el cambio de implementación.
- [x] Reusar `src/app/adapter/inbound/web/health.py`. Conservar las rutas y el 204 de
  éxito, y limitar el tiempo total del probe de readiness, incluyendo la consulta a
  PostgreSQL. Mantener liveness independiente de las dependencias externas.
- [x] Revisar `src/app/main.py` para que el servidor HTTP y FastStream compartan el
  ciclo de vida. Mantener el arranque de migraciones y consumidores, y el cierre ordenado
  con SIGTERM. Si dos revisiones pueden arrancar a la vez, serializar el DDL con un
  bloqueo transaccional. El comportamiento en un despliegue queda pendiente de verificación.
- [x] Adaptar el arranque del `Dockerfile` para escuchar en `0.0.0.0:$PORT`.
  Ejecutar inicialmente un proceso de aplicación por instancia para que el número de
  consumidores sea controlable.
- [x] Retirar el workflow de despliegue de GitHub Actions y conservar el workflow de CI.
- [x] Verificar el despliegue continuo a partir de un push a `main`.
  Cloud Build desplegó `f072936` como `notifications-service-00004-qd9`.
- [x] Aprovisionar el Cloud Run Service y copiar la cuenta de runtime, las variables y
  las referencias a secretos del Worker Pool. Verificar PostgreSQL y LavinMQ con
  `readyz`. Revisión verificada: `notifications-service-00003-dbs`.
- [ ] Verificar una entrega SMTP desde la revisión actual. La prueba queda aplazada
  hasta resolver los problemas con la cuenta de Brevo. La revisión anterior registró aceptación SMTP.
- [x] Configurar facturación por instancia, mínimo y máximo de una instancia, startup
  y readiness en `/internal/readyz`, y liveness en `/internal/livez`.
- [x] Consultar los probes en la revisión activa. Las solicitudes autenticadas dieron
  204 y la solicitud anónima dio 403.
- [x] Restringir invocación de la URL a identidades autorizadas. Documentar la forma de
  consultar los probes con IAM desde un origen permitido. Reservar el acceso del Gateway
  para rutas de negocio.
- [x] **Prueba ASGI.** Simular una falla de PostgreSQL. Comprobar el cambio de
  readiness a 503 y la vuelta a 204, con liveness en 204.
- [ ] **Prueba desplegada.** Verificar 503 y recuperación tras una caída transitoria
  de una dependencia en un entorno de pruebas.
- [x] **Tests locales.** Comprobar el timeout y la recuperación de readiness, liveness
  independiente y la toma del bloqueo antes del DDL. Ejecutar la suite de arranque y cierre.
- [x] Construir la imagen y verificar el comando con y sin `PORT`. Ejecutar el DDL desde
  cuatro arranques concurrentes contra PostgreSQL 17 aislado.
- [ ] **Integración desplegada.** Verificar arranque, cierre y consumo real de correo
  sin tráfico HTTP.
- [x] **Corte y rollback.** Cloud Run Service atiende el tráfico. Conservar el
  Worker Pool escalado a cero para rollback.

## Fase 2. Registrar instalaciones por HTTP

- [x] Definir y documentar la API en OpenAPI, la invocación IAM, el JWT del usuario,
  la vigencia de la instalación en NS y el evento de revocación del `sid`.
- [x] Verificar el despliegue de ambos componentes. NS `f3f0353` quedó en
  `notifications-service-00006-8f5` y Gateway `f44ca4e` en `api-gateway-java-git-00050-5zr`.
- [x] Agregar una migración y los modelos en
  `src/app/adapter/outbound/persistence/{models,migrations}.py`. Guardar instalación,
  usuario, `sid`, plataforma, entorno, token, versión, estado y vigencia.
- [x] Crear `PushInstallationRepository` en `application/port/outbound/`, su adaptador
  SQLAlchemy y los casos de uso de alta, renovación y baja en `application/service/`.
  Aplicar unicidad y actualización atómica para rotación y cambio de cuenta.
- [x] Agregar rutas en `adapter/inbound/web/` y componerlas en `main.py`. El contrato
  propuesto usa `PUT` y `DELETE /api/v1/notifications/installations/{installationId}`.
  Validar identidad confiable, plataforma y token. Impedir bajas o escrituras tardías de
  una asociación anterior. Mantener los probes en la misma app ASGI.
- [x] Validar JWT y revocación en escrituras HTTP. Renovar la vigencia con el mismo
  `sid` y liberar el token de asociaciones vencidas.
- [x] Usar el plazo de vigencia del registro en NS y consumir la revocación del
  `sid` desde un exchange fanout. Persistir la baja y bloquear altas atrasadas.
- [ ] Validar la publicación desde Gateway y el consumo en NS con ambos servicios
  desplegados. La cola de NS debe estar enlazada antes de habilitar al productor.
- [ ] **Prueba manual HTTP.** Con un cliente autenticado, registrar dos instalaciones
  sintéticas, repetir un alta, rotar un token y dar de baja una. Usar Swagger si la ruta
  de Gateway ya está disponible en pruebas.
- [x] **Integración local.** Cubrir HTTP y PostgreSQL 17 real para carreras, credenciales
  inválidas, otra cuenta, versión antigua, otro entorno, revocación al escribir, refresh
  y expiración.
- [x] Agregar diagnósticos estructurados para el registro, la revocación y el correo.
  Correlacionar Gateway y NS por `request_id` o `event_id` según el flujo.
- [x] Versionar un escenario Postman con dos sesiones para comprobar la revocación HTTP,
  la liberación del token tras el evento y la continuidad de la segunda sesión.
  [Colección Postman](../../postman/f2-revocacion-push.postman_collection.json)
- [ ] **Integración desplegada.** Guardar el resultado de una corrida completa de la
  colección contra Gateway. Confirmar el JWT real, el acceso IAM, el 401 de la sesión A
  revocada y la rotación de B con el token liberado. Correlacionar la publicación y el
  consumo por `event_id`. El escenario de instalaciones no usa Brevo.
  [Guía de ejecución](../push-installations.md#prueba-de-punta-a-punta-de-f2-con-postman)

## Fase 3. Consumir DMs con un proveedor simulado

- [x] Documentar la propuesta, el diagrama Mermaid y el payload v1.
  [ADR 0008](../adr/0008-chat-push-events.md) · [AsyncAPI](../asyncapi.yaml)
- [x] Acordar con MS el contrato, los nombres de las colas, la codificación de la
  clave de receptor y la publicación best effort tras el commit. El exchange topic
  se llama `notifications.message.created.v1`.
- [x] Implementar en NS el esquema Pydantic, el exchange topic y la cola compartida
  de DMs. Validar `contentSlice`, versión y correspondencia entre routing key y payload.
- [x] Mantener el binding por destinatario al cambiar su conjunto de ON activas.
  Reconciliar periódicamente altas, bajas, revocaciones y vencimientos.
- [x] Persistir silencios por cuenta y exponer una interfaz autenticada. Validar
  duraciones y aplicar el silencio de autor a los DMs.
- [x] Implementar el caso de uso y el proveedor simulado. Hacer un intento por
  instalación activa elegible y descartar fallos del MVP sin reencolar intencionalmente.
- [ ] **Prueba manual.** Registrar dos ON del mismo receptor, publicar un DM y verificar
  los intentos simulados. Silenciar al autor, repetir y verificar que se omiten los envíos.
  [Guía del simulador](../push-installations.md#simulación-de-dms-en-f3)
- [x] **Integración.** Probar LavinMQ y PostgreSQL reales. Cubrir dos réplicas de NS,
  primer y último registro, silenciados y vencimientos, recortes de 40 y 41 caracteres,
  revocación y regresión del correo.

## Fase 4. Resolver la audiencia de canales

- [x] Acordar con MS el evento de canal y con SS la consulta paginada de lectores por
  LavinMQ. Reusar el patrón de respuestas correlacionadas y consultar membresías
  para reconciliar los bindings. Documentar contratos e invalidaciones.
- [x] Habilitar la cola compartida de servidores. Reconciliar el binding por servidor
  según membresía y cantidad de cuentas con ON activa.
- [x] Cruzar la audiencia autorizada de SS por páginas con las ON vigentes. Excluir
  al autor y aplicar los silencios de servidor, canal y autor por destinatario.
- [ ] **Prueba manual.** Publicar eventos sintéticos de canal general y privado con un
  SS simulado. Cambiar membresía, permisos y silencios y comprobar los intentos.
- [x] **Integración QA.** Probar con MS y SS reales el filtro por lectores, los tres
  silencios, la invalidación tras una expulsión y el retiro del último binding.
- [x] Probar paginación, descarte de resultados parciales y respuesta invalidada
  mientras la consulta estaba en curso.
- [x] Ampliar QA con un cambio de rol que revoca lectura, un evento tardío de un
  canal eliminado y una caída real de SS. Verificar uso de caché vigente, una
  consulta agrupada al vencer la caché, expiración de pendientes y recuperación.
  [Configuración y contratos de F4](../channel-push.md)

## Mejoras del ciclo de vida y reconciliación

El trabajo sobre OR, invalidaciones y persistencia compartida continúa en el
[plan de push sin Redis](plan-push-sin-redis.md).

## Fase 5. Enviar a Firebase Cloud Messaging desde NS

El retiro de esta integración se detalla en el [plan de migración a Expo](migracion-push-expo.md).

- [x] Registrar tokens FCM para Android con el campo `provider` y conservar el
  contrato de las instalaciones Expo existentes.
- [x] Seleccionar el adaptador según el proveedor de la instalación. Agregar FCM
  HTTP v1 con identidad de Cloud Run, timeout y concurrencia acotados.
- [x] Desactivar una instalación ante `UNREGISTERED` si el token y la versión
  siguen vigentes. Registrar errores del proveedor sin tokens ni contenido.
- [x] Cubrir registro, payload, feature flag y respuestas FCM simuladas con tests.
- [ ] Configurar el proyecto Firebase y el permiso de envío de la cuenta de servicio,
  desplegar NS y habilitar `PUSH_FCM_ENABLED` en el entorno de prueba.
- [ ] Verificar entrega real de DMs y canales en Android, con la app en segundo plano
  y cerrada. Verificar un mensaje silenciado y mantener la vista previa apagada
  durante la prueba inicial. [Configuración de FCM directo](../fcm-push.md)
- [x] Ejecutar la suite, el QA efímero, lint, hooks y build. Pasaron 118 tests de
  NS con PostgreSQL y LavinMQ reales (83,26 % de cobertura) y los seis casos
  de Compose con MS, SS y US. El adaptador FCM se probó con respuestas HTTP
  simuladas. Ruff y Semgrep pasaron.

### Adaptador Expo disponible para instalaciones existentes

- [x] Implementar `ExpoPushSender` en `adapter/outbound/integration/`. Configurar
  timeout, concurrencia y credenciales en `src/app/core/config.py` y Secret Manager.
- [x] Registrar resultados del intento y los fallos del proveedor sin exponer tokens
  ni contenido. Incorporar un interruptor de push por entorno.
- [x] Verificar el envío con respuestas simuladas de Expo. Cubrir timeout, rate limit,
  ticket malformado y rechazo por token inválido.
  [Configuración y contrato de Expo](../expo-push.md)

## Fase 12. Mostrar la vista previa del mensaje (JIRA-370)

- [x] Incluir siempre el `contentSlice` de MS en el cuerpo de los avisos de DM y
  canal por Expo y Web Push. Usar el cuerpo genérico si el recorte está vacío
  o solo contiene espacios en blanco.
- [x] Comprobar desde la configuración de NS que ambos proveedores reciben el
  cuerpo esperado y los mismos datos de navegación.
- [ ] Verificar con mensajes sintéticos en un teléfono con la app en segundo
  plano o cerrada y en un navegador con la pestaña cerrada. Probar DM, canal,
  mensaje con solo adjunto y recorte vacío. Comprobar el texto con la pantalla
  bloqueada cuando los ajustes del sistema lo permiten y después de
  desbloquear cuando el sistema oculta la vista previa.

[Verificación por cliente](../expo-push.md#vista-previa-del-mensaje)
