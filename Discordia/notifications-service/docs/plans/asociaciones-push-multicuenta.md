# JIRA-384 · Asociaciones push multicuenta por dispositivo

Rama `feat/JIRA-384-manejar-multiples-cuentas`. F1 implementada localmente. **B** bloquea la fase y **NB** puede completarse después.

NS necesita cambios. `push_installations` usa `(environment, installation_id)` como clave primaria y `(environment, push_token)` como restricción única. Cada fila tiene un solo `username`, `session_id`, ETag, pausa y vencimiento. Cuando A y B presentan la misma suscripción web, NS solo puede conservar a A o transferir el destino completo. JIRA-384 pide que A y B puedan recibir avisos al mismo tiempo y administrar sus preferencias de forma independiente. Ver el [contrato actual](../push-installations.md) y el [ADR de identidad aportada por GW](../adr/0009-gateway-user-identity.md).

GW conserva la lista de cuentas, autentica sus sesiones y configura el límite de cinco. NS posee el registro de destinos, las asociaciones de envío y los 15 días de vigencia por cuenta. NS autentica al servicio que llama y autoriza el recurso con la identidad interna de GW. Los caminos del selector y de la entrega asíncrona conservan sus responsabilidades. Los siguientes contratos son propuestas que se deben cerrar antes del corte.

## F1 · Separar destino y asociación

**Problema.** El token del proveedor, el usuario y el ciclo de vida de envío comparten una fila.

**Propuesta.** Migración aditiva desde `migrations/018_push_permission_recovery.sql`. Mantener `push_installations` como fuente del contrato legado durante la primera etapa. Crear `push_destinations` con `(environment, destination_id)`, instalación de notificaciones, plataforma, proveedor, token y generación de destino. Un solo destino activo puede tener una misma identidad de proveedor en un entorno. En Web Push, usar el endpoint canónico para identificar la suscripción y conservar `keys` como material de entrega, de forma que variar la serialización no cree otro destino. Crear `push_installation_accounts` con `(environment, destination_id, username)`, `session_id`, versión para ETag, vencimiento, pausa y estado. Conservar tombstones el tiempo necesario para resolver apagados y reintentos. La identidad del destino y su generación permiten detectar operaciones de proveedor tardías.

Agregar backfill que preserve ID público legado, titular, token, `sid`, versión, pausa y lease sin ampliarlo. Si hay suscripciones web duplicadas por representación, detectar y reportar antes de activar. Resolver cada conflicto con evidencia de control antes de consolidar titulares. Mapear los IDs legados antes de entregar a clientes nuevos. Serializar el corte por entorno y reconciliar por última vez las escrituras legadas con el registro pausado o bajo una barrera de escritura. Después del corte, ambos contratos deben escribir en el mismo modelo y el sender debe consultar un solo origen. Revisar índices, trigger de `017_push_binding_projection.sql`, expiración y recuperación de bindings y consultas de entregas DM/canal. Una cuenta es receptora si tiene al menos una asociación vigente y sin pausa con destino utilizable.

**Aceptación.** A y B comparten el destino físico. Bloquear o expirar A no modifica la fila, ETag ni lease de B. La migración de registros anteriores conserva el conjunto efectivo de destinatarios y es reejecutable.

- [x] **B · 1.1 · Pruebas SQL.** Sembrar registros legados activos, pausados, expirados y revocados. Probar backfill, reejecución, aislamiento por entorno y actualización concurrente de ambas asociaciones en `tests/test_migrations.py` y `tests/test_push_installation_postgres.py`.
- [x] **B · 1.2 · Persistencia.** Aplicar migración mediante el runner actual. Extender `models.py`, el puerto `push_installation_repository.py` y el adaptador SQLAlchemy. Probar que cambio de token y cambios de asociación usan controles de concurrencia independientes.
- [x] **B · 1.3 · Proyección.** Actualizar elegibilidad y marcado de bindings para pausa, retiro y pérdida de un destino. El barrido de expiración consulta la misma proyección. Cubrir la elegibilidad por cualquiera de varias instalaciones de la misma cuenta.

La migración `019_push_multicuenta.sql` usa el runner reiterable del servicio.
`push_legacy_destination_conflicts` lista entorno, ID legado y motivo sin exponer el
endpoint ni sus claves. La copia conserva las filas en conflicto y solo reserva la
identidad del proveedor para destinos sin conflicto. También se corrigió la reejecución
de 011 y 012 para bases que ya tienen Web Push.

`push_delivery_installations` selecciona una sola fuente por entorno. F1 deja activa
la fuente legada. El corte debe volver a ejecutar
`push_backfill_legacy_installations(environment)` bajo una barrera que cubra registros y
resultados del proveedor, resolver los conflictos y mover las escrituras de ambos
contratos antes de habilitar el entorno multicuenta. La migración deja preparado el
selector interno de fuente para ese corte.

## F2 · Registrar, renovar, rotar y pausar

**Problema.** Permitir compartir tokens sin verificar la instalación permitiría asociar alguien al destino de otra persona. El ETag viejo solo identifica una versión del modelo actual.

**Propuesta.** Conservar `/api/v1/notifications/installations/{installationId}` para clientes legados. Definir una variante de contrato nueva que permita un ID físico estable y una asociación implícita por el username autenticado. `GET`, `PATCH` y `DELETE` operan solo sobre esa cuenta; `PUT` registra o renueva su asociación. Las respuestas de solo lectura usan `Cache-Control: no-store`. `If-Match`/`ETag` versionan la asociación. Ante `412`, el cliente relee solo su asociación, decide si sigue vigente la intención y reintenta una vez. Un destino que corresponde a otra instalación continúa en conflicto `409` sin revelar titular ni token. Mantener `422` para datos inválidos. Ausencia de vínculo propio responde `404`. Validar también `sid` según la operación y conservar pausa al reautenticar o recuperar un lease.

GW debe poder acreditar por el canal de servicio que la sesión pertenece a la misma instalación lógica que controla el destino. Propuesta inicial: resolver esa instalación desde la sesión vinculada de GW y reenviar una cabecera interna dedicada junto con username y `sid`. GW elimina cualquier valor de entrada y la agrega solo desde su estado autenticado. NS liga el primer registro al identificador interno de GW y exige esa misma procedencia para agregar las demás cuentas o rotar. Para adoptar un destino legado, proponer que lo haga su titular autenticado, con prueba de control de esa instalación y precondición de versión vigente. La adopción se aplica una sola vez y nunca reasigna un destino ya anclado. Antes de activar, cerrar cómo se prueba el control del cliente legado y validar la identidad del invocador en Azure→Cloud Run. El ID de URL, el token push y un ETag aportado por el cliente no prueban control. NS no accede a Redis ni a PostgreSQL de GW.

Rotar el destino dentro de su misma instalación con precondición sobre su generación. Mantener los ETags y `expires_at` de cuentas no modificadas. Renovar únicamente la cuenta autenticada cuando corresponda, con 15 días desde la última renovación aceptada. La pausa se guarda por cuenta y dispositivo y sobrevive al vencimiento del lease mientras exista su asociación. En cada envío, un `404/410` u otro error permanente del proveedor invalida solo la generación con la que se intentó. Un receipt antiguo no afecta al destino ya rotado.

**Aceptación.** A y B registran la misma suscripción sin `409` cuando GW acredita la misma instalación. Otra instalación no puede agregar una asociación al mismo token. Dos cambios en A con el mismo ETag no afectan a B. Rotar mientras B está inactiva conserva su lease.

- [x] **B · 2.1 · Pruebas locales para destinos nuevos.** Cubrir en PostgreSQL real dos cuentas del mismo dispositivo, rechazo de otra instalación, pausa, renovación, reautenticación, rotación y conflicto con un token legado.
- [x] **B · 2.2 · Contrato GW–NS para destinos nuevos.** Implementar el registro HTTP y el flujo de asociación con sus ETags; publicar el contrato en OpenAPI y en `docs/push-installations.md`.
- [x] **B · 2.3 · Corte en entorno limpiable.** Preparar el reinicio por entorno, cerrar las escrituras legadas después del corte y conectar el adaptador HTTP del frontend.

La implementación local para destinos nuevos usa `/api/v1/notifications/destinations/{destinationId}`
y su subrecurso `/association`. Separa ETags de transporte y asociación. GW emite
el claim `device_installation_id` en JWT vinculados y lo pasa a NS por una cabecera
interna. El [contrato HTTP](../push-installations.md#registro-multicuenta-jira-384)
permite integrar el adaptador del frontend con esos recursos.

Los registros actuales son de prueba. El corte acordado libera sus tokens
mediante una limpieza explícita por entorno y registra destinos nuevos con la
misma suscripción de plataforma. Los clientes actualizados usan la API nueva.
La API legada conserva su comportamiento en entornos fuera del corte. Si en
el futuro se quiere migrar un entorno que deba conservar sus registros, se
retoma el diseño de adopción y convivencia de escrituras. La activación
desplegada y la entrega por destinatario se verifican en F3 y F4.

## F3 · Entregar por destinatario y retirar solo su asociación

**Problema.** Los payloads vigentes distinguen DM/canal pero carecen de cuenta receptora. La revocación F6 es best-effort y puede llegar tarde o perderse.

**Propuesta.** Añadir `recipientUsername` canónico al payload desde el destinatario autorizado por el fanout. Enviar `recipientAlias` público si está disponible sin agregar una consulta por entrega. Mantener los identificadores de destino y definir la versión con frontend. Mantener idempotencia de entrega por cuenta y destino de modo que dos cuentas elegibles en el mismo dispositivo reciban cada una su aviso. Antes de preparar o reintentar envíos, revalidar pausa, vigencia, asociación y generación como ya corresponda al pipeline. Los mensajes aceptados por el proveedor antes del retiro quedan fuera de la capacidad de retractación.

El consumidor `auth.session.revoked.v1` aplica la baja por `sid`. Si el selector
envía `x-discordia-ns-confirm=true`, NS confirma el resultado después del commit.
Al repetir una orden, NS conserva el resultado y vuelve a confirmarlo. GW
mantiene la tarea hasta que coincidan los IDs de evento y sesión en la respuesta.
Su barrido de las 09:00 y 21:00 recupera órdenes o confirmaciones perdidas.
Una baja tardía que referencia otro `sid` deja vigente la sesión actual.
El [contrato AMQP](../asyncapi.yaml) especifica ambos mensajes.

**Aceptación.** Una push de B viaja identificada como B. Retirar A desactiva solo sus envíos futuros y soporta reintentos. Un logout del `sid` anterior que llega después de la reautenticación no desactiva la asociación vigente.

- [x] **B · 3.1 · Pruebas locales.** Cubrir DM y canal, dos cuentas sobre un destino, alias opcional, redelivery, filtro por revocación y consumo de una baja publicada antes de iniciar el consumidor de NS.
- [x] **B · 3.2 · Envío y revocación por destinatario.** Usar el payload v2 para asociaciones multicuenta, la generación del destino y el `sid` de la asociación. La cola durable actual conserva las bajas hasta que NS confirme el consumo después del commit en PostgreSQL.
- [x] **B · 3.3 · Integración.** Con NS en Docker y GW usando PostgreSQL, Redis y LavinMQ aislados, se verificaron la recuperación de una orden sin binding de NS, la pérdida de la primera confirmación y el replay posterior que conserva una sesión nueva y la asociación de la otra cuenta.

El payload v2 agrega `data.recipientUsername` y `data.environment`. El alias
público es opcional. Los contratos de audiencia actuales aportan usernames,
así que NS usa ese valor como etiqueta hasta disponer de un alias sin una
consulta adicional por entrega. Expo incluye la etiqueta en el título visible
en segundo plano. Web deja que el service worker la aplique al mostrar el aviso.
El registro legado conserva el payload v1.

La migración 021 guarda un intento por entorno, ámbito, mensaje, destino y
cuenta. Antes de reclamarlo, NS comprueba que el destino y su generación
sigan vigentes y que la asociación siga habilitada con el mismo `sid`.
El barrido existente de bindings retira intentos de más de 30 días.
El envío sigue siendo best-effort. Si el proceso cae entre guardar el intento
y contactar al proveedor, ese intento puede perderse. Los envíos que ya
estaban en curso pueden llegar después de aplicar la baja.

## F4 · Desplegar y revertir por entorno

**Problema.** Una versión anterior de NS comprende un único dueño por token. Revertir a ella con dos cuentas activas puede dar de baja destinatarios o duplicar entregas.

**Propuesta.** Desplegar migraciones y código compatible con la función deshabilitada. Para el entorno limpiable, ejecutar el [corte selectivo de F2](../push-installations.md#corte-con-reinstalación-de-push-en-un-entorno-de-prueba), validar IAM de F6 y verificar la cola durable y la entrega con GW y clientes nuevos. Probar la coexistencia con clientes legados en otro entorno. Si hay que revertir, bloquear altas nuevas y mantener lectura y revocación de asociaciones existentes en una versión compatible. Volver al esquema de dueño único requiere drenar o resolver asociaciones múltiples antes del cambio de origen. Retener tablas y ETags para reanudar sin tomar una cuenta arbitraria como propietaria.

**Aceptación.** Demostrar dos cuentas sobre el mismo navegador y Android, leases independientes, aislamiento por entorno y continuidad de un cliente anterior. Sin doble entrega por leer ambas fuentes. Sin cambios de IAM dentro de esta fase de código.

Antes de habilitar el retiro, verificar los bindings de la cola de NS y de la
cola de confirmaciones de GW. Configurar el mismo
`SESSION_REVOKED_NS_CONFIRMATION_EXCHANGE` en ambos servicios y restringir
la publicación de confirmaciones a la identidad de NS en el broker.

- [ ] **B · 4.1 · Verificación de corte.** Correr `make test` con `NS_TEST_POSTGRES_URL` y `NS_TEST_LAVINMQ_URL`, `make lint`, hooks y build de imagen. Verificar Azure→NS en el ambiente acordado. Registrar evidencia de rollback.
- [ ] **NB · 4.2 · Limpieza.** Retirar compatibilidad y legado luego de la ventana de rollback, con métricas de clientes antiguos y una migración separada.
