# FS — Files Service

FS gestiona archivos en Google Cloud Storage (GCS). Usa PostgreSQL para conservar
trabajo y resultados durables, Pub/Sub pull para recibir notificaciones de carga
y LavinMQ para el despacho interno y la integración asincrónica.

- **Imágenes.** Valida y promueve avatares, emojis e íconos de servidor, genera miniaturas
  WebP para avatares e íconos y elimina las versiones autorizadas de cada carga. La validación admite
  PNG, JPEG y WebP de 1 a 5.000.000 bytes. Comprueba firma, estructura y cabeceras,
  con límites configurables de dimensiones y píxeles. El antivirus queda fuera
  del alcance actual.
- **Adjuntos de mensajes.** Reserva y firma cargas, confirma la primera generación
  válida, autoriza descargas y procesa la limpieza de reservas abandonadas y la
  baja física de adjuntos vinculados. Las integraciones pendientes de verificar
  están en el [plan de adjuntos](docs/plans/MESSAGE_FILE_UPLOAD_PLAN.md).
- **Despacho.** Cada flujo migrado se habilita por separado. Al apagar su flag,
  el trabajo admitido conserva su estado y queda pendiente. Ver el
  [ADR 0009](docs/adr/0009-async-work-dispatch.md) y la
  [configuración](docs/detailed/CONFIGURATION.md).

FS es el nombre del servicio. Los identificadores operativos actuales conservan
el nombre anterior, por ejemplo `com.discordia.bis`, `BIS_*` y los canales `bis.*`.

## Documentación

- [Arquitectura](ARCHITECTURE.md) y [flujos de archivos](docs/detailed/OPERATION_COORDINATION.md).
- [Contratos y AsyncAPI](contracts/README.md), [configuración](docs/detailed/CONFIGURATION.md)
  y [despliegue](docs/detailed/CLOUD_RUN_DEPLOYMENT.md).
- [Índice técnico](docs/detailed/README.md), [guías de desarrollo](docs/detailed/DEVELOPMENT_GUIDELINES.md)
  y [guía documental](docs/DOCUMENTATION_GUIDELINES.md).
- [Plan de despacho por eventos](docs/plans/ASYNC_WORK_DISPATCH_MIGRATION.md)
  e [historial y versión documental](docs/CHANGELOG.md).
- [Plan de fencing, confirmación y replay de adjuntos](docs/plans/MESSAGE_ATTACHMENT_FENCING_AND_REPLAY_PLAN.md).

## Trabajo local

Usar Java 21, el Maven Wrapper y Docker para las pruebas con PostgreSQL.
En Windows nativo, usar `mvnw.cmd`.

```bash
./mvnw verify spotless:check
./mvnw -Dbis.test.lavinmq=true verify
```

La primera ejecución comprueba la cobertura mínima del 70 %; la segunda activa
también las pruebas con LavinMQ aislado. La suite de adjuntos arranca FS con
PostgreSQL y LavinMQ descartables. Simula Messaging, Servers Service, Pub/Sub
y GCS localmente. El despliegue requiere pruebas con las identidades y recursos
reales. Flyway y los clientes cloud vienen deshabilitados.
El usuario configura los secretos y administra las migraciones de bases existentes.

`make up` inicia Compose con PostgreSQL. `make run` requiere la base configurada.
`make down` y `make clean` eliminan volúmenes.
