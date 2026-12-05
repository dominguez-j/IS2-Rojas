# Historial de la documentación

Versión de documentación: v5.5.0.

Referencia del versionado documental de FS. Las fechas indican preparación;
no implican commit, etiqueta ni publicación. La versión del servicio y las de
los mensajes se gestionan por separado. Política: [guía documental](DOCUMENTATION_GUIDELINES.md).
Formato inspirado en [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## v5.5.0 — 2026-11-25

- FS expone la reserva PUT de avatar y las firmas GET del original y la miniatura. La reserva usa `Idempotency-Key`, se persiste en V26 y vence en cinco minutos.
- Se documentan la excepción HTTP en el ADR 0010, el contrato de las tres rutas, la configuración y el esquema. La activación queda apagada por defecto.

## v5.4.0 — 2026-11-22

- FS valida, genera la miniatura y borra los archivos de los íconos de servidor (`pending/server-icons/`), con eventos propios en `server-icon.events` y la cola de bajas `bis.server-icon.deletion.v1`. La miniatura de cada familia se publica con su propio contrato. AsyncAPI 2.6.0 agrega los canales y mensajes del ícono.

## v5.3.0 — 2026-11-19

- FS responde solicitudes de replay de confirmación y conserva la identidad original del aviso. El contrato distingue el replay de una reserva cerrada y el de una baja física.

## v5.2.0 — 2026-11-19

- FS registra en outbox el aviso para Messaging al confirmar la primera generación de un adjunto.

## v5.1.0 — 2026-11-19

- La limpieza de adjuntos vinculados y abandonados instala marcadores permanentes y conserva la generación observada antes de reemplazarla.

## v5.0.0 — 2026-11-19

- El commit de borrado lógico en Messaging invalida nuevas autorizaciones de descarga. FS retira el PUT interno y V24 retira el campo de revocación con despliegue coordinado.

## v4.19.2 — 2026-11-19

- Contrato AMQP para pedir replay de la confirmación y notificar el cierre de una reserva.

## v4.19.1 — 2026-11-19

- Contrato AMQP de confirmación de carga de adjuntos para Messaging.

## v4.19.0 — 2026-11-19

- Plan de fencing permanente, confirmación durable y replay de adjuntos. Incluye el retiro coordinado de la revocación previa de descargas.
- Nota sobre la retención de reservas y registros de avatares, miniaturas y adjuntos.

## v4.18.2 — 2026-11-18

- Se centraliza la creación de avisos por tipo de tarea y se documenta su entrega después del commit de JPA.

## v4.18.1 — 2026-11-18

- Se explicitan los puertos de identidad de FS, la prueba de reactivación con trabajo acumulado y el disparador poscommit compartido entre flujos.

## v4.18.0 — 2026-11-18

- El respaldo del despacho rota los grupos por tandas y registra un aviso cuando despacha tareas que llevan al menos 15 minutos elegibles y registradas.
- Se documentan las ventanas durables, la capacidad local y la evaluación de un ejecutor dedicado para el respaldo.

## v4.17.0 — 2026-11-17

- Despacho de reconciliación por LavinMQ con flag independiente y dos respaldos durables. V23 incorpora tareas existentes.
- Retiro de los cuatro pollers de ejecución. Los flags de despacho permiten pausar cada flujo y conservar el trabajo admitido.
- Adopción de FS (Files Service) en la documentación, consolidación de flujos y registro de los pendientes de F7. AsyncAPI incluye el resultado de validación de emojis.

## v4.16.0 — 2026-11-17

- Despacho opcional de bajas de emojis por LavinMQ con flag independiente y recuperación de tareas admitidas mediante V22.
- Persistencia Spring Data JPA para limpieza y bajas de adjuntos, presupuesto técnico centralizado y operaciones separadas para despacho, ejecución y recuperación.

## v4.15.0 — 2026-11-17

- Despacho opcional de generación de miniaturas por LavinMQ. V21 agrega el respaldo de señales para tareas admitidas y mantiene independiente la recuperación de aprobaciones sin tarea.
- Criterio de aviso para tareas demoradas que despache el futuro barrido compartido.

## v4.14.0 — 2026-11-17

- Despacho opcional de validaciones por LavinMQ con flag independiente, reclamo por identidad y respaldo de 12 horas. V20 incluye las tareas ya admitidas y conserva la inspección y promoción de imágenes.

## v4.13.0 — 2026-11-17

- Despacho opcional de bajas de avatares por LavinMQ con activación independiente, entrega diferida, DLQ y respaldo de 12 horas. V19 conserva la identidad y elegibilidad de las tareas existentes.

## v4.12.0 — 2026-11-16

- Fases de migración de los pollers de BIS y modo de publicación del outbox por identidad tras el commit, con respaldo cada 12 horas.
- Al agotar los reintentos inmediatos de publicación, BIS registra un ERROR y conserva el evento pendiente. V18 recupera publicaciones ya agotadas.

## v4.11.0 — 2026-11-16

- Contrato y diagrama de la baja física de adjuntos vinculados de canal y DM, con recuperación semanal y aviso WARN por baja pendiente en Messaging.
- Plan separado para migrar los pollers de un segundo a despacho interno por LavinMQ.

## v4.10.0 — 2026-11-16

- Ejecución de la limpieza de adjuntos abandonados en BIS, con decisión durable de Messaging, borrado por generación, confirmaciones tardías y alerta al agotar reintentos. Aceptación en staging pendiente.

## v4.9.0 — 2026-11-16

- Admisión, despacho diferido y respaldo de limpieza de adjuntos en BIS, con contrato de cierre en Messaging y distinción de la posible baja asincrónica de mensajes.

## v4.8.0 — 2026-11-16

- Plazo de vinculación de adjuntos de 24 horas desde el vencimiento de la URL. El respaldo de limpieza solo recupera el despacho en LavinMQ y mantiene un único consumidor responsable del borrado.

## v4.7.0 — 2026-11-16

- Descarga autorizada de adjuntos de DM mediante una consulta HTTP por solicitud a Messaging, con denegación de consultas posteriores al borrado confirmado.

## v4.6.0 — 2026-11-16

- Descarga autorizada de adjuntos de canal con firma por generación, consulta HTTP de permisos y vínculo, y revocación previa al borrado del mensaje.
- El plan de descarga de adjuntos de DM consulta a Messaging por HTTP en cada solicitud y difiere el caché hasta que el tráfico lo justifique.

## v4.5.0 — 2026-11-16

- Confirmación de cargas de adjuntos por Pub/Sub y consulta de estado por Messaging.
- Contrato WebSocket para preparar adjuntos, vincularlos al mensaje y consultar su estado.
- Planes de implementación en `docs/plans/` y ADR 0009 sobre despacho interno por LavinMQ.

## v4.4.0 — 2026-11-14

- Procedimiento vigente de despliegue en Cloud Run, verificación del backlog y rollback.
- Contrato de reserva de adjuntos, decisión de comunicación HTTP y plan de migración
  de identidad a Azure. BIS persiste reservas en PostgreSQL y emite URLs de carga V4.

## v4.3.0 — 2026-11-14

- El plan de JIRA-369 describe la carga y descarga de adjuntos, sus pruebas
  por fase y las decisiones pendientes. El ADR 0007 documenta la autorización
  de descargas y la invalidación del caché de DM.
- GitHub Actions conserva las comprobaciones de CI. El plan registra el
  servicio de BIS en Cloud Run y la conexión de Cloud Build pendiente.

## v4.2.4 — 2026-11-08

- WARN/ERROR de validación, recepción, publicación, miniaturas, polling y scheduler
  incluyen explicaciones fijas y tipos de causas acotados, sin mensajes externos.
- Los fallos inesperados conservan clase, método y línea de aplicación para ubicar
  su origen sin imprimir stacks completos ni rutas externas.
- Persistencia conserva SQLSTATE sanitizado; el broker distingue NACK, falta de ruta,
  timeout e interrupción; ImageKit conserva estado HTTP y clase de fallo.
- Los fallos de miniatura indican etapa y los trabajos que escapan del flujo
  conservan la identidad de la tarea para diagnóstico, sin alterar sus reintentos.

## v4.2.3 — 2026-11-08

- Las bajas GCS explican el error mediante textos sanitizados, motivo permitido,
  reintentabilidad del proveedor y contexto del upload, obligación y formato del
  bucket persistido. Distinguen reintento programado de ciclo agotado sin imprimir
  mensajes externos, buckets, claves ni secretos.

## v4.2.2 — 2026-11-06

- Los fallos de baja en GCS incluyen la operación y el código del proveedor en
  el evento correlacionado de la tarea, con mensajes y objetos omitidos.

## v4.2.1 — 2026-11-06

- Los recibos de reclamo usan los valores devueltos por PostgreSQL para permitir
  el reintento de tareas de recuperación ya cargadas en la transacción.
- Los warnings del poller compartido identifican el flujo en `labels.workflow`.

## v4.2.0 — 2026-11-02

- Recuperación opt-in de tareas TN faltantes por ventanas UTC de quince minutos,
  controlada por BIS_RECOVER_MISSING_THUMBNAIL_FEATURE_ENABLED y desactivada por defecto.
- Reclamos RECOVER_MISSING_THUMBNAILS con owner/token/lease, reloj PostgreSQL,
  paginación y renovación; admisión atómica por upload sin ejecutar transformaciones.
- Admisión compartida con validación, exclusión de cancelados y trabajos existentes,
  recuperación tras caída y protección frente a tokens vencidos.
- Migración V8 para el nuevo tipo de tarea; configuración, organización y despliegue
  documentados sin cambios en el contrato de resultados de miniaturas.
- Extracción estática ImageKit para todos los originales, sin necesitar recuperar
  un indicador de animación de las aprobaciones persistidas.

## v4.1.0 — 2026-10-30

- Generación de TN opt-in con ImageKit core 3.7.1, admisión atómica tras aprobación,
  poller dedicado y concurrencia inicial de dos tareas en virtual threads por instancia.
- WebP estático proporcional hasta 256 × 256, calidad 80 y máximo de 300.000 bytes;
  alpha conservado, orientación EXIF y primer fotograma para entradas animadas.
- Migración V7, snapshot durable por upload_id, recuperación GCS por procedencia y
  renovación única del reclamo antes de consumir ImageKit; sin garantía de cómputo único.
- Contrato AvatarThumbnailCompleted.v1 y AsyncAPI 2.1.0; éxito/fallo por outbox,
  cinco intentos técnicos y cancelación sin resultado de miniatura.
- Familia de baja ampliada con clave TN y marcador permanente; configuración,
  restricciones de despliegue y decisión arquitectónica documentadas en ADR 0006.

## v4.0.0 — 2026-10-30

Los límites predeterminados restringen la admisión de imágenes a 8192 píxeles
por dirección y 10.000.000 píxeles totales. La interfaz de validadores usa rechazo
por excepción y composición mediante `apply`.

- Límites configurables de dimensiones y píxeles por ConfigVault; defaults inclusivos
  de 8192 por dirección y 10.000.000 píxeles, con reglas de dominio independientes.
- Inspección modular mediante un contexto local y validadores concatenables con
  `apply`, rechazo por excepción específica y cierre de recursos ImageIO por etapa.
- Finales de línea LF explícitos para Java y POM, con formato consistente entre
  Windows, WSL y los hooks de commit.
- Coordinación outbox mediante commands y queries de aplicación; adaptadores sin
  dependencias entre repositorios ni consultas de aplicación para resolver familias.
- Pruebas adaptadas a los puertos específicos y nuevas regresiones de rollback,
  estados persistidos y leases vencidos.
- Retiradas las pruebas arquitectónicas; las verificaciones se centran en
  comportamiento y contratos, sin imponer paquetes, imports ni estructura interna.

## v3.0.1 — 2026-10-29

- Incorporado el ADR 0005 sobre validación, eliminación y coordinación de tareas.
- Enlazado desde arquitectura y distinguido el alcance futuro de emisión de URL
  firmadas, que no se implementa en el repositorio.

## v3.0.0 — 2026-10-29

- Cambio de procesamiento: Pub/Sub confirma la admisión durable de inbox y tarea
  antes de inspeccionar la imagen. La recuperación y los reintentos quedan en PostgreSQL.
- Poller VALIDATE_IMAGE con owner, token y lease; cierre de tarea, resultado,
  inbox y outbox en un commit, con protección ante reclamos obsoletos.
- Recepción Pub/Sub en virtual threads y validación en platform threads acotados,
  con concurrencias independientes mediante ConfigVault.
- Migración V6, contratos y procedimientos alineados a la ejecución asincrónica.
  Se conserva el límite de 5.000.000 bytes y la validación estructural PNG/JPEG/WebP.

## v2.5.0 — 2026-10-29

- El ejecutor acotado admite seleccionar platform threads o virtual threads por
  flujo, preservando virtual threads como comportamiento predeterminado.
- Se mantienen reserva de capacidad, devolución de permisos y cierre administrado.

## v2.4.1 — 2026-10-29

- Guava 33.7.2-jre y BOM OpenTelemetry 1.67.0 aplican los parches de
  GHSA-xxph-c9ww-hj94 y GHSA-ccrj-gw8r-854m, respectivamente.
- Conservados los transportes Google y la exclusión de grpc-netty-shaded.

## v2.4.0 — 2026-10-29

- Adaptadores registrados mediante anotaciones Spring, con activación condicional,
  inyección por constructor y cierre administrado; retiradas fábricas duplicadas.
- Explicitada la transferencia de propiedad de los registros periódicos al resultado
  cancelable, sin cerrarlos al salir del caso de uso.
- Virtual threads por tarea en publicación outbox y ejecución DELETE/RECONCILE,
  conservando capacidad acotada, reservas, tokens y cierre.
- Consumidores AMQP de bajas en virtual threads; validación y scheduler conservan
  platform threads. Revisados los restantes ejecutores de I/O.
- Aclarada la recuperación defensiva RECONCILE y documentado el flujo propuesto de
  miniaturas, sin implementar generación ni cambiar contratos.
- `pending/` queda reservado a elecciones abiertas: retiradas referencias ya
  decididas o implementadas, aun cuando falten pruebas, integración o despliegue.
- Separado el alcance acordado de miniaturas de sus alternativas por resolver.

## v2.3.0 — 2026-10-28

- Centralizadas inyecciones de entorno en componentes ConfigVault y SecretVault;
  ContractVault conserva solo constantes. Buckets, Pub/Sub e intervalos usan ConfigVault.
- Catálogo YAML separado en vault.config/vault.secret, con aliases compatibles con
  autoconfiguración Spring y sin cambiar nombres de variables de despliegue.
- Coordinación de pollers en aplicación mediante puertos PeriodicScheduler y
  TaskExecutor; fixedDelay con registro cancelable, sin cambiar contratos ni reservas.
- Scheduler, pools y semáforos en adaptadores scheduled de publicación y bajas.
- Documentados programación, capacidad, cierre y preferencia por imports de tipos.

## v2.2.0 — 2026-10-28

- Registradas las fachadas de aplicación como servicios y su factory de eventos como componente,
  sin duplicar su construcción en configuración.
- Trasladadas las decisiones de validación a modelos, políticas y operaciones de aplicación,
  conservando transacciones cortas y puertos específicos para persistencia y serialización.
- Documentados límites actuales, otros acoplamientos detectados y alternativas de polling
  en aplicación; los pollers conservan su implementación hasta decidir la propuesta.

## v2.1.0 — 2026-10-28

- Movidos los nombres de buckets a ContractVault y la reserva de bajas a ConfigVault,
  con implementaciones en configuration; aplicación deja de leer propiedades con @Value.
- Consolidado el refactor de bajas con obligación, solicitudes y recibos separados,
  puertos de persistencia específicos y composición Spring opt-in.
- Documentado el puerto transaccional de aplicación, sus garantías exigidas y la
  traducción de errores técnicos en adaptadores, sin handler HTTP.
- Precisadas las claves distintas de inbox y resultado outbox para replay.
- Preferida concatenación simple con `+`; StringBuilder queda para acumulación justificada.
- Actualizadas configuración y pruebas para rollback, concurrencia, replay y conservación de ubicaciones.
- Acotada la instrumentación de JaCoCo a clases de BIS; se mantiene la cobertura mínima del 70%.

## v2.0.1 — 2026-10-16

- Documentadas en IMPORTANT las mejoras diferidas de inspección reutilizable,
  comparación de resultados, reservas y contención de locks, sin implementarlas.
- Aclarados presupuesto, concurrencia y diferencias entre platform threads,
  virtual threads y vCPU; conservado el modelo de ejecución actual.

## v2.0.0 — 2026-10-15

- Cambio incompatible: baja v3 por upload_id y confirmación v2, sin referencias GCS públicas.
- BIS resuelve y conserva la familia interna, admite cancelación sin notificación y descubre generaciones al borrar.
- Conservados placeholders permanentes, coordinación durable, límites de reintentos y despliegue worker pool sin HTTP.
- Documentados vencimiento definitivo en perfiles, neutralidad de la baja lógica y corte coordinado.
- Retirada la comprobación parcial de generación fija del marcador: todas las ubicaciones
  aceptan marcadores válidos del upload. V5 elimina únicamente la columna correspondiente;
  se conservan las precondiciones de generación de cada operación GCS.
- Consolidada la documentación sobre el estado vigente; retirados contratos y explicaciones
  legacy fuera de este changelog, que conserva el historial como única excepción.
- Conservadas las notas de lectura en Javadoc. Verificación local del 2026-10-16:
  144 pruebas correctas y cobertura de líneas del 92,17 % con PostgreSQL descartable.

## v1.7.1 — 2026-10-15

- Agregadas descripciones breves de las siete tablas junto al DER, distinguiendo
  carga, promoción, obligación de baja y solicitudes numeradas de ejecución.
- Aclarados los términos fence/placeholder y Blob, y el motivo y los límites de
  renovar la reserva durante la ejecución de una baja.
- Conservados los comentarios de lectura y sus ajustes en validación, bajas y tareas,
  sin modificar el comportamiento ni corregir las notas pendientes de revisión.

## v1.7.0 — 2026-10-14

- Centralizados los identificadores contractuales en ContractVault, separados de secretos.
- Tipados los estados de coordinación persistidos mediante enums documentados, sin cambiar
  los nombres del esquema ni los contratos públicos.
- Precisados retornos, identidad, efectos y condiciones de carrera del flujo de validación.
- Conservadas las notas de lectura del usuario, incluidas las que se revisarán más adelante.

## v1.6.0 — 2026-10-13

- Organizados commands, queries y usecases por flujo y operación.
- Concentrada la orquestación de validación, baja y publicación en usecases;
  las fachadas delegan únicamente a los casos de uso de su flujo.
- Precisados los límites de handlers, las escrituras lógicas atómicas y las
  transacciones cortas, sin cambios de contratos ni esquema.
- Documentadas las pruebas arquitectónicas que protegen esas responsabilidades.

## v1.5.0 — 2026-10-12

- Documentadas las siete entidades del esquema y los repositorios JPA que reemplazan JDBC.
- Detallados los reclamos atómicos, bloqueos, refresco de entidades y transacciones cortas.
- Aclaradas la validación del esquema existente, la precisión temporal y la protección de logs.
- Actualizadas las guías y el recorrido de procesamiento sin cambiar los contratos ni el esquema.

## v1.4.0 — 2026-10-10

- Baja por tareas durables, marcadores permanentes, cierre por outbox y recuperación.
- Contratos/configuración alineados y pruebas de bajas, concurrencia y rollback.
- Dispatcher compartido, sin virtual threads ni nuevas dependencias.
- Documentada la integración de comandos v2 y cargas condicionadas del servicio de perfiles.

## v1.3.0 — 2026-10-09

### Ampliaciones

- Incorporada nota destacada en README y `docs/IMPORTANT.md` sobre virtual threads,
  consumo de recursos y ahorro sujeto a medición; migración diferida sin implementar.
- Registrada la optimización futura en pending, conservando hilos tradicionales.
- Documentado OutboxPoller: mensajes, despacho asincrónico, hilos de publicación,
  semáforo local, reparto PostgreSQL, fallos, configuración y ciclo de vida.
- Explicitada la publicación independiente por outbox en el flujo de imágenes.

## v1.2.0 — 2026-10-08

### Ampliaciones

- Documentada etapa 1 de validación estructural, promoción protegida, consumo
  Pub/Sub y publicación confirmada por outbox; eliminación reservada para etapa 2.
- Incorporado documento de decisiones de implementación y configuración del flujo.
- Acordadas fachadas de aplicación/adaptador, commands/queries modulares, resultados
  propios y usecases con transacciones cortas; conservada separación de GCS/broker.
- Formalizadas convenciones de Lombok, value objects/enums, Optional, excepciones
  descriptivas, factories, estilo funcional y patrones según necesidad.
- Separadas políticas de formato mediante factory/strategy y WebP iterativo.
- Documentados logs JSON, niveles, correlación, protección de datos y límites sin
  instrumentación OpenTelemetry; logs de éxito posteriores al commit.
- Aclarado semáforo local y reparto PostgreSQL; adquisición de permisos antes del reclamo.

## v1.1.0 — 2026-10-08

### Ampliaciones

- Explicitados modelos con comportamiento y value objects propios de aplicación;
  tareas y su puerto de repositorio pertenecen a esa capa, no al dominio de imágenes.
- Definido el patrón de modelos, políticas estáticas de validación y servicios de
  modelo en dominio y aplicación, sin extenderlo todavía a adaptadores.
- Aclarada la persistencia disponible: JPA/Hibernate como dependencia y JDBC para
  reclamos atómicos PostgreSQL, con sus razones, límites y pruebas.

## v1.0.1 — 2026-10-08

### Mantenimiento

- Incorporado este historial como referencia central de versiones documentales.
- Unificada la denominación “el servicio de perfiles” y retiradas referencias a
  repositorios específicos y nombres de colas administradas por consumidores externos.
- Centralizada la versión documental en este changelog, enlazado desde el README;
  retiradas las marcas de versión de los documentos individuales. AsyncAPI conserva
  su versión de contrato independiente. Se mantienen tipos de mensaje, exchanges,
  routing keys y garantías de procesamiento.

## v1.0.0 — 2026-10-08

### Base inicial

- Consolidado el diseño DDD/hexagonal, async-first y despliegue stateless en
  Cloud Run worker pool con GCS/Pub/Sub pull, LavinMQ y PostgreSQL en Neon.
- Documentados inbox/outbox, coordinación de promociones y bajas, tareas
  recuperables, reintentos y precisión temporal de microsegundos.
- Incorporados contratos Markdown/AsyncAPI y plan Java, distinguiendo bootstrap
  implementado de flujos de negocio en desarrollo.
- Establecidas reglas de documentación, secretos, entorno y auditoría de dependencias.
