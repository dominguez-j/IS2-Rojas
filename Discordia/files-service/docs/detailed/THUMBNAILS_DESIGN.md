# Generación de miniaturas

Estado: implementado y desactivado por defecto. Consultar la
[configuración](CONFIGURATION.md#miniaturas), el [contrato](../../contracts/AVATAR_THUMBNAIL.md)
y la [decisión arquitectónica](../adr/0006-thumbnail-generation.md).

Una validación positiva conserva su resultado sin esperar la miniatura. FS
registra una tarea durable de generación para el mismo upload_id. Un proceso
dedicado reclama esas tareas y solicita la transformación a ImageKit mediante
I/O con virtual threads y capacidad acotada. FS guarda la miniatura final en GCS.
No se incorpora generación local mediante Thumbnailator ni libvips.

La generación tiene un flag desactivado por defecto; deshabilitado no admite
nuevas tareas ni ejecuta las pendientes, y no solicita transformaciones a ImageKit.
Los cambios de configuración requieren redespliegue. El servicio de perfiles
también controla la disponibilidad de imágenes mediante su propio flag.

Tras generar y cargar la miniatura en GCS, FS notifica al servicio de perfiles
por LavinMQ mediante outbox. El frontend tolera que todavía no esté disponible
y administra su caché. La baja incluye las miniaturas y sus marcadores permanentes
para impedir que una generación tardía restaure una carga cancelada.

## Consecuencias para la implementación

La validación implementada inspecciona cabeceras sin decodificar todos los píxeles.
Aplica máximos configurables de 8192 por dirección y 10.000.000 píxeles por defecto,
además del límite de 5.000.000 bytes. Estos límites no garantizan un presupuesto
de memoria ni de fotogramas. ImageKit realiza la transformación; FS debe acotar
las transferencias y la concurrencia del ejecutor.

La salida es WebP estático, calidad 80, conserva proporciones dentro de 256 por
256 píxeles y usa una representación RGBA8 de hasta 256 KiB. Ante una entrada
animada se extrae el primer fotograma. Todas las solicitudes usan extracción de un
único frame, también para originales estáticos, sin detectar animación al recuperar
aprobaciones. El archivo no puede superar 300.000 bytes;
el exceso termina la generación con fallo, sin reducción automática en este alcance.
Se guarda en el bucket validado como `thumbnails/<upload_id>.webp`: una única
miniatura por upload; múltiples variantes requieren una v2.
Conserva alpha, aplica orientación EXIF y no amplía originales pequeños.

La concurrencia inicial es dos por instancia, configurable. El reclamo usa owner,
token y lease con una sola renovación a cinco minutos antes de consumir ImageKit;
no incorpora advisory locks ni heartbeat periódico. Se acepta el riesgo residual
de repetir una transformación. Las fallas técnicas admiten cinco intentos totales
con backoff exponencial; al agotarlos se conserva y notifica el fallo, sin reactivación
automática ni por comando externo en este alcance.

FS descarga el resultado ImageKit y lo sube a GCS. El original se entrega al
Web Proxy mediante una URL firmada temporalmente con IAM, sin claves Google JSON.
Las solicitudes ImageKit también se firman. Su caché se conserva y sus URLs no se
distribuyen al frontend; una URL filtrada todavía vigente no se revoca por borrar GCS.

El original puede estar aprobado mientras su miniatura está pendiente o falló;
la falla del derivado no cambia retroactivamente esa aprobación. El contrato
de resultados debe contemplar duplicados, eventos fuera de orden y cargas
reemplazadas o canceladas. El servicio de perfiles no debe reactivar una carga
por recibir un resultado tardío.

Las operaciones GCS siguen fuera de transacciones de base. Una escritura aceptada
por GCS y no consolidada en PostgreSQL necesita recuperación idempotente, con
procedencia y generación comprobadas. Se conservan las garantías de
[coordinación de operaciones](OPERATION_COORDINATION.md).

## Organización del código y persistencia

CompleteValidationUseCase admite registro y tarea GENERATE_THUMBNAIL junto con
resultado, inbox y outbox de aprobación. AdmitThumbnailUseCase y la recuperación
reutilizan AdmitThumbnailHandler para guardar snapshot y tarea en el commit del
llamador, sin ejecutar ImageKit.

Con `BIS_THUMBNAIL_ENABLED=true` y `BIS_THUMBNAIL_EVENT_DISPATCH=true`, el commit
de la tarea despierta el publicador local. La señal persistente lleva el
`task_id` al exchange directo diferido `bis.thumbnail.work`, por la ruta
`thumbnail.generate.execute.v1` hacia la cola durable `bis.thumbnail.work.v1`.
El consumidor reserva capacidad en el ejecutor de miniaturas y reclama por
identidad con token, lease y reloj de PostgreSQL. Hace ACK al verificar el
cierre durable o confirmar una señal diferida según el backoff o la reserva.
Una entrega terminal se confirma sin repetir ImageKit ni GCS. La DLQ
`bis.thumbnail.work.v1.dlq` conserva entregas descartadas y el observador
registra `GENERATE_THUMBNAIL_DELIVERIES_EXHAUSTED` cuando se agota el límite del broker.

V21 habilita el respaldo de señales al arrancar y cada 12 horas, con una ventana
compartida entre réplicas. Recupera tareas ya admitidas, incluidas las que existían
antes de activar el modo y siguen recuperables pese a una confirmación previa.
El barrido de tareas faltantes cubre aprobaciones que todavía carecen de tarea.
Con el flag de despacho apagado, las tareas admitidas quedan pendientes de generación.

ExecuteThumbnailUseCase orquesta preparación, recuperación, transformación,
intención de escritura y consolidación. ImageKitThumbnailTransformer firma la URL
con el SDK core 3.7.1, realiza el GET y descarga con límite real y deadline.
GcsThumbnailSourceSigner firma la generación exacta mediante IAM. GcsThumbnailStorage
crea con condición de ausencia y comprueba procedencia; no reemplaza marcadores.

ThumbnailJob encapsula las transiciones y conserva fuentes, receta, event_id y
salida terminal en thumbnail_generation, con PK/FK por upload_id y snapshot JSONB.
WRITING recuerda la intención durable antes de subir. Worker_task conserva la única
reserva y presupuesto técnico. Los repositorios solo serializan, leen y escriben;
las transacciones cortas y las decisiones viven en los casos de uso de aplicación.

La reserva inicial y su única renovación usan cinco minutos por defecto, con reloj
PostgreSQL. Preparar escritura no vuelve a renovar. No hay heartbeat periódico.
Una generación existente con procedencia de fuentes y receta coincidentes permite
consolidar sin volver a solicitar ImageKit. Ante fallo definitivo o agotamiento,
resultado, cierre de tarea y evento FAILED se guardan juntos. La cancelación no
emite resultado de miniatura y no puede reactivar una carga.

Los caminos de TN toman primero upload_control antes de mutar tarea/snapshot.
El reclamo de generación termina su transacción antes de ejecutar y el publicador no
vuelve al upload. Recuperación de bajas toma obligaciones directamente; no existe
una regla global de que toda transacción empiece por upload_control. La revisión
no identifica un ciclo introducido por TN, sin garantizar ausencia absoluta de
deadlocks. Las pruebas cubren contención, expiración, cancelación y rollback.

## Recuperación de tareas faltantes

`BIS_RECOVER_MISSING_THUMBNAIL_FEATURE_ENABLED` está apagado por defecto y requiere
`BIS_THUMBNAIL_ENABLED=true`. PollMissingThumbnailsUseCase admite una tarea
RECOVER_MISSING_THUMBNAILS por ventana UTC de quince minutos, usando el reloj
PostgreSQL y la clave `recover-missing-thumbnail:<inicio UTC>`. Reiniciar instancias
no repite una ventana completada; habilitar permite procesar la ventana actual
inmediatamente. No crea barridos para intervalos transcurridos sin workers.
Las tareas de barrido ya admitidas conservan su recuperación durable.
Ventanas distintas pueden solaparse si un recorrido tarda más que el intervalo;
los locks por upload y las identidades únicas conservan una sola admisión de TN.

Un ejecutor independiente usa un virtual thread y capacidad local uno. El scheduler
solo admite/reclama y despacha el barrido; no recorre uploads en su platform thread
compartido. SKIP LOCKED y owner/token/lease coordinan instancias. Se reutiliza el
lease de TN, inicialmente cinco minutos, renovado entre páginas y antes de cada
admisión. Las comprobaciones de trabajo recuperable usan el poll interval de TN;
el barrido completo se admite por ventana de quince minutos.

FindMissingThumbnailsHandler consulta páginas por upload_id, cien candidatos por
defecto. Exige recibo COMPLETED con resultado APPROVED, fuentes coincidentes y
promoción COPIED de la generación exacta aprobada. Excluye controles cancelados y
cualquier snapshot o tarea TN existente, sin importar su estado. Una promoción sin
aprobación final no es candidata. No reactiva FAILED, CANCELLED o EXHAUSTED ni
reconstruye inconsistencias de snapshot/tarea.

Por candidato, RecoverMissingThumbnailsUseCase bloquea primero upload_control,
comprueba/renueva el token y relee elegibilidad antes de admitir snapshot y
GENERATE_THUMBNAIL en un commit corto. No consulta GCS, ImageKit ni la base de
perfiles. El modo de ejecución activo recibe las tareas admitidas. Una baja que
gana el lock impide la admisión; una posterior conserva las protecciones del worker.

Una caída conserva las admisiones confirmadas. Al recuperar el lease se vuelve a
consultar faltantes sin duplicarlas. Un token obsoleto no admite trabajo ni completa
el barrido. Fallas técnicas admiten cinco intentos con backoff exponencial; un ciclo
agotado se conserva. Otra ventana puede revisar uploads todavía faltantes, sin
reactivar TNs registradas. Los candidatos que aparecen detrás del cursor quedan
para otra ventana. La base acredita copia registrada, no existencia actual de
objetos eliminados fuera de FS; el worker resuelve esos fallos con sus reintentos.

Apagar el flag mediante redespliegue detiene nuevos barridos/reclamos, sin eliminar
tareas ni deshabilitar generación normal. Instancias de la revisión anterior pueden
terminar trabajo mientras se retiran. Apagar también BIS_THUMBNAIL_ENABLED detiene
admisión y ejecución de miniaturas.

## Despliegue y alcance pendiente

Revisar V7 antes de migrar una base existente y coordinar el reemplazo de workers;
no mezclar con instancias que rechacen la clave TN en las familias de baja.
JPA validate requiere la tabla aun con generación apagada. Revisar/aplicar V8 antes
de habilitar recuperación: amplía el tipo admitido por worker_task sin crear tablas
ni modificar resultados existentes. La recuperación opt-in cubre originales aprobados
con generación apagada. Un worker de miniaturas puede procesar
tareas admitidas con validación deshabilitada; requiere persistencia, GCS y broker.

En el despliegue manual se verifican permisos IAM, firmas y vencimientos, lectura
del original, primer fotograma animado, orientación/transparencia y salida GCS.
Los tests del repositorio usan PostgreSQL real y dobles de proveedores; no acreditan
esa integración desplegada. No hay generación de respaldo a 64 × 64, múltiples TN
por upload ni comando externo de reactivación en este alcance.
