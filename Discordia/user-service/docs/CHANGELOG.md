# Cambios del flujo de avatares

## 2026-11-25

- Se integró `origin/chore/deploy-azure` en la rama de avatares, incluyendo bloqueos y PIN/2FA.
- Se agregó el modo local de avatares para desarrollo: URLs propias, almacenamiento en disco, validación simulada y miniatura generada sin GCS, FS ni BIS.
- Verificación: suite completa sin fallos y `spotless:check`.

## 2026-11-20

- La validación de resultados de avatar deja de comparar el bucket de destino con
  `GCS_VALIDATED_BUCKET`; FS es la autoridad del bucket y US conserva la referencia
  recibida. `AvatarUploadPolicy` conserva solo el plazo de confirmación.
- Los buckets y la cuenta firmante quedan documentados como configuración exclusiva
  del firmante local. Se agregó el DER de la firma delegada en
  [plans/AVATAR_SIGNING_ERD.md](plans/AVATAR_SIGNING_ERD.md).
- Se implementó el modo `files-service`: cliente HTTP interno, adaptador remoto de
  `SignedUrlProvider`, federación Azure → GCP, caché de ID tokens y reintento acotado.
  El valor por defecto sigue siendo `local`.
- Verificación: suite completa sin fallos y `spotless:check`.

## 2026-10-16

- Integrado main en feat/JIRA-217-perfiles antes de recuperar la implementación local.
- Resueltos conflictos conservando value objects, selección mediante servicio de modelo,
  registro de bajas en aplicación, mantenimiento por use case y el reloj único.
- Conservados baja por upload_id, vencimiento definitivo y outbox durable; no se restauran
  las reglas históricas de OWNER_INACTIVE ni la dependencia de generaciones conocidas.
- El ADR de contratos y recuperación usa el número 0008; 0007 conserva arquitectura de perfiles.
- Verificación completa: 475 pruebas sin fallos ni omisiones, Spotless y cobertura 90,93 %.

## 2026-10-15

- Baja v3 y confirmación v2 por upload_id, sin referencias físicas en los mensajes.
- Vencimiento definitivo al plazo existente, sin gracia adicional ni restauración tardía.
- Baja lógica neutral respecto de imágenes y validaciones.
- Outbox propio con reservas, backoff y migración que conserva los eventos compartidos.
- Separación de contratos, configuración no sensible y acceso a credenciales.
- Guía de flujos, errores, recuperación y corte coordinado en AVATAR_OPERATIONS.md.
- Verificación: 454 pruebas, Spotless y cobertura 90,54 %; PostgreSQL y LavinMQ descartables.
- Hallazgos preexistentes de dependencias documentados en [AVATAR_VERIFICATION.md](AVATAR_VERIFICATION.md), sin modificar versiones ni suprimir avisos.
