# Plan de implementación de push sin Redis en NS

## Alcance y acuerdos

Cambiar el ciclo de vida de las instalaciones, la coordinación de permisos y el
mantenimiento de bindings. NS conserva el envío por Expo y Web Push y la política
best-effort de push. El flujo de correo queda fuera de esta migración.

| Decisión | Garantía |
| --- | --- |
| Oyente Registrado (OR) independiente | Lease de **15 días** desde el último registro o renovación válida. El frontend renueva con sesión autenticada cuando resta **un día o menos**. El destino push y la sesión autenticada tienen vigencias propias. |
| Cese explícito | NS responde OK a la pausa HTTP una vez guardada. Las nuevas selecciones respetan el silencio; un push ya aceptado por el proveedor puede llegar. Desinstalar o cancelar la suscripción web corta la recepción en el dispositivo. |
| Logout y permisos | Los avisos son **best-effort**. Cerrar sesión no promete dar de baja el OR. El OK de SS confirma el cambio en SS. |
| Membresías | Proyección mínima en PostgreSQL de NS, con TTL y fallback inicial de **12 h**. Los bindings solo deciden qué eventos entran. |
| Lectores efectivos | SS es la autoridad. La audiencia de canal tiene TTL absoluto de **6 h** desde una respuesta válida. Ante entrada ausente, vencida, invalidada o dudosa, revalidar al primer uso. Si no hay autorización vigente, omitir el push. |
| Generación de permisos | Avance diario a las **03:00 de Argentina**, con recuperación de la última ventana vencida. NS asigna la generación y la adopta al confirmar su activación. |
| Reintentos de SS | Ocho despachos totales con incrementos de 15 min y espera máxima de 60 min. Se conserva el trabajo para recuperación tras el agotamiento. |
| Transporte | LavinMQ es el camino base. Evaluar el HTTP directo de SS a NS bajo una flag deshabilitada por defecto. Ambos transportes usan la misma identidad de cambio. |

El [glosario](../glossary.md) define los términos. La instalación se identifica
por entorno, cuenta e ID de instalación. Su versión evita que una renovación
atrasada sobrescriba una pausa, una baja o un cambio de cuenta. La pausa explícita
es una preferencia durable y la renovación conserva su valor.

**Orden de trabajo.** F1 habilita el nuevo contrato en NS y su consumo en el
frontend. F2 y F3 preparan la proyección y la recepción de cambios. F4 integra
el productor y el reintento de SS. F5 instala los respaldos y F6 hace el corte.
Los checkboxes **B** bloquean la salida de la fase. Los **NB** pueden diferirse
si se registra la razón y su efecto. Marcar tareas solo con evidencia.

## Contratos y dependencias entre servicios

- **Gateway** es la autoridad de autenticación del usuario y revocación de
  acceso a la API. NS no reautentica al usuario ni consulta la Redis de GW
  después del corte F6. No se agrega una credencial breve de usuario. El
  acceso HTTP de negocio se restringe a GW mediante la identidad de servicio
  y los permisos efectivos de invocación. GW transmite el username canónico
  y el SID de su principal autenticado mediante `X-Discordia-Username` y
  `X-Discordia-Session-Id`; los valores aportados por el cliente no son
  confiables. NS valida la forma de esa identidad y autoriza titularidad,
  sesión cuando corresponda, versión y entorno, sin comprobar nuevamente
  contraseña, JWT o revocación. GW rechaza JWT vencidos o revocados antes del
  proxy y falla cerrado si no puede comprobar revocación. La revocación de
  la API y la baja de push por logout tienen garantías distintas. Ver la
  [auditoría de acceso y pendientes del corte](../gateway-access-audit.md).
- **Puertos de identidad entre servicios.** El emisor de la llamada depende de
  un puerto que obtiene una credencial de servicio para el destino. En Gateway
  reutilizar `ServiceIdentityTokenProvider`. Si SS usa HTTP directo, definir
  el puerto equivalente en SS. Cloud Run verifica la identidad de servicio
  de GW antes de entregar la petición a NS; no se duplica esa validación en
  un caso de autenticación de usuario de NS. El adaptador HTTP de NS traduce
  la identidad aportada por GW a un principal independiente del transporte
  para los casos de uso. Si se habilita HTTP directo de SS, se necesita una
  autorización de servicio por ruta que impida usarlo para actuar como GW. Los
  adaptadores y el wiring contienen SDKs, metadatos, STS, audiencias y headers
  de cada proveedor. Los casos de uso reciben identidades confiables y reglas
  de autorización independientes del proveedor. Seleccionar el adaptador por
  configuración. Probar que el mismo flujo funciona con un proveedor de prueba
  sin cambiar rutas ni casos de uso.
- **Azure → GCP.** Gateway usa su identidad administrada de Azure
  (`id-api-gateway`). Google Security Token Service intercambia su credencial
  mediante Workload Identity Federation. Gateway impersona la cuenta de servicio
  de invocación de GCP y obtiene un ID token con `generateIdToken` para la
  audiencia de Cloud Run de NS. La identidad federada tiene `roles/iam.workloadIdentityUser`
  sobre esa cuenta y la cuenta tiene `roles/run.invoker` sobre NS.
  En Gateway se configura `NOTIFICATIONS_SERVICE_URI` con el origen HTTPS de NS,
  `NOTIFICATIONS_CLOUD_RUN_IAM_ENABLED=true` y
  `NOTIFICATIONS_CLOUD_RUN_IDENTITY_PROVIDER=azure-federation`. El proveedor usa
  `AZURE_FEDERATION_MANAGED_IDENTITY_CLIENT_ID`, `AZURE_FEDERATION_TOKEN_RESOURCE`,
  `GOOGLE_FEDERATION_PROVIDER_RESOURCE` y `GOOGLE_FEDERATION_SERVICE_ACCOUNT`.
  El recurso de Entra debe coincidir con la audiencia que admite el proveedor
  de Google. Restringir la federación a la identidad administrada de Gateway.
  El ID token va en `X-Serverless-Authorization` para Cloud Run. El JWT del
  usuario solo llega a GW en `Authorization`. En F6 GW elimina ese header al
  reenviar a NS y aporta las dos cabeceras del principal. El permiso
  IAM para invocar Cloud Run no otorga por sí solo derecho a modificar un OR.
  El retiro de Redis para verificar sesiones requiere completar el contrato
  de identidad aportada por Gateway en F6 y verificar el acceso exclusivo de GW.
  El HTTP directo opcional de SS requiere su
  propia identidad de Azure, permisos de invocación limitados a NS y
  autorización de aplicación para invalidaciones. LavinMQ sigue siendo el
  transporte base.
- **SS** conserva la autoridad sobre membresías y lectores efectivos. Los
  snapshots y los avisos versionados deben traer identidad, alcance, generación
  de permisos y revisión comparable para el agregado que cambia. Si hay deltas,
  detectar brechas y recuperar un snapshot completo. El protocolo de asignación
  y activación viaja por LavinMQ y se define en F3. SS lo ejecuta en F4.
- **MS** conserva el formato de los mensajes de DM y canal. NS sigue excluyendo
  al autor y aplicando silencios e instalaciones vigentes al enviar.
- **Frontend** renueva solo su instalación. Tras un cambio de permisos
  confirmado por SS, puede pedir la invalidación auxiliar si esa opción se
  habilita. NS verifica que el solicitante pueda administrar ese alcance con
  SS. La petición solo invalida. La audiencia nueva sale de SS. Los avisos
  duplicados de HTTP y Lavin para la misma revisión convergen.

## F1 · OR independiente y pausa explícita

**Problema.** La vigencia de una instalación push depende de la sesión que la
registró y renovar en cada refresh añadiría escrituras innecesarias.

**Propuesta.** Mover el ciclo de vida del OR a PostgreSQL de NS y conservar el
control de versión del registro. Usar la sesión vigente para autorizar las
mutaciones del titular. Mantener logout como aviso best-effort. Una revocación
tardía de una sesión anterior debe afectar solo la asociación que le correspondía,
sin borrar una instalación reasociada legítimamente a una sesión posterior.

**Aceptación.** Registro o renovación válida extiende 15 días. La renovación
prematura no escribe. Con OK de pausa, la nueva selección de destinatarios
excluye el alcance pausado. Refresh y redelivery conservan la pausa. Reactivar
requiere una acción explícita.

La pausa se aplica a esta instalación de la cuenta. El `sid` conserva la
última asociación para el logout best-effort. El vencimiento sale del registro
en NS. Android y web guardan el vencimiento devuelto por NS para evitar
solicitudes de renovación prematuras. Al iniciar sesión, comprueban la
asociación de la instalación con la sesión actual. En Android la pausa y la
reactivación son acciones explícitas en el perfil del dispositivo. El
navegador mantiene sus controles nativos para retirar el permiso. Aplicar primero la migración aditiva y actualizar todos los consumidores
de NS antes de exponer el control de pausa al frontend. Una revisión anterior
seguiría seleccionando instalaciones pausadas. Ante una reversión, usar una
revisión que aún respete la pausa. Validar que `PUSH_INSTALLATION_TTL_DAYS`
esté ausente o valga 15. Las filas previas conservan su fecha, incluso si se
registraron con otro plazo. La nueva vigencia se aplica cuando se registran o
renuevan según el contrato.

- [x] **B · 1.1 · NS.** Escribir pruebas de reloj y ETag para registro, renovación, vencimiento, desinstalación o destino inválido, logout perdido, logout viejo tras reasociación, pausa duplicada y carrera entre pausa y renovación.
- [x] **B · 1.2 · NS.** Migrar instalaciones activas por etapas sin revivir vencidas ni borrar preferencias. Separar lease, versión y estado de pausa en persistencia. Definir cómo conviven las revisiones y comprobar que el corte no amplíe la vigencia de instalaciones antiguas accidentalmente.
- [x] **B · 1.3 · NS.** Extender el servicio y adaptador HTTP en `application/service/push_installations.py` y `adapter/inbound/web/push_installations.py`. Responder OK de pausa solo tras commit. Mantener el control de titularidad, concurrencia y reactivación explícita.
- [x] **B · 1.4 · Frontend.** Probar y conectar renovación tras login o refresh cuando reste un día o menos. Distinguir reintento de registro, renovación y pausa en la UX. Registrar o recuperar la instalación después de caducar sin reactivar una preferencia pausada.
- [ ] **NB · 1.5 · NS y frontend.** Instrumentar conteos de escrituras evitadas y dispositivos que caducan sin renovar para revisar el plazo. Diferido hasta disponer de una línea base; no bloquea F1.

**Verificación local.** NS y PostgreSQL cubren migración, renovación a un día,
vencimiento, ETag, pausa, invalidación de destino y logout tardío. El frontend
cubre la ventana de renovación, refresh, recuperación de ETag y pausa HTTP.
También pasaron las integraciones de PostgreSQL y LavinMQ y los seis casos del
Compose de QA con NS, MS, SS y US.
La verificación del recorrido desplegado por el Gateway y con un APK se realiza
al desplegar el nuevo contrato.

## F2 · Reemplazar por PostgreSQL el estado compartido de Redis

**Problema.** La renovación de membresías rehace el cálculo global y Redis
también coordina lectores, correlaciones y espera de mensajes de canal.

**Propuesta.** Persistir snapshots de membresía por usuario y audiencia por
canal, con revisión, generación y vencimiento. Registrar consultas, correlaciones
y mensajes pendientes en tablas de vida acotada. La generación local es una
etiqueta por clave comparada por igualdad. La revisión de SS ordena cambios de
origen. Guardar la correlación y consultar el resultado desde cualquier réplica.

**Aceptación.** Una respuesta tardía o incompleta nunca reactiva una generación
invalidada. La caché local, si se incorpora, respeta el vencimiento y la revisión
compartida. Dos réplicas comparten una consulta en frío y no pierden el trabajo
confirmado ante reinicio.

**Transición.** `PUSH_PERMISSION_POSTGRES_ENABLED=true` activa el adaptador
PostgreSQL para los dos flujos de permisos. El valor por defecto conserva el
adaptador anterior hasta coordinar el corte. Usar el mismo adaptador en todas
las réplicas del entorno, ya que la cola de control entrega respuestas a
cualquier réplica. Redis continúa verificando las revocaciones de sesión
hasta F6. Si se revierte el adaptador, invalidar las audiencias y membresías
del prefijo legado antes de volver a procesar entregas. El prefijo de
revocaciones de sesión es independiente.

PostgreSQL conserva la espera y el ID del pedido correlacionado en el mismo
commit. NS publica fuera de la transacción, con confirmación de LavinMQ,
y luego confirma la entrega de entrada. Ante caída o error de publicación,
la reentrega usa el mismo ID dentro del plazo. Los cursores repetidos,
resultados incompletos y generaciones invalidadas se descartan. Al
arrancar se marcan dudosas las audiencias previas y se revalidan a demanda.
El presupuesto de las esperas se mide desde la admisión de la primera
solicitud y se conserva entre páginas y al reiniciar. El respaldo de
publicaciones sin una reentrega recuperable y la limpieza física de
entradas vencidas corresponden a F5.

Los mensajes v1 de SS traen correlación. El estado admite revisión comparable
y verifica su orden cuando se informa. Incorporar y validar esa revisión en
el contrato entre servicios corresponde a F3. La verificación por generación
local sigue vigente durante la transición. La comparación de revisiones usa
la fila localizada por clave de alcance. Los índices de vencimiento quedan
disponibles para F5.

- [x] **B · 2.1 · NS.** Escribir pruebas de expiración, respuesta fuera de orden, páginas incompletas, consultas concurrentes, caída entre commit y publicación y recuperación en otra réplica.
- [x] **B · 2.2 · NS.** Agregar migraciones e índices de entorno, identidad, revisión y vencimiento. Incluir un reclamo único de consulta activa por alcance y generación. Separar el nuevo puerto del adaptador en `adapter/outbound/persistence/`.
- [x] **B · 2.3 · NS.** Registrar de forma transaccional espera y solicitud correlacionada antes del ACK de admisión. Publicar la consulta fuera de la transacción con recuperación de pendientes. Aplicar respuestas completas con comparación atómica y presupuesto de espera acotado. Conservar el límite de 15 s por mensaje como punto de partida y descartar pendientes vencidos.
- [x] **B · 2.4 · NS.** Aplicar TTL de 12 h a membresía y 6 h a lectores. Ante brecha conocida o continuidad dudosa al reiniciar, marcar la audiencia dudosa y revalidar a demanda. Seleccionar destinatarios solo desde una audiencia vigente y aplicar instalaciones y silencios actuales.
- [ ] **NB · 2.5 · NS.** Evaluar una copia local solo si reduce costo medido y preserva el control de vigencia entre réplicas. Medir también consultas a Neon por mensaje. Diferido hasta tener una línea base con carga representativa. El adaptador PostgreSQL usa una lectura de audiencia en el recorrido caliente más la selección de destinos cuando corresponde.

**Verificación local.** Suite de NS con PostgreSQL y LavinMQ en Docker,
121 casos y 84,36 % de cobertura. Compose de QA con MS, SS, US y NS,
seis casos con PostgreSQL y seis con Redis. El QA con PostgreSQL
verificó también la pérdida temporal de SS y el descarte de esperas vencidas.

## F3 · Aplicar invalidaciones y reconciliar bindings de forma incremental

**Problema.** Cambiar una membresía vuelve a leer usuarios ajenos y puede
dejar en desorden el snapshot, los bindings y el aviso a SS.

**Propuesta.** Dedupe por identidad del evento. Aplicar revisión y guardar el
snapshot o la invalidación que corresponda, el trabajo de binding pendiente
y la confirmación para SS dentro de la misma transacción. Calcular el delta
de servidores del usuario, incluyendo transiciones de instalación activa. Un
cambio de lectores de canal invalida audiencia y puede dejar intactos los bindings.

**Aceptación.** Un servidor conserva su binding mientras otra cuenta activa lo
necesite. El efecto posterior en Lavin es idempotente. La confirmación de NS a
SS significa **actualización de los registros confirmada en PostgreSQL**.

**Contrato durante la transición.** El evento de SS `server.authorization.changed.v1`
ya trae `eventId`, `serverId`, `channelIds`, `usernames` y `reason`. NS
usa el ID para deduplicar en el inbox. Si SS enumera canales, NS invalida
esas audiencias. Si la lista está vacía, aplica la invalidación al servidor.
Un cambio de rol o de permisos de canal invalida lectores. Un alta o baja
de membresía también invalida las membresías de las cuentas indicadas.
El ACK de entrega se hace después del commit del inbox y la invalidación.

### Generación de permisos y revisiones

La **generación de permisos** es un número asignado por NS para el par SS–NS
de cada entorno. Ordena los períodos en los que SS publica permisos. La
**generación local de F2** sigue siendo la etiqueta que NS usa para descartar
una consulta invalidada en un alcance. La **revisión de SS** ordena cambios
dentro de la misma generación de permisos y el mismo alcance. Para lectores
se compara dentro del servidor y para membresías dentro de cada cuenta.

SS conserva los contadores al avanzar la generación. Incrementa la revisión
en la misma transacción que cambia los permisos y lee la revisión y el
snapshot desde una vista consistente. En un aviso de membresía incluye la
revisión mínima esperada por cuenta. En su respuesta incluye la revisión
observada. NS acepta una revisión igual o superior dentro de la generación
adoptada. Al cambiar de generación, una revisión numéricamente menor puede
ser válida. El ID de la obligación identifica el trabajo y la correlación
identifica la consulta o el intercambio.

### Asignación y activación en NS

El [contrato AsyncAPI v2](../asyncapi-permissions-v2.yaml) usa los exchanges
existentes `server.events` y `request-to.server`. El modo v2 se valida con un
productor de prueba sobre LavinMQ. Habilitar `PUSH_PERMISSION_V2_ENABLED=true`
solo después de integrar el productor de SS en F4, con el adaptador de
permisos en PostgreSQL y una conexión directa a la base de NS. El worker
usa un bloqueo de sesión para serializar los efectos AMQP fuera de las
transacciones que guardan el trabajo. Aplicar la misma configuración a todas
las réplicas del entorno. Tras el corte, SS expresa el borrado de canal como
un cambio v2 acotado al canal afectado.

1. NS parte de la **generación 1** para las audiencias legadas. El primer
   arranque coordinado de las versiones nuevas solicita y activa la
   **generación 2** por el mismo protocolo. Durante el corte, las réplicas de
   NS deben aplicar la misma regla de vigencia. Tras adoptar la generación 2,
   los mensajes legados sin generación quedan cercados como generación 1.
2. SS solicita la siguiente generación por LavinMQ con una identidad estable
   de operación. NS guarda la asignación en una transacción por entorno y
   devuelve el mismo número al recibir un duplicado. Persiste por separado la
   última generación asignada y la última adoptada.
3. SS guarda la asignación y el aviso explícito de activación en el mismo
   commit. NS verifica que la asignación sea suya, adopta el avance de forma
   monotónica y confirma después del commit. Un aviso duplicado recupera el
   resultado de la activación. Una asignación pendiente deja vigente la
   generación adoptada. Al adoptar una nueva, NS deja de usar las audiencias y
   membresías de la anterior y vuelve a pedir los permisos a demanda, sin
   un barrido general para rellenarlos. NS informa la generación vigente
   cuando SS la consulta.
4. Si el mensaje quedó atrás, NS devuelve `GENERACION_PASADA` con la identidad
   de la obligación y la generación adoptada. El rechazo se publica desde
   outbox. Una confirmación atrasada se correlaciona con la generación del
   envío y no cierra una obligación que SS ya está reprocesando en la nueva.

La confirmación de negocio identifica el evento original y sale del outbox
después de guardar el resultado en NS. La aplicación de bind/unbind sigue su
propio estado. F4 detalla la cadencia y los reintentos del lado de SS.

- [x] **B · 3.1 · NS.** Escribir pruebas de dos cuentas en el mismo servidor, último OR desactivado, cambio solo de lector, duplicado concurrente y revisión vieja tras una nueva. Forzar caída antes y después del commit y repetir la entrega.
- [x] **B · 3.2 · NS.** Aplicar el contrato en `adapter/inbound/messaging/` y usar inbox/outbox en persistencia.
  - [x] **B · 3.2.1.** Admitir el evento v1 en el inbox y cercar las audiencias y membresías afectadas en la misma transacción. Verificar deduplicación y rollback.
  - [x] **B · 3.2.2 · NS.** Versionar y probar el contrato LavinMQ de asignación, activación, consulta de generación, avisos y snapshots con revisión, confirmación y rechazo. Documentar routing, campos, claves de idempotencia y convivencia con v1. La integración con el productor SS se prueba en F4.
  - [x] **B · 3.2.3 · NS.** Persistir la asignación y la adopción por entorno. Probar el corte de 1 a 2, dos solicitudes concurrentes, pérdida de respuestas, reenvío de una ventana ya asignada, activación fuera de orden y una respuesta con revisión menor en una generación mayor. Cercar las copias previas en el recorrido de lectura y aplicar la revalidación a demanda.
  - [x] **B · 3.2.4 · NS.** Mantener el evento de membresía pendiente hasta persistir una respuesta que cubra la revisión requerida en la generación adoptada. Aplicar el cambio de lector al cercar el snapshot. Guardar la confirmación o el rechazo en la misma transacción que el resultado.
- [x] **B · 3.3 · NS.** Calcular por delta el estado deseado de DM y servidor, con conteo de cuentas activas. Guardar las operaciones necesarias y ejecutar bind/unbind fuera de transacción. Confirmar resultados por identidad para que no gane un efecto obsoleto.
- [x] **B · 3.4 · NS.** Despachar confirmaciones y rechazos desde el outbox. Probar que un replay recupera el mismo resultado si el acuse de negocio se perdió y que un mensaje de una generación anterior no modifica el estado adoptado.
- [ ] **NB · 3.5 · NS y frontend.** Agregar invalidación HTTP auxiliar tras el OK de SS bajo alcance explícito y autenticado. Probar autorización de administrador, revocación concurrente, solapamiento con Lavin y NS caído. Diferida hasta probar el intercambio con SS y el contrato de autenticación del HTTP opcional.

**Verificación en NS.** 131 pruebas con PostgreSQL y LavinMQ en Docker y
87,05 % de cobertura. El recorrido v2 contra un productor de prueba verificó
asignación, activación, consulta de membresía, confirmación reproducible y
entrega de canal mediante un binding real. Las pruebas de PostgreSQL
cubrieron asignaciones concurrentes, descartes de revisiones viejas, fallos
de publicación tras el commit y baja del binding al quedarse sin cuentas
activas. Los seis casos del Compose con los servicios reales verificaron la
compatibilidad v1. El corte de producción requiere el productor de SS en F4.

## F4 · Retry de cambios de permisos en SS

**Problema.** Un cambio confirmado en SS puede perder su publicación o su
confirmación de aplicación. También pueden caer Lavin o NS por separado.

**Propuesta.** Guardar cambio y obligación en el outbox de SS en un commit.
Despachar inmediatamente y programar en Lavin una comprobación diferida del
resultado. Cada comprobación cierra si tiene confirmación y reenvía la misma
obligación si falta. Si la generación sigue vigente, el reenvío conserva
`event_id`, revisión y cuerpo. Si quedó atrás, conservar el ID de la
obligación y volver a calcular el contenido desde el estado vigente antes de
publicarlo en la generación actual.

| Despacho | Espera desde el anterior | Tiempo acumulado |
| --- | --- | --- |
| 1 | inmediato | 0 min |
| 2 | 15 min | 15 min |
| 3 | 30 min | 45 min |
| 4 | 45 min | 1 h 30 min |
| 5 | 60 min | 2 h 30 min |
| 6 | 60 min | 3 h 30 min |
| 7 | 60 min | 4 h 30 min |
| 8 | 60 min | 5 h 30 min |

**Aceptación.** El OK del cambio de permisos confirma SS. La propagación a NS
sigue siendo best-effort aun con reintentos. El octavo despacho deja margen
nominal frente a 6 h y una falla prolongada puede consumirlo. La alerta de
agotamiento ocurre tras la espera de confirmación del último despacho y deja
una obligación recuperable.

```mermaid
sequenceDiagram
    participant S as SS
    participant L as LavinMQ
    participant N as NS
    participant P as PostgreSQL de NS
    S->>S: Confirmar permisos y obligación outbox
    S->>L: Publicar cambio y programar comprobación
    L->>N: Entregar cambio
    N->>P: Aplicar revisión y guardar confirmación en el mismo commit
    N->>L: Confirmar aplicación a SS
    L->>S: Guardar respuesta correlacionada
    L->>S: Entregar comprobación diferida
    alt Hay confirmación registrada
        S->>S: Cerrar obligación
    else Falta confirmación y quedan intentos
        S->>L: Reenviar cambio y agendar próxima comprobación
    else Se agotaron los intentos
        S->>S: Alertar y conservar obligación para recuperación
    end
```

### Integración con el contrato de NS

SS publica y consume los mensajes del [contrato v2](../asyncapi-permissions-v2.yaml).
La adopción y el resultado de una obligación se correlacionan por ID y
generación. La integración conjunta prueba el primer corte y el replay real
desde el outbox de SS antes de habilitar v2 en producción.

### Ventana diaria y recuperación en SS

- **Cadencia.** Crear la tarea a las **03:00 de Argentina**
  (`America/Argentina/Buenos_Aires`). La clave se deriva del entorno y la
  fecha local de la ventana. Una réplica reclama la tarea con token y lease.
  La clave impide repetir un avance completado. El lease permite recuperar
  una ejecución interrumpida. Crear la tarea y guardar la publicación en el
  outbox en el mismo commit.
- **Arranque.** Retomar tareas pendientes y recuperar la última ventana
  vencida si SS estaba apagado. El arranque por sí solo conserva la generación.
  Reconstruir la clave desde el calendario permite recuperar la tarea aunque
  el backup de SS no la incluya. La próxima ventana sigue siendo a las
  **03:00 del día siguiente**. Si SS recupera hoy a las 08:00, el próximo
  avance sigue fijado a las 03:00, según el calendario local. Si la ventana
  ya fue asignada en NS, NS devuelve la misma generación. Una restauración silenciosa que recupera una
  ventana ya ejecutada converge cuando se active el siguiente avance.
- **Cierre y fallos.** Una ventana se completa tras guardar la confirmación
  de adopción de NS. El publisher confirm de LavinMQ confirma recepción por
  el broker. Si falta la respuesta de negocio o falla el transporte, conservar
  la tarea y reintentar con backoff. El circuit breaker pausa nuevos intentos
  tras fallas repetidas y permite una prueba al vencer la pausa. Evitar bucles
  de consulta mientras se espera. Las 03:00 marcan el inicio del intento y la
  recuperación depende de que SS, NS y LavinMQ vuelvan a estar disponibles.
- **Generación pasada.** Ante un rechazo que indica una generación mayor
  que la guardada, SS registra o reabre una tarea compartida de sincronización
  y guarda la señal al Lavin interno en la misma transacción. El worker
  reclama la tarea antes de consultar a NS. Una vez sincronizado, relee los
  permisos y publica las obligaciones pendientes con su ID original y datos
  de la generación vigente. Si SS ya conoce la generación indicada, puede
  despachar la relectura sin otra consulta de generación.
- **Restauración.** Hasta el próximo avance exitoso, una restauración dentro
  de la misma generación puede dejar permisos de NS desactualizados. Un push
  ya entregado queda fuera de la recuperación. El avance diario evita que
  el DBA tenga que preparar una tarea antes de restaurar. Si se requiere
  un corte inmediato, pedir un avance explícito con un ID de operación de
  restauración y esperar a que NS confirme su activación antes de reabrir
  tráfico. El avance manual usa el mismo protocolo.

- [x] **B · 4.1 · SS.** Escribir pruebas de commit fallido, caída tras el commit, confirmación perdida, reenvío duplicado, dos réplicas, rechazo terminal y agotamiento de los ocho despachos.
- [x] **B · 4.2 · SS.** Implementar obligación y outbox junto al cambio de permisos. Guardar próximo vencimiento, estado de confirmación, cantidad de intentos y motivo del último fallo. Coordinar el reclamo por identidad, token y lease.
  - [x] **B · 4.2.1 · SS.** Persistir revisiones por servidor y cuenta en la transacción del permiso. Servir snapshots con generación y revisión desde la misma vista. Publicar avisos v2 con la revisión mínima por cuenta y representar el borrado de canal como invalidación de su audiencia.
  - [x] **B · 4.2.2 · NS y SS.** Verificar el intercambio v2 con el productor real de SS, incluido el corte de generación 1 a 2 y la activación de una ventana recuperada, antes de habilitar v2.
- [x] **B · 4.3 · SS.** Programar las comprobaciones diferidas y consumir la confirmación idempotentemente. Usar routing comprobable y distinguir publisher confirm, ACK de entrega y confirmación de aplicación. Reusar el mismo cambio si un resultado de transporte es ambiguo.
- [x] **B · 4.4 · SS.** Emitir un log de alerta al agotar intentos o ante fallo terminal con código y event ID. Conservar el registro para reconciliación y evitar ciclos infinitos de una solicitud inválida.
- [ ] **NB · 4.5 · SS y NS.** Habilitar la optimización HTTP solo con flag y contrato autenticado. Conectar emisor y verificador mediante los puertos de identidad. Un despacho lógico puede intentar HTTP y recurrir a Lavin tras timeout o falla transitoria. Probar que un timeout tras commit no duplica efectos ni presupuesto. Diferida. La integración actual usa LavinMQ.
- [x] **B · 4.6 · SS.** Implementar la tarea diaria, la recuperación al arrancar y el cierre tras confirmación de NS. Probar dos réplicas, SS apagado a las 03:00, restore que pierde la tarea local, circuito abierto y respuesta de activación perdida.
- [x] **B · 4.7 · SS.** Consumir `GENERACION_PASADA` de forma idempotente, persistir la sincronización y encolar el worker interno. Probar señales duplicadas, rechazo tardío, relectura real de permisos y reenvío con la misma identidad de obligación.

**Verificación local de F4.** SS pasó 751 pruebas con PostgreSQL y LavinMQ,
Spotless y el umbral de JaCoCo. Los tres casos de Docker con NS y SS reales
cubren la activación inicial, el acuse de una membresía y su binding AMQP,
la comprobación en la cola de retry y el reprocesamiento con el mismo ID
tras un avance de generación. También cubren la pérdida del acuse de
permisos seguida de un reinicio de NS y la pérdida del acuse de activación
seguida de un reinicio de SS. Para repetir la suite, ejecutar
`QA_PUSH_PERMISSION_POSTGRES_ENABLED=true QA_PUSH_PERMISSION_V2_ENABLED=true uv run --locked pytest --qa-compose tests/qa/test_push_permissions_v2_qa.py -q -s`
con los contextos locales del [Compose de QA](../qa-compose.md). Las flags
de producción quedan deshabilitadas hasta el corte coordinado.

## F5 · Pollers de respaldo sin barridos permanentes

**Problema.** Una señal puede perderse después del commit o no despertar a
una réplica. La reparación periódica debe evitar consultas en reposo frecuentes.

**Propuesta.** Coordinar ventanas por entorno y tipo de trabajo. NS repara
snapshots faltantes, vencidos o pendientes, cambios de binding inconclusos y
bindings que dejaron de ser necesarios tras vencer un OR. SS recupera
comprobaciones diferidas y obligaciones sin confirmación. Usar **12 h** como
intervalo inicial de respaldo, independiente del retry por evento y del TTL
de lectores. El respaldo despacha trabajo registrado. Los workers aplican
los cambios. La ventana diaria de generación pertenece a F4 y conserva su
propia cadencia. El respaldo puede recuperar señales pendientes de esa tarea
sin asignar otra generación para la misma ventana.

**Aceptación.** Las réplicas comparten una ventana durable y procesan lotes
indexados. Se recorren los elegibles hasta agotar el corte de la ventana,
sin dejar una cola de pendientes solo porque se llenó el primer lote. Ante
indisponibilidad, se conserva el trabajo y se espera con backoff acotado.

- [x] **B · 5.1 · NS y SS.** Escribir pruebas de ventana compartida, dos réplicas, varios lotes, proceso caído tras el reclamo, broker caído y señal diferida perdida.
- [x] **B · 5.2 · NS.** Implementar el respaldo de snapshots y aplicación de bindings por pendientes y vencimientos indexados. Coordinar cada tipo por entorno con ventana durable y leases recuperables. Mantener el vencimiento del OR en la selección de destinatarios aunque el binding se retire más tarde.
- [x] **B · 5.3 · SS.** Recuperar publicaciones, comprobaciones o confirmaciones pendientes después de una caída. Distinguir atrasos del broker de fallos terminales. Reabrir trabajo agotado solo bajo la política de recuperación acordada y preservar la identidad al repetirlo.
- [ ] **B · 5.4 · NS y SS.** Medir lecturas en reposo, uso de Neon, consultas a SS, eventos de control y tiempo de recuperación. Verificar que un caso sin actividad se limite a las ventanas de respaldo configuradas.

**Operación.** El respaldo corre a las 00:00 y 12:00 UTC y retoma la
ventana vigente al arrancar. En Argentina son las 09:00 y 21:00. PostgreSQL fija el corte y coordina los leases.
Si se pierde un lease, otra réplica retoma el mismo corte. Ante una falla
de la ventana, la comprobación se espacia entre dos y diez minutos. Los
reintentos por operación conservan la política de F4.

- NS separa la reparación de bindings vencidos de la recuperación de
  membresías. Avanza por cursor en páginas de 100 cuentas y guarda la cola
  de trabajo junto con ese cursor. El worker aplica los efectos pendientes
  de LavinMQ y publica confirmaciones desde el outbox. Si se perdió el aviso
  de una membresía, el respaldo vuelve a solicitarla para oyentes activos
  o para obligaciones de permisos todavía abiertas. Los snapshots de lectores
  vencidos se vuelven a consultar cuando llega un mensaje de ese canal.
- SS reutiliza el despacho de obligaciones y de tareas de generación
  elegibles al corte. Conserva los IDs en los reenvíos y mantiene las
  obligaciones agotadas disponibles para diagnóstico. La ventana de respaldo
  preserva las 03:00 de Argentina como horario del avance de generación.

La instrumentación registra `push.permissions.recovery_staged` en NS y
`push.permissions.recovery_dispatched` en SS. Las pruebas locales verifican
la espera hasta la próxima ventana, los reclamos entre réplicas, el
backoff ante fallos simulados y la recuperación de snapshots y bindings
en LavinMQ con NS y SS reales. La medición de Neon y del
tráfico entre servicios queda abierta para el entorno desplegado. Los
timers anteriores se retiran en F6.

## F6 · Corte y retiro de Redis y timers viejos en NS

**Problema.** Redis sigue participando en el acceso a la API y en el control
de push mientras conviven las revisiones. Un corte parcial puede reabrir
sesiones revocadas o dejar el mismo trabajo en dos schedulers.

**Propuesta.** Dejar la autenticación y revocación de usuario exclusivamente
en GW. NS recibe su principal y conserva la autorización de instalaciones y
preferencias, sin validar nuevamente el JWT ni consultar Redis. No emitir una
segunda credencial de usuario. Sustituir `AccessTokenVerifier` y
`RedisSessionRevocations` por el contrato de cabeceras reconstruidas en GW.
Por indicación del usuario, implementar localmente sin cambiar IAM ni agregar
pruebas de seguridad de invocación. La revisión de acceso exclusivo de GW es
una precondición del despliegue, no de esta implementación local.
Desplegar primero compatibilidad de persistencia y
consumo en NS, después el productor de SS y la renovación del frontend.
Conmutar por entorno y retirar los componentes viejos una vez verificada la
ruta nueva. Retener datos durante la ventana de reversión.

**Aceptación.** NS opera sin cliente, credencial ni dependencia Redis. GW
rechaza las sesiones inválidas antes de reenviar; Cloud Run rechaza las
invocaciones de aplicaciones distintas de GW. NS recibe identidad confiable
y conserva el rechazo de operaciones sin autorización sobre sus recursos. La conciliación
programada se limita a los respaldos nuevos. El correo conserva sus retries.

**Precondición operativa del corte.** Revisar IAM efectivo de NS, proyecto,
organización e impersonación de las cuentas de GW. La
[auditoría del 25/11/2026](../gateway-access-audit.md) encontró rechazo anónimo
pero también acceso por otras identidades de aplicaciones. El usuario difirió
los cambios de cuentas y permisos; no realizarlos como parte de esta tarea.
`ingress=all` con IAM es compatible con GW en Azure. La exclusividad depende
de permisos efectivos, no solo del binding propio de NS. Resolver también el
acceso operativo a probes. Mantener deshabilitado el HTTP opcional de SS hasta
tener autorización por ruta; un permiso IAM no distingue rutas de negocio.

**Estado de implementación.** El contrato local usa `X-Discordia-Username`
y `X-Discordia-Session-Id`, reconstruidas desde el principal autenticado en GW.
NS no reautentica al usuario. Azure contiene el GW oficial; GCP se conserva
como respaldo de migración. El código ya no usa Redis ni los timers viejos.
No se modifica GCP ni se acredita un corte desplegado. Se conservan tablas y
helpers de compatibilidad de persistencia durante la ventana de reversión.

- [x] **B · 6.1 · NS y GW.** Implementar el contrato local de delegación de identidad desde GW, sin reautenticación de usuario en NS. La aceptación de invocación desplegada se separa en 6.1.5.
  - [x] **B · 6.1.1 · Documentación.** Registrar la responsabilidad exclusiva de GW, el acceso objetivo y la auditoría IAM de solo lectura. Evidencia: `docs/gateway-access-audit.md` y esta revisión del plan. Sin cambios en GCP.
  - [x] **B · 6.1.2 · Contrato y proxy GW.** Transmitir username canónico y SID desde el principal autenticado. Eliminar valores del cliente y `Authorization` antes de reconstruir las dos cabeceras. Conservar métodos, paths, body, `If-Match`, `ETag` y estados HTTP. Mantener `ServiceIdentityTokenProvider` para IAM y el fallo 503 si no se obtiene identidad de servicio. Evidencia: `NotificationsCloudRunAuthGatewayFilterFactory` y pruebas de rutas adaptadas.
  - [x] **B · 6.1.3 · Pruebas GW existentes.** Adaptar el contrato esperado en las pruebas de rutas y federación y ejecutar la suite vigente de GW sin ampliar las pruebas de seguridad de invocación. Conservar sus validaciones de autenticación y revocación antes del proxy y el acceso independiente de OpenAPI.
  - [x] **B · 6.1.4 · Adaptador NS.** Leer el principal de GW, rechazar identidad ausente o malformada y conservar las reglas de recursos, ETag, pausa y entorno. Retirar configuración JWT de NS. Evidencia: `session_auth.py`, `push_installations.py`, `main.py` y pruebas HTTP/de persistencia adaptadas.
  - [ ] **NB · 6.1.5 · Integración del límite de confianza.** Diferida por indicación del usuario: no agregar todavía pruebas de seguridad de invocación ni modificar cuentas. Antes de desplegar, verificar rechazo de llamadas sin identidad autorizada, credenciales de servicio inválidas y otras identidades de aplicaciones. Ejecutar el recorrido GW → NS desplegado. Esta postergación no acredita exclusividad IAM; conserva la precondición operativa del corte.
- [x] **B · 6.2 · NS.** Retirar barrido de logout, reconciliador global, bucles de 5 s, caché y correlación Redis y configuración Redis. Conservar consumidor de logout best-effort. `PermissionWork` es el único worker de bindings/permisos, con respaldos F5; arranque y cierre se prueban también con fallos de bootstrap.
- [x] **B · 6.3 · NS.** Eliminar dependencia Redis y variables retiradas. Pasar `python-jose` a desarrollo para los JWT sintéticos de otros servicios en QA; no forma parte del runtime de NS. Actualizar configuración, runbooks, QA y AsyncAPI al contrato local implementado; conservar logs sin tokens ni contenido. CI usa PostgreSQL aislado para ejecutar persistencia y cobertura.
- [ ] **B · 6.4 · NS, SS y frontend.** Ejecutar pruebas de contrato, integración y de punta a punta en un entorno aislado. Cubrir OR pausado o vencido, cambio de permiso con ambos avisos perdidos, replay con Lavin caído, cierre de binding y reversión con instalaciones previas.
  - [x] **B · 6.4.1 · Backend local.** Verificar HTTP, PostgreSQL y LavinMQ, ciclo de vida del worker y recuperación. Ejecutar QA con NS, MS, SS y US reales en Compose aislado: ocho casos aprobados inicialmente y dos aprobados al repetirlos con el helper de observación corregido de inbox v1 a revisiones v2. Se conserva la condición comprobada de invalidación, sin ampliar sus plazos. La imagen de NS se construyó y sus imports se verificaron sin Redis ni `python-jose` de runtime.
  - [ ] **B · 6.4.2 · Frontend y reversión.** Validar el recorrido con el frontend y la reversión coordinada GW/NS con instalaciones anteriores. No acreditado por los fixtures directos del QA backend ni por las pruebas de rutas de GW.
- [ ] **B · 6.5 · NS.** Retirar compatibilidad y configuración previa una vez descartada la reversión a revisiones que la necesitan. Ejecutar la suite, lint, cobertura y QA aplicables antes del corte.
  Se conservan tablas y helpers SQL anteriores mientras siga abierta la reversión;
  no quedan clientes Redis ni timers antiguos en el wiring de NS. No se eliminan
  cuentas, secretos remotos ni el GW de respaldo de GCP en esta implementación.
- [ ] **NB · 6.6 · NS.** Evaluar índices, limpieza de snapshots vencidos y la cadencia de recuperación usando métricas reales.

**Evidencia de la implementación local (25/11/2026).** NS: 133 pruebas
aprobadas y 91,42 % de cobertura con PostgreSQL y LavinMQ aislados; los diez
casos QA se ejecutan por separado con `--qa-compose`. QA backend: ocho casos
aprobados y los otros dos aprobados al repetirlos tras corregir el helper v1.
GW: Maven Wrapper `verify` aprobado con Java 21, incluidos tests, JaCoCo y
Spotless. NS: Ruff y hooks pre-commit aprobados, incluido Semgrep; imagen Docker
construida e imports/OpenAPI verificados sin Redis ni `python-jose` de runtime.
No se agregaron pruebas de seguridad de invocación ni se modificó GCP. La
validación frontend, la reversión y el corte desplegado siguen abiertos.

[Garantías de entrega](../adr/0002-delivery-semantics.md) ·
[Contratos push](../adr/0008-chat-push-events.md) ·
[Publisher confirms](https://lavinmq.com/documentation/publishers)
