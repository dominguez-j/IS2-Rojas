# Arquitectura de FS

FS se ejecuta como servicio stateless autenticado en Cloud Run. PostgreSQL en Neon
conserva reservas, tareas, inbox y outbox. GCS guarda las generaciones de los
archivos. GCS se accede por HTTP/JSON y Pub/Sub mediante gRPC OkHttp. El POM excluye
`grpc-netty-shaded` de ambos SDK.

## Responsabilidades

- FS gestiona archivos, versiones físicas y evidencias de procesamiento. El
  servicio de perfiles decide el ciclo de vida de los avatares y el servicio de
  servidores el de los emojis y los íconos de servidor. Messaging conserva el vínculo entre mensajes y
  adjuntos. Cada servicio mantiene sus propios datos.
- La comunicación entre servicios es async-first por LavinMQ. Las excepciones de
  reserva y autorización de adjuntos se justifican en los
  [ADR 0008](docs/adr/0008-message-upload-reservation.md) y
  [0007](docs/adr/0007-message-file-download-authorization.md).
- Las notificaciones de GCS llegan por suscripciones Pub/Sub pull separadas para
  imágenes y adjuntos. Los receptores confirman tras el commit de admisión. Las
  señales internas y la publicación de resultados siguen el
  [ADR 0009](docs/adr/0009-async-work-dispatch.md).

## Organización del código

El dominio define invariantes y políticas de archivos e imágenes. Aplicación
coordina flujos, tareas y transiciones durables; los adaptadores traducen mensajes,
persisten mediante JPA y llaman a GCS y LavinMQ. Las fachadas delegan a casos de uso
agrupados por flujo y operación. Cada caso de uso expone un método público y delimita
sus transacciones mediante `TransactionManager`. Los commands escriben y las queries
leen. Consultar [convenciones](docs/detailed/IMPLEMENTATION_CONVENTIONS.md).

El scheduler usa un platform thread. Los workers de validación usan platform
threads; bajas, outbox y miniaturas usan virtual threads. Los semáforos limitan
trabajo local, mientras PostgreSQL coordina instancias con reclamos por token y
lease. Los efectos en GCS y las esperas del broker ocurren fuera de transacción.
El token protege el cierre en PostgreSQL y las precondiciones de generación
protegen las operaciones físicas. Ver [ejecución y recuperación](docs/detailed/PERIODIC_SCHEDULING.md)
y [persistencia JPA](docs/detailed/JPA_PERSISTENCE.md).

[Flujos de archivos](docs/detailed/OPERATION_COORDINATION.md) ·
[Contratos](contracts/README.md) · [Configuración y vaults](docs/detailed/VAULTS.md)
