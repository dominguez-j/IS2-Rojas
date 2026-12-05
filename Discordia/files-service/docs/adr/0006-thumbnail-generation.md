# ADR 0006: miniaturas asincrónicas con ImageKit y almacenamiento GCS

Estado: aceptado; flujo implementado y desactivado por defecto. Las verificaciones
reales de despliegue corresponden al operador.

## Contexto

Los originales aprobados pueden ocupar hasta 5.000.000 bytes. La caché del cliente
necesita imágenes menores, sin trasladar ese tamaño a cada avatar descargado.
FS debe conservar trabajo entre reinicios y coordinar la baja con escrituras
externas que una transacción PostgreSQL no puede cancelar.

## Decisión

Una aprobación admite en su mismo commit una miniatura por upload y una tarea
GENERATE_THUMBNAIL cuando el flag está habilitado. El resultado del original y
su outbox no esperan la generación. La ejecución usa virtual threads por
tarea y semáforo de dos permisos iniciales por instancia.

ImageKit transforma el original mediante Web Proxy con acceso GCS GET V4 a una
generación exacta y firma propia del proveedor. Google firma mediante IAM y
cuenta administrada, sin exportar claves JSON. El SDK oficial core construye y
firma la URL absoluta; FS descarga la salida acotada y la sube a GCS. El cliente
accede únicamente a GCS. El proveedor conserva su caché, sin purga por baja.

La salida es WebP estático, calidad 80, proporcional hasta 256 × 256 sin ampliar,
con alpha conservado y orientación EXIF aplicada. Una entrada animada usa el
primer fotograma. Todas las solicitudes usan extracción estática de ImageKit,
también sobre originales estáticos; las aprobaciones recuperadas no necesitan
un indicador de animación. FS comprueba que la salida no sea animada.
El máximo comprimido es 300.000 bytes. Excederlo es un fallo terminal;
no se genera automáticamente una salida de 64 × 64 en este alcance.

Guardar snapshot durable en thumbnail_generation con PK por upload y reserva
únicamente en worker_task. Persistir receta, fuentes exactas, event_id estable e
intención de escritura. Reclamar con SKIP LOCKED y owner/token/lease. Renovar una
vez a cinco minutos antes de consumir ImageKit, sin heartbeat periódico ni locks
durante I/O. No hay idempotencia contractual del cómputo ImageKit: se acepta el
costo residual de duplicar solicitudes por caída, timeout o vencimiento.

La clave es thumbnails/UPLOAD_ID.webp en el bucket validado. Escribir con
precondición de ausencia y metadatos de procedencia. Recuperar escrituras cuya
respuesta se perdió antes de repetir ImageKit. La baja conoce esta clave aunque
todavía no exista e instala allí un marcador permanente. Las transiciones de
aplicación toman primero el control del upload; el token impide commits obsoletos
y el marcador GCS impide escrituras tardías tras cancelar.

Resultado, cierre de tarea y outbox se consolidan juntos. El evento
AvatarThumbnailCompleted.v1 informa AVAILABLE o FAILED. Los íconos de servidor
siguen el mismo flujo y publican ServerIconThumbnailCompleted.v1 para el servicio de
servidores; el tipo de carga, deducido del original, elige el contrato. Las fallas técnicas tienen
cinco intentos totales con backoff; agotamiento notifica sin reactivar. Cancelación
no emite disponibilidad ni fallo. Los eventos pueden llegar duplicados o fuera
de orden: perfiles no reactiva un upload cancelado.

## Consecuencias

El original puede estar aprobado aunque la miniatura no esté disponible. El flag
apagado no admite ni ejecuta trabajo y no exige clave ImageKit. Requiere redespliegue;
la recuperación opt-in admite tareas faltantes cada quince minutos desde la base
de FS, con una tarea durable por ventana UTC, token/lease, páginas y commits cortos.
No ejecuta ImageKit ni reactiva TNs existentes o uploads cancelados. Las tareas admitidas
pueden procesarse con el worker de validación deshabilitado.

No hay atomicidad PostgreSQL/GCS/ImageKit/broker ni exclusividad absoluta de I/O.
RGBA8 de 256 × 256 limita los píxeles a 256 KiB, no la memoria total de un decoder.
Las URLs internas son efímeras; una URL filtrada vigente puede acceder a caché
ImageKit aun tras una baja GCS. No se almacenan ni registran firmas o URLs de acceso.

Los nombres, dimensiones, primer fotograma, vigencias y permisos se verifican en
el despliegue manual. Detalles y configuración:
[implementación](../detailed/THUMBNAILS_DESIGN.md),
[configuración](../detailed/CONFIGURATION.md#miniaturas),
[contrato](../../contracts/AVATAR_THUMBNAIL.md).
