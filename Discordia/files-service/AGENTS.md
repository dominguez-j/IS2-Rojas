# AGENTS.md — FS

## Propósito y lectura inicial

Orientar el trabajo a la gestión de archivos de FS, Files Service, con flujos
especializados para imágenes y adjuntos. Incorporar capacidades cuando resuelvan
una necesidad concreta.

Leer `README.md`, `ARCHITECTURE.md`, `docs/DOCUMENTATION_GUIDELINES.md`, los ADR,
`docs/detailed/OPERATION_COORDINATION.md` y los detalles relevantes en `docs/detailed/`.
Leer también `contracts/README.md`, `docs/plans/ASYNC_WORK_DISPATCH_MIGRATION.md`,
`docs/detailed/IMPLEMENTATION_CONVENTIONS.md` y `docs/detailed/LOGGING.md`.
Consultar `docs/CHANGELOG.md` para la versión documental vigente y el historial de cambios.
Leer `docs/IMPORTANT.md` para optimizaciones relevantes y restricciones actuales;
el publicador se explica en `docs/detailed/OUTBOX_POLLER.md`. Usar virtual threads por tarea para publicación outbox y ejecución DELETE/RECONCILE,
con capacidad acotada por semáforo. Recepción AMQP usa un virtual thread por consumidor.
Validación Pub/Sub y scheduler conservan platform threads; no habilitar una migración global de Spring.
Inspeccionar código y POM antes de afirmar que una capacidad está implementada.
Las instrucciones del usuario y decisiones específicas prevalecen sobre esta guía.

## Decisiones y documentación

Antes de elegir herramienta, proveedor, contrato o comportamiento, comprobar si la
decisión ya existe en documentación, código o instrucciones. Si sigue abierta,
comparar alternativas, recomendar una y preguntarle al usuario cómo continuar
antes de implementarla. Avanzar mientras tanto con trabajo independiente autorizado.

Documentar el estado actual y las decisiones tomadas, sin convertir la documentación
general en una lista de pendientes. Distinguir diseño acordado de código implementado.
No conservar documentación histórica: contratos retirados, diseños reemplazados,
cronologías de refactors ni resultados de verificaciones de versiones anteriores.
Los ADR explican decisiones vigentes y sus razones. La documentación histórica
solo se estructura por indicación explícita del usuario. La única excepción es
`docs/CHANGELOG.md`, que conserva el historial de cambios. Eliminar documentos
exclusivamente legacy y actualizar sus enlaces. No eliminar migraciones ni registros
de auditoría del sistema como parte de una limpieza documental.
Usar lenguaje sencillo y puntual para humanos, además de agentes:

- `docs/plans/`: planes de implementación y decisiones abiertas del trabajo al
  que pertenecen. Trasladar las decisiones acordadas a la documentación vigente
  cuando corresponda.
- `contracts/`: API asincrónica sencilla y AsyncAPI sincronizada; no sustituir garantías
  y precondiciones por detalles de implementación.
- `docs/detailed/`: contratos, reglas técnicas y procedimientos explícitos.
- `docs/adr/`: decisiones arquitectónicas importantes ya acordadas y sus razones.

El flujo seguro de imágenes y los límites entre servicios ameritan ADR. Las opciones
LavinMQ/Pub/Sub/Eventarc y las versiones de dependencias van en documentación general
o detallada. Las elecciones abiertas se registran en el plan correspondiente. Seguir la política completa
en `docs/DOCUMENTATION_GUIDELINES.md` y actualizar enlaces al resolver una decisión.

La documentación debe permitir trabajar con acceso únicamente a FS. No exigir
ADRs o documentación de otros microservicios: explicar localmente las decisiones
y contratos vigentes, sin referencias a documentación histórica. Referencias externas de arquitectura
Discordia solo al repositorio de documentación general cuando esté disponible;
hoy no lo está, por lo que no inventar enlaces ni asumir acceso a él.
Referirse a la integración como “el servicio de perfiles”, sin nombres de repositorios.
Las colas de suscripción del consumidor externo son responsabilidad de ese servicio;
documentar aquí mensajes, exchanges, routing keys y las colas propias de FS.

## Reglas esenciales

- Java 21, Spring Boot 4.0.8 y Maven Wrapper, sin Maven global. Lombok y MapStruct
  obligatorios, conservando procesadores y binding. No bajar a Boot 3.5 sin
  imposibilidad demostrada y decisión explícita.
- Si se usa Node en esta sesión, usar nvm en WSL con Node 22, por instrucción
  explícita del usuario. No agregar npm/Node al runtime Java.
- Usar el entorno donde funciona el agente. WSL u otro entorno se usa por indicación
  del usuario o autorización previa; si el actual falla, explicar el impedimento
  y pedir permiso antes de cambiar cuando no exista esa autorización.
- DDD con arquitectura hexagonal: entidades de dominio con comportamiento e
  invariantes, sin modelos anémicos; value objects inmutables con igualdad por valor.
  Reglas y casos de uso independientes de integraciones.
  el servicio de perfiles conserva perfiles e intentos; FS no consulta sus tablas ni replica sus reglas.
- Modelos de coordinación en `application/model/`, no en dominio: tareas y
  asincronismo son responsabilidades de aplicación. Los puertos de repositorio
  pertenecen a la capa cuyo modelo sirven; `TaskRepository` está en aplicación,
  sus implementaciones JPA en adaptadores. Las siete entidades y repositorios
  Spring Data están en `adapter/out/persistence/entity` y `repository`;
  conservar consultas nativas pequeñas para inserción idempotente y SKIP LOCKED.
- Admitir `model/`, `model/valueObject/`, `policy/` y `modelService/` tanto en
  dominio como en aplicación. Modelos con comportamiento e invariantes; value
  objects validan su construcción y delegan comprobaciones complejas en clases
  de políticas puras y sin estado. Reglas compuestas sin variantes usan métodos
  estáticos; variantes de formato implementan `ImageFormatPolicy`, seleccionadas
  por factory en `domain/policy/factory/`, con interfaz + implementación. Servicios de modelo
  para reglas entre modelos, sin vaciar sus invariantes ni ejecutar integraciones.
  No extender por ahora este patrón a adaptadores ni crear carpetas sin necesidad.
- Tiempos durables: UTC y precisión de PostgreSQL, microsegundos. Truncar `Instant`
  a `ChronoUnit.MICROS` antes de persistir/comparar tiempos; no redondear ni conservar
  nanosegundos como si la base los guardara. Reclamos usan reloj de PostgreSQL.
- FS es stateless y se ejecuta como servicio autenticado de Cloud Run. Mantener
  el estado durable en la base propia. La validación de imágenes inspecciona firma,
  estructura y cabeceras sin decodificar todos los píxeles. Aplica tamaño de
  1 a 5.000.000 bytes, formato PNG/JPEG/WebP y límites configurables de dimensiones
  y cantidad de píxeles. El antivirus queda fuera del alcance.
  Ver `docs/detailed/OPERATION_COORDINATION.md`.
- Rechazar ante el primer negativo concluyente de contenido y notificar al servicio de perfiles
  por outbox/broker. Fallas técnicas admiten hasta cinco intentos técnicos por ciclo con backoff
  exponencial. Borrar por comando del servicio de perfiles respetando `not_before` y generaciones;
  sin limpieza adicional por antigüedad en esta etapa.
- Tras cinco intentos técnicos por ciclo, terminar ese intento y conservar el fallo;
  no declarar éxito ni borrar el registro. Conservar todos los inbox/outbox por
  ahora. El servicio de perfiles dispone de confirmación y reintento de baja;
  No asumir que su integración esté desplegada. Requisitos de contrato en `docs/AVATAR_FLOW.md`.
- Un borrado permite compensar copias/generaciones comprobadas del mismo intento
  cancelado. No borrar por nombre reutilizado ni afectar otro `upload_id`.
- Conservar marcadores vacíos permanentes en ambas claves canceladas. Cargas simples
  PUT V4 firman `x-goog-if-generation-match: 0`; promociones también exigen ausencia.
  Reemplazar imágenes propias con precondición de generación, sin dejar la clave vacía.
  No servir marcadores como imágenes ni borrarlos por lifecycle; UUID no reutilizable.
- Inbox + outbox acordado en persistencia propia externa a las instancias.
  Motor PostgreSQL alojado en Neon, sin acceso a tablas del servicio de perfiles.
  Deduplicar entradas, recuperar trabajo y mantener resultados/event_id durables;
  no asumir atomicidad entre la base, GCS y el broker. Ver ADR 0003.
- Borrado: admisión durable y ACK tras commit. El consumidor reclama por ID con
  SKIP LOCKED, token y reserva. Reconciliación recupera señales y obligaciones sin
  tarea en ventanas independientes de 12 horas. Ver ADR 0003 y ADR 0009.
- Validación: ACK de Pub/Sub tras admitir inbox y tarea juntos. El consumidor de
  LavinMQ reclama la tarea y consolida resultado, inbox y outbox en una transacción
  corta. GCS y publicación quedan fuera de esa transacción.
- Async-first entre microservicios. HTTP de negocio a otro servicio exige justificación
  válida en su ADR; sin ella, modelar asincronismo. LavinMQ es el broker interno;
  Google entrega eventos a FS mediante GCS/Pub/Sub y una suscripción pull.
- GCS por HTTP/JSON: conservar la exclusión del transporte gRPC sombreado vulnerable.
  Versiones y auditorías: `docs/detailed/DEPENDENCIES.md`.
- Registrar la versión documental vigente y el historial únicamente en `docs/CHANGELOG.md`;
  el README lo enlaza. No agregar versiones documentales a archivos individuales.
  `info.version` de AsyncAPI corresponde al contrato y se gestiona por separado. Cambiar versión documental solo
  al preparar commit autorizado o por instrucción explícita de versión, no por consulta.
- No incorporar proveedores, dependencias o infraestructura sin necesidad y acuerdo
  cuando la elección esté abierta. Nunca suprimir hallazgos para pasar una auditoría.
- Builders/factories opcionales en dominio, aplicación y adaptadores cuando una
  construcción extensa, repetida o separable mejore legibilidad. Ambos llevan
  interfaz + implementación; no saltar invariantes. Ver guías técnicas.
- Usar Lombok para boilerplate, incluido dominio: `@RequiredArgsConstructor`, acceso
  privado si exige factories y getters pertinentes. Records y constructores que
  validan/copien datos conservan sus garantías. Enums son value objects en `model/valueObject/`.
- Queries solo leen la base y pueden componer otras queries de lectura; commands
  modifican estado sin invocar otros commands/queries. No ejecutan logging ni
  integraciones externas. Los locks de lectura requieren una transacción corta.
  Usecases orquestan operaciones y declaran unidades atómicas cortas mediante el
  puerto TransactionManager; el adaptador implementa commit/rollback y traduce errores técnicos.
  Commands, queries y usecases se agrupan por `<flujo>/<operacion>/`.
  Resultados en `application/result/`.
  Fachadas `<Flujo>ApplicationService`: interfaz en `application/port/in/`, Impl en
  `application/service/`, y solo delegan a usecases del flujo completo, nunca a
  handlers/repositorios. No crear fachadas por suboperación.
  Listeners/pollers usan `<Flujo>AdapterService`, interfaz +
  Impl en `adapter/service/`, cuya única función es delegar. Traducción y ACK quedan
  en el receptor; capacidad en el poller. Probes técnicas no exigen un flujo de negocio.
- Nunca envolver GCS/broker en una transacción de fachada. Orquestar esas llamadas
  fuera de transacción y consolidar mediante usecases transaccionales de base.
  No dividir inbox/outbox en commits independientes por modularizar.
- Excepciones propias descriptivas para invariantes/fallos conocidos. Preferir Optional
  en el núcleo, preservando null solo cuando SDK/JDBC/DTO lo requieran por contrato.
  Preferir estilo funcional legible, concatenación con + para cadenas simples y
  placeholders/campos para logs; mantener bucles claros para parsing y efectos.
- Se admite Spring @Service en fachadas de aplicación y @Component en usecases, queries, handlers
  y factories de aplicación, con metadatos de activación. Leer propiedades del entorno
  solo en componentes configuration/vault: ConfigVault para valores no sensibles,
  SecretVault para credenciales y conexiones sensibles. ContractVault contiene
  solo constantes, nunca valores inyectados. Los tres puertos viven en aplicación;
  implementaciones son @Component. No usar @Value ni binding propio fuera de esos
  componentes, tampoco en configuraciones sueltas, ni saltearlos con Environment
  o System.getenv. Spring mantiene metadata de activación y autoconfiguración
  mediante aliases del catálogo YAML vault.config/vault.secret. Ver
  docs/detailed/VAULTS.md. No importar
  JPA, SQL, SDK ni excepciones Spring de persistencia al núcleo. La anotación no abre
  una transacción.
- Las decisiones de validación viven en modelos, políticas y usecases de aplicación,
  con puertos de inbox, control y promociones. No reintroducir un repositorio que
  orqueste el flujo completo. Ver `docs/detailed/IMPLEMENTATION_CONVENTIONS.md`.
  Pollers: casos de uso de aplicación programan Runnable + Duration mediante
  PeriodicScheduler, fixedDelay y registro cancelable. TaskExecutor implementa
  capacidad local en adaptadores scheduled; no mover pools/semáforos al núcleo.
  Ver docs/detailed/PERIODIC_SCHEDULING.md.
- Importar tipos Java y usar nombres simples en código; evitar rutas completas.
- Preferir estereotipos Spring para las implementaciones de adaptadores y callbacks
  de ciclo de vida para su cierre. Reservar fábricas `@Bean` para objetos de terceros
  o instancias con distinta configuración; no duplicar beans ni perder condiciones
  de activación al trasladar su registro.
- Aplicar SOLID y patrones cuando simplifiquen variantes/ramificaciones: puertos
  mínimos, responsabilidad única, factory/strategy/state/specification según el caso.
  No crear jerarquías artificiales ni factories para cada record trivial.
- Documentar con Javadoc todas las interfaces propias y sus métodos, incluidas
  las funcionales anidadas: responsabilidad, precondiciones, poscondiciones,
  parámetros, retorno y errores relevantes. Mantener el contrato visible en el
  hover del IDE y coherente con las garantías reales.
- Logging JSON ECS en consola con severity compatible con Google; sin dependencia
  nueva ni instrumentación/exportación OpenTelemetry configuradas por FS. Correlacionar IDs de aplicación sin inventar traces/spans.
  Logs de éxito después del commit; no imprimir cuerpos, URLs, secretos ni mensajes
  de excepción externos. Reglas y formato en `docs/detailed/LOGGING.md`.
- Semáforo solo limita una instancia: reservar con tryAcquire antes de reclamar y
  liberar sobrantes/fallas/trabajos en finally. PostgreSQL SKIP LOCKED, token y reserva
  coordinan instancias distintas; el permiso local no es un bloqueo distribuido.
- Mantener cambios acotados. No modificar el servicio de perfiles sin autorización específica.
  No hacer commits ni pushes salvo instrucción explícita posterior.
- Al agregar contenido a una carpeta con `.gitkeep`, eliminarlo en el mismo cambio,
  también si el contenido se agregó en subcarpetas. Conservar placeholders de carpetas vacías.

## Entorno y secretos

No leer `.env` ni ningún `.env.*`, salvo `.env.example`. Incluye búsquedas, diffs,
historial, logs, comprimidos y herramientas que impriman su contenido. Excluirlos
de búsquedas. No pedir permiso para leerlos ni solicitar al usuario sus valores.

Si una operación involucra variables sensibles, indicar nombres y pasos para que
el usuario la realice en su entorno y comparta solo resultados sanitizados. No
imprimir el entorno del proceso. Descartar todo valor recibido al terminar la labor:
no reutilizarlo ni guardarlo en código, archivos, logs, documentos, resúmenes,
memoria o mensajes a otros agentes.

## Verificación

Para cambios de comportamiento o dependencias: compilar, ejecutar tests relacionados,
Spotless y cobertura mínima del 70%, sin debilitar controles. Reauditar dependencias
según las guías técnicas. Para cambios solo documentales: revisar contenido, enlaces,
coherencia con el repositorio y `git diff --check`; no repetir tests sin motivo.

No versionar generados o secretos. Informar validaciones y límites reales. No usar
`make down` o `make clean` como limpieza genérica: eliminan volúmenes. No migrar ni
baselinar bases existentes por suposición.
