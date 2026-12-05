# docs

Este repositorio está destinado a la documentación del proyecto.

En `adr/` están las decisiones arquitectónicas importantes (numeradas `ADR-00X`). Para generar una nueva, usar la plantilla `adr/TEMPLATE-ADR.md` para mantener un formato uniforme.

Y en `docs/` la documentación general más especializada.

Este repositorio guarda las decisiones transversales. La documentación propia de cada servicio (arquitectura, contratos OpenAPI/AsyncAPI, migraciones y configuración) vive en el repositorio de ese servicio.

Estado del despliegue (GCP como respaldo y migración a Azure y Vercel): [ADR-011](adr/ADR-011_Migracion_Azure_y_Vercel.md). 