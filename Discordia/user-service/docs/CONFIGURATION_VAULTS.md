# Configuración del avatar mediante vaults

El flujo de avatar obtiene sus valores de configuración desde interfaces separadas de contrato, configuración y secretos.
Los proveedores de configuración y credenciales están en `configuration/secrets`. Se inyectan por constructor; los adaptadores ya no necesitan
recibir cada valor mediante `@Value`.

| Interfaz | Valores que agrupa |
|---|---|
| `AvatarContractVault` | Tipos y campos de mensajes, protocolos, headers, límites y nombres acordados por defecto. Catálogo en `domain/contract`, sin Spring. |
| `AvatarConfigVault` | Buckets e identidad del firmante local, topología configurada, plazos, fallback y capacidad de publicación. |
| `AvatarSecretVault` | Credenciales Google como `GoogleCredentials`, obtenidas mediante ADC; nunca cadenas con secretos. |
| `RabbitSecretVault` | Exchange del outbox compartido e intervalo de publicación. |

`EnvironmentAvatarConfigVault`, `EnvironmentAvatarSecretVault` y `EnvironmentRabbitSecretVault` implementan esas
interfaces. Spring carga las propiedades al arrancar y construye los vaults.
No se agregaron llamadas a Secret Manager ni se implementó rotación dinámica.
Las credenciales de Google siguen resolviéndose mediante ADC y la conexión AMQP
sigue usando `spring.rabbitmq.addresses`, configurada por `RABBITMQ_URL`.

## Defaults y overrides

Los defaults están en las implementaciones de los vaults, no en handlers,
adaptadores ni anotaciones de listeners o jobs. Los valores opcionales vacíos del
YAML indican que se debe usar ese default. Se conservan los nombres anteriores de
variables de entorno y las propiedades `avatar.*`, `gcs.*` y `outbox.*`.

| Valor | Default |
|---|---|
| Exchange de resultados | `avatar.events` |
| Exchange de limpieza | `avatar.commands` |
| Exchange de fallos | `avatar.dlx` |
| Cola de validación | `users.avatar.validation.v1` |
| Routing key de resultados | `avatar.validated.v1` |
| Routing key de limpieza | `avatar.delete.v3` |
| Cola de confirmación de baja (`AVATAR_DELETION_QUEUE`) | `users.avatar.deletion.v2` |
| Routing key de confirmación (`AVATAR_DELETION_ROUTING_KEY`) | `avatar.deleted.v2` |
| Espera entre ciclos de baja (`AVATAR_DELETION_RETRY_INTERVAL`) | `PT24H` |
| Revisión de bajas pendientes (`AVATAR_DELETION_POLL_MS`) | `60000` |
| Reintento de bajas habilitado (`AVATAR_DELETION_RETRY_ENABLED`) | `true` |
| Cola de miniaturas (`AVATAR_THUMBNAIL_QUEUE`) | `users.avatar.thumbnail.v1` |
| Routing key de miniaturas (`AVATAR_THUMBNAIL_ROUTING_KEY`) | `avatar.thumbnail.completed.v1` |
| Miniaturas habilitadas (`AVATAR_THUMBNAIL_ENABLED`) | `false` |
| Espera de confirmación | 24 horas adicionales al vencimiento de la URL |
| Intervalo de expiración | 60.000 ms |
| Listener y expiración habilitados | `true` |
| Exchange compartido del outbox | `notifications.commands` |
| Intervalo de publicación del outbox | 1.000 ms |
| Color general de fallback (`AVATAR_DEFAULT_FALLBACK_COLOR`) | `#5865F2` |

`AVATAR_CLEANUP_ROUTING_KEY` controla lo que se publica hacia BIS (`avatar.delete.v3`).
`AVATAR_DELETION_ROUTING_KEY` controla las confirmaciones que se reciben (`avatar.deleted.v2`);
no son intercambiables. Los valores configurados en el entorno prevalecen sobre los defaults.
Los mensajes ya guardados en `avatar_outbox` conservan su exchange y routing key:
cambiar variables no corrige esos registros ni mueve mensajes entre colas del broker.

Los buckets y la identidad firmante pertenecen únicamente al firmante local y
siguen siendo obligatorios mientras ese firmante esté habilitado. El dominio no
usa `pendingBucket` ni `validatedBucket` para validar eventos: conserva las
referencias persistidas y, en la firma delegada, FS es la autoridad del bucket.
`avatar.signing.mode=files-service` desactiva el firmante local y valida al
arrancar la URI, la audiencia, la federación Azure → GCP y la cuenta destino.
En ese modo las variables `GCS_*` no se usan. `RABBITMQ_URL` también sigue siendo
obligatoria en producción. No hay credenciales predeterminadas nuevas.
Los nombres de recursos y los intervalos no son secretos; se agrupan junto al
resto de configuración para facilitar su consumo sin cambiar la fuente de valores.

`AVATAR_LISTENER_ENABLED=false` evita iniciar el consumidor. Se puede usar
`AVATAR_EXPIRATION_ENABLED=false` para desactivar el trabajo de expiración: el job
permanece registrado, pero retorna sin consultar ni modificar la base.
Los intervalos y el plazo de confirmación deben ser positivos.

`AVATAR_DELETION_RETRY_ENABLED=false` desactiva la revisión de bajas, sin borrar
sus registros ni desactivar el outbox. `AVATAR_LISTENER_ENABLED=false` desactiva
los consumidores de avatar (validación, confirmación de baja y miniaturas). En
tests están desactivados listeners y jobs; los casos de prueba los invocan
explícitamente.

`AVATAR_THUMBNAIL_ENABLED=false` es el valor predeterminado, en línea con el opt-in
de BIS. Deshabilitada, users-service no inicia el consumidor de miniaturas ni firma
miniaturas existentes; el endpoint `/avatar/thumbnail` sigue disponible y responde
con `uploadId`, `crop` y `fallbackColor`, sin campos de imagen. Habilitarla requiere
`AVATAR_THUMBNAIL_ENABLED=true` y reiniciar el servicio. No hay backfill de avatares
ya aprobados.
La revisión por minuto no envía una solicitud nueva cada minuto: verifica si
transcurrió la espera de 24 horas. La publicación del outbox mantiene su intervalo
propio de un segundo y reservas recuperables, separado del publicador compartido.

## Cómo se consume

El adaptador de limpieza utiliza `@RequiredArgsConstructor` y un campo final
`AvatarConfigVault`. Al registrar un pedido, obtiene de allí el exchange y routing
key. La configuración AMQP declara la topología con ese mismo vault; el listener
consulta su cola mediante una expresión de Spring sobre el bean.

El publisher compartido utiliza `RabbitSecretVault`: conserva el exchange explícito
de cada evento y usa el exchange configurado como destino de los eventos anteriores
que no tienen uno propio. La declaración de ese exchange usa el mismo proveedor.
No se cambiaron los contratos de recupero de contraseña ni revocación de sesiones.

El dominio y los handlers de aplicación no dependen de estos vaults. Por ejemplo,
`AvatarWorkflowConfiguration` construye `AvatarUploadPolicy` con el plazo de
confirmación recibido del vault, conservando un contrato independiente de Spring.
Los buckets solo se inyectan en el firmante local.

## Publicador durable de avatares

Los valores configurables y sus variables `AVATAR_OUTBOX_*` están en
`application.yml`. Por defecto: revisión cada segundo, concurrencia 2, reserva
2 minutos, confirmación AMQP 5 segundos y backoff de 10 segundos hasta 5 minutos.
Tras cinco fallos se registra una alerta y se sigue reintentando; no se abandona
la publicación. `AVATAR_OUTBOX_ENABLED=false` detiene solamente este publicador.
El plazo de firma y su margen se configuran con `AVATAR_SIGNED_URL_TTL_SECONDS`
y `AVATAR_DELETION_SAFETY_SECONDS`; conservar el mismo significado al sobrescribirlos.

## Alcance

Se migró la configuración de avatar y la mínima parte compartida de Rabbit/outbox
que necesita ese flujo. Los `@Value` de autenticación, identidad federada y recupero
pertenecen a otras historias y no se refactorizaron. Los proveedores actuales no
generan un `toString` que exponga su contenido.
