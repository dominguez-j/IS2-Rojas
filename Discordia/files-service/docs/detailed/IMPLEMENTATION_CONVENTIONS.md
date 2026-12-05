# Convenciones de implementación

Decisiones acordadas para mantener flujos pequeños, legibles y extensibles.
Complementan la [organización técnica](../../ARCHITECTURE.md); no cambian los contratos
y se aplican también a eliminación.

## Registro de adaptadores

Las implementaciones de infraestructura prefieren `@Component`, `@Service` o
`@Repository`, inyección por constructor y callbacks Spring de ciclo de vida.
Pueden usar las dependencias de infraestructura instaladas. Cada componente
conserva su condición de activación; un flujo deshabilitado no requiere sus clientes.
Los valores de entorno siguen llegando exclusivamente mediante los vaults.

Las configuraciones importan componentes para permitir composición y pruebas
aisladas, sin repetir su construcción con `@Bean`. Se conserva `@Bean` para
objetos de terceros y para instancias de una misma implementación con distinta
configuración, como los ejecutores de outbox y bajas.

## Contratos Java visibles en el IDE

Cada interfaz propia y cada uno de sus métodos, incluidas interfaces funcionales
anidadas, llevan Javadoc: responsabilidad, precondiciones, efectos/poscondiciones,
parámetros y retorno cuando corresponda. Explicar ausencia, duplicados, token
obsoleto y errores relevantes sin prometer atomicidad entre sistemas. El IDE
debe mostrar el contrato al hacer hover. Actualizar esos comentarios cuando
cambie el comportamiento; no documentar un método que delega como si creara
hilos, hiciera ACK o ejecutara integraciones adicionales.

Cada enum y cada una de sus constantes también llevan Javadoc en español:
qué representan, cuándo se usan en el flujo y qué no garantizan. Distinguir
decisión de contenido, progreso de una entrega y tipo de tarea. Por ejemplo,
`ValidationProgress.TERMINAL` permite finalizar la entrega con ACK, pero puede
indicar rechazo, cancelación o agotamiento; no equivale a aprobación.

## Constantes contractuales

`application/port/out/ContractVault` centraliza tipos de mensaje, exchanges,
routing keys, colas propias de FS y valores de protocolo GCS usados por los
adaptadores. Solo contiene constantes; no tiene accesores de entorno.
`ConfigVault` expone buckets, períodos, reservas, concurrencia y otros parámetros
no sensibles. Los buckets siguen usando `GCS_PENDING_BUCKET` y
`GCS_VALIDATED_BUCKET`: nombres solos, sin URL ni `gs://`.
El presupuesto de cinco intentos por ciclo se expresa como
`ConfigVault.TECHNICAL_ATTEMPT_LIMIT`. Es fijo y coincide con las restricciones
de PostgreSQL.
`SecretVault` expone credenciales y conexiones potencialmente sensibles.
Sus implementaciones son componentes en `configuration/vault`; solo allí se
permite `@Value` o binding propio de entorno, también para consumidores de
infraestructura. No usar `Environment` ni `System.getenv` como alternativa.
El YAML declara entradas bajo vault.config y vault.secret; Spring mantiene su
autoconfiguración mediante aliases. Ver [vaults](VAULTS.md).
No define colas externas del servicio de perfiles ni modifica el contenido de
los contratos públicos. Estados de persistencia pertenecen a sus enums, no a
este catálogo; el outcome del mensaje de confirmación de baja es un valor del
contrato distinto de los estados de las tablas.

## Operaciones y fachadas

- **Query**: lee sin modificar la base. Entrada `record`, interfaz mínima y handler.
  Ejemplo: `FindPendingEvent` consulta un evento con token vigente. Puede componer otras lecturas sin escrituras; no invoca commands ni ejecuta logging, GCS o broker.
- **Command**: modifica estado durable. No llamar query a una operación que inserta
  control o cancela un inbox, como `PrepareValidation`. Ejecuta una operación lógica
  de base, sin invocar otros commands/queries ni mezclar efectos externos.
- **Usecase**: combina commands/queries o responsabilidades, como completar
  resultado y solicitar su log. También coordina los flujos completos; las consolidaciones de base declaran una unidad atómica mediante TransactionManager.
- **Result**: respuestas de operaciones en `application/result/`. Los modelos e
  identidades reutilizables permanecen en `model/`, sin duplicarlos por esta regla.
- **ApplicationService**: fachada por flujo lógico, interfaz en `application/port/in/`
  e implementación en `application/service/`. Solo delega en usecases: no llama
  handlers ni repositorios, no decide reintentos y no ejecuta integraciones/logging.
- **AdapterService**: interfaz + implementación en `adapter/service/`; únicamente
  delega a la fachada de aplicación. Receptores traducen protocolo y deciden ACK;
  pollers gestionan capacidad. Ninguno accede directamente al caso de uso/repositorio.

Implementado: `ImageValidationApplicationService` y
`OutboxPublicationApplicationService` e `ImageDeletionApplicationService`, con
sus delegadores de adaptador.
Separar preparación, registro de copia, finalización y fallo de validación;
separar consulta de outbox, confirmación y registro de falla de publicación.
Reclamar tareas también es un command: `ClaimPublicationTasks` cambia su reserva;
el poller lo solicita por la misma cadena AdapterService/ApplicationService.
No subdividir una escritura atómica en operaciones independientes que permitan
confirmar inbox sin outbox. Un command puede guardar un cambio lógico en varias tablas.

Los flujos completos `ValidateImageUseCase`, `ExecuteDeletionUseCase` y
`PublishPendingEventUseCase` orquestan GCS/broker fuera de transacción y usan
usecases transaccionales solo al consolidar estado. Las operaciones de admisión,
reclamo, recuperación y registro de mensajes malformados también se exponen por
usecases, aunque solo necesiten delegar a un command.
`CompleteValidationUseCase`, `CompleteDeletionUseCase` y `ConfirmPublicationUseCase` consolidan mediante TransactionManager; los repositorios participantes comparten esa transacción. El log de finalización de baja ocurre después del retorno confirmado de CompleteDeletionUseCase.
No envolver toda la fachada ni el usecase de flujo en `@Transactional`. Los logs de éxito se difieren
hasta el commit, sin prometer atomicidad entre base y consola.

### Paquetes por flujo y operación

Commands, queries y usecases siguen `application/<tipo>/<flujo>/<operacion>/`.
Cada paquete de command/query contiene la entrada, su interfaz de handler y su
implementación. Cada usecase contiene interfaz e implementación y, si corresponde,
la entrada del flujo: `ValidateImage` vive en `usecase/validation/validateImage/`,
porque no es una operación de base por sí misma.
Cada caso de uso expone una operación pública. El despacho de tareas por eventos
compone operaciones separadas para despertar, ejecutar y programar la recuperación;
las fachadas del flujo delegan en ellas.

Ejemplos: `usecase/deletion/admitDeletion/`, `command/deletion/claimDeletionTasks/`,
`usecase/deletion/recordDeletionFailure/`, `query/deletion/findDeletionWork/` y
`usecase/deletion/executeDeletion/`. La fachada sigue siendo
`ImageDeletionApplicationService` para todo `deletion`; no crear fachadas por
operación. Lo mismo se aplica a `validation` y `outbox`.

Una lectura y el lock necesario para una escritura pertenecen a la misma operación
lógica. También pertenecen juntos resultado, inbox, outbox y tarea, porque separar
sus commits permitiría perder confirmaciones. Las queries de trabajo/evento pueden
leer varias tablas para devolver una vista coherente, sin cambiar estado. Logging
es una responsabilidad distinta y se solicita desde usecases, nunca desde handlers.

Las pruebas verifican comportamiento mediante tests unitarios, de integración y
end-to-end. La organización de paquetes y dependencias se revisa como criterio de
diseño, sin tests que analicen el código fuente o impongan su estructura interna.

## Modelos y estilo

Lombok también es válido en dominio: `@RequiredArgsConstructor` para campos
finales, acceso privado si la creación debe pasar por fábricas y `@Getter` solo
donde corresponda. Los records ya generan constructor e igualdad; no duplicarlos
con Lombok. Mantener constructores explícitos si deben validar o copiar datos.

Tratar enums como value objects: inmutables, igualdad por valor, valores del
concepto y comportamiento pertinente. Ubicarlos en `model/valueObject/`;
`TaskKind`, `ValidationProgress`, `ImageFormat` y `ValidationOutcome` siguen esa regla.
El retorno público de una operación usa un result que puede contener ese valor.

Preferir `Optional` para ausencia en el núcleo y resultados; no usarlo para hacer
opcionales datos obligatorios. Validar parámetros y no devolver Optional nulo.
El resultado de imagen y el evento usan Optional para MIME, motivo y destino.
MapStruct convierte la ausencia a los null/omisiones del DTO de transporte.
Los SDKs, JDBC y DTOs JSON pueden necesitar `null`: limitarlo a esas fronteras y
mantener las omisiones/null acordadas en AsyncAPI. No cambiar el contrato por estilo.

Usar excepciones propias para violaciones y fallos identificables; ubicarlas en
la capa responsable. Las excepciones de validación conservan compatibilidad con
`IllegalArgumentException`, pero exponen un tipo concreto. No usar excepciones
técnicas como rechazo de contenido ni ocultar causas. No imprimir mensajes sensibles.

Factories/builders extraídos llevan interfaz + implementación cuando construyen
valores/modelos/commands/DTOs extensos o reutilizados. Hoy `ValidationEventFactory`
construye el evento y `TaskClaimFactory` el reclamo. MapStruct convierte el DTO de
transporte. No introducir factories para cada record de un parámetro.

Preferir métodos pequeños, puertos mínimos y responsabilidades únicas (SOLID).
Aplicar strategy/state/specification/visitor cuando reduzcan ramificaciones reales,
sin introducir jerarquías por rutina. Las políticas estáticas sirven para reglas
compuestas sin variantes; las variantes de formato usan `ImageFormatPolicy`
y una factory en `domain/policy/factory/`. Agregar una estrategia no exige modificar
la selección; se registra en la composición. WebP usa un recorrido iterativo.

Preferir `map`, `filter`, `ifPresent` y referencias a métodos cuando expresen la
operación claramente. Mantener bucles para parsing binario y coordinación con
efectos; no usar streams con estado mutable compartido. Preferir concatenación con `+` para cadenas simples, claves e identificadores.
Reservar `StringBuilder` para acumulación incremental en bucles o una necesidad medida.
Los IDE pueden sugerir simplificar builders innecesarios; no es un error del lenguaje.
Usar placeholders/campos para logs; no sustituir suma numérica.

## Capacidad local y reparto entre instancias

El semáforo del publicador limita tareas outbox dentro de **una instancia**. Si
hay dos instancias con capacidad dos, pueden publicar cuatro tareas a la vez.
La validación usa su límite independiente del cliente Pub/Sub.

1. Cada poller adquiere permisos locales con `tryAcquire`, sin bloquear.
2. Solicita a la fachada un lote de hasta esa cantidad.
3. PostgreSQL reclama filas mediante `SKIP LOCKED`, asignando token y vencimiento.
4. Devuelve permisos que el lote no utilizó; un fallo de reclamo devuelve todos.
5. Cada trabajo libera su permiso en `finally`, incluso si falla.
6. Un token vigente permite finalizar; otro worker recupera reservas vencidas.

Consultar `availablePermits` y adquirir después no es una operación atómica.
Cada permiso se adquiere atómicamente **antes** de reclamar, sin espera posterior.
`synchronized` protege reserva, transferencia y cierre de capacidad locales;
fixedDelay impide solapamiento de un mismo registro. No coordinan procesos distintos.

El semáforo no evita duplicados entre instancias: PostgreSQL distribuye los
reclamos y protege sus commits por token. Una publicación en vuelo puede terminar
tras vencer su reserva; no cancela la llamada al broker. Se conserva `event_id`
y el consumidor deduplica. Al morir una instancia se pierden sus permisos locales,
pero la reserva durable vence y otra instancia puede recuperar las tareas.


## Excepciones permitidas de infraestructura

Spring es una dependencia fija. Se admite `@Service` en las fachadas y `@Component` en implementaciones de
usecases, queries, handlers y factories de aplicación, más los metadatos de
activación necesarios para registrarlas. Leer propiedades o variables de entorno
corresponde a `configuration`, que implementa los vaults. Interfaces,
records de entrada y resultados no son componentes. Las capacidades conservan su
activación opt-in; no crear otra copia manual del mismo handler en configuración.
El dominio conserva independencia de Spring. Lombok y MapStruct siguen permitidos.

Importar los tipos Java y usar su nombre simple en firmas, campos y expresiones;
evitar rutas de paquete completas dentro del código.
El polling usa PeriodicScheduler (Runnable + Duration + registro cancelable) y
TaskExecutor para reservar capacidad antes de reclamar. Aplicación coordina; los
adaptadores administran hilos y cierre. Ver [detalle](PERIODIC_SCHEDULING.md).

La aplicación expresa cuándo necesita atomicidad mediante el puerto
`TransactionManager`. Su contrato exige commit/rollback conjunto de los
repositorios participantes y recuperación durable; no exige SQL, pero una base
sin esas garantías no es intercambiable sin adaptar el diseño. La implementación
actual usa una única transacción JPA/PostgreSQL con propagación compartida.
Una llamada transaccional anidada participa en la existente; su retorno no confirma
por separado. El caso de uso exterior conserva la responsabilidad del commit.
GCS y broker quedan fuera: no existe transacción distribuida con ellos.

`TransactionUtilities`, en adaptadores, traduce los errores de acceso y de commit:
conflicto de unicidad PostgreSQL 23505 a `MessageConflict`; otros fallos técnicos
a `PersistenceFailure`, conservando la causa sin imprimirla. No capturar SQL ni
excepciones Spring de datos en usecases. Un commit de desenlace incierto no se
declara exitoso: el recibo, token y outbox permiten recuperar o deduplicar.

No se necesita un handler HTTP. El receptor AMQP rechaza mensajes inválidos o
contradictorios, y hace NACK reencolable ante fallos técnicos. El ejecutor de bajas
registra fallo solo si conserva el reclamo; si también falla la base, el poller
conserva la tarea recuperable por vencimiento de reserva.

## Identidades de baja

- Inbox: `deletion:event:<event_id>`, una solicitud numerada recibida.
- Resultado outbox: `deletion:<deletion_id>`, una confirmación estable por obligación.
- Tarea inicial: `delete:<deletion_id>:<request_no>`.
- Publicación: `outbox:<event_id>`; replay agrega `:replay:<request_no>`.

`DeletionKeys` construye las dos primeras claves sin acceder a persistencia.
El replay busca por clave de resultado, mantiene el event_id original y completa
el recibo de la solicitud nueva usando su clave de inbox.
