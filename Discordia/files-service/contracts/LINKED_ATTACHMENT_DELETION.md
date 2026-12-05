# Baja física de adjuntos vinculados

Messaging guarda en una transacción el borrado del mensaje y una fila de outbox
cuando el mensaje tiene adjunto. El estado de la fila conserva por separado el
confirm del broker y el resultado de FS. Se usan mensajes JSON persistentes y
confirmados en el exchange directo durable `message.attachment-deletion.v1`.

## Secuencia distribuida

```mermaid
sequenceDiagram
    autonumber
    actor Cliente
    participant MS as Messaging Service
    participant SS as Servers Service
    participant NeonMS as Neon · base de Messaging
    participant Lavin as LavinMQ · exchange direct
    participant FS
    participant NeonBIS as Neon · base de FS
    participant GCS as Google Cloud Storage

    Cliente->>MS: Solicita borrar un mensaje con adjunto
    alt Mensaje de canal
        MS->>NeonMS: Carga el mensaje y su vínculo
        MS->>SS: Resuelve acceso al canal según la política de autorización
        SS-->>MS: Permisos de canal
    else Mensaje directo
        MS->>NeonMS: Verifica mensaje, autor y conversación
    end
    MS->>NeonMS: Guarda el borrado lógico y el outbox en un commit
    par Respuesta del borrado lógico
        MS-->>Cliente: Confirma borrado lógico
    and Despacho de la baja física
        MS->>Lavin: Publica de inmediato el comando con deletion_id
        Lavin-->>MS: Confirm de publicación
        MS->>NeonMS: Registra el confirm del broker
    end
    Lavin->>FS: Entrega el comando

    alt Trabajo físico pendiente
        FS->>NeonBIS: Admite la baja y cierra la reserva en un commit
        Note over FS: Despierta el despachador local tras el commit
        FS-->>Lavin: ACK del comando
        FS->>Lavin: Despacha la señal interna de ejecución
        Lavin->>FS: Entrega la señal
        FS->>NeonBIS: Reclama la tarea por token y reserva
        FS->>GCS: Observa la clave reservada
        opt Versión viva sin marcador
            FS->>NeonBIS: Guarda la generación observada bajo el token
        end
        opt Todavía falta instalar el marcador
            FS->>GCS: Instala el marcador con precondición
        end
        opt Hay una generación que borrar
            FS->>GCS: Borra la generación exacta y verifica el marcador
            GCS-->>FS: Efecto confirmado o generación ausente
        end
        FS->>NeonBIS: Guarda el desenlace durable
        FS->>Lavin: Publica el resultado con el mismo deletion_id
        FS-->>Lavin: ACK de la señal interna
    else Resultado terminal al admitir el comando
        FS->>NeonBIS: Guarda el rechazo o lee el desenlace previo
        FS->>Lavin: Publica o reemite el resultado con el mismo deletion_id
        FS-->>Lavin: ACK del comando
    end

    Lavin->>MS: Entrega COMPLETED o FAILED
    MS->>NeonMS: Guarda el resultado si sigue pendiente
    MS-->>Lavin: ACK después del commit

    opt Hay una baja elegible en el barrido de Messaging
        MS->>NeonMS: Reclama ventana y busca bajas elegibles
        NeonMS-->>MS: Devuelve las bajas pendientes
        Note over MS: El proceso semanal emite un WARN por cada baja relevada
        MS->>Lavin: Republica el comando con el mismo deletion_id
    end
```

En canales, si la autorización de Messaging se obtiene de su caché, se omite
la consulta a Servers Service. El diagrama separa las bases de los dos
servicios por responsabilidad.

Una vez confirmado el borrado lógico, la consulta autenticada de FS a Messaging
deniega nuevas autorizaciones de descarga. Ver el [contrato de descarga](MESSAGE_ATTACHMENT_DOWNLOAD.md#borrado-del-mensaje).

| Dirección | Routing key | Cuerpo |
| --- | --- | --- |
| Messaging → FS | `message.attachment.deletion.requested.v1` | `deletion_id`, `upload_id`, `message_id`, `actor_id`, `scope_type` (`channel` o `dm`), `scope_id` |
| FS → Messaging | `message.attachment.deletion.result.v1` | `deletion_id`, `upload_id`, `result` (`COMPLETED` o `FAILED`) |

Cada `*_id` es UUID, salvo `actor_id`, que es el username canónico del autor.
La identidad AMQP es `deletion_id`. Los reenvíos conservan el ID y el cuerpo.
FS administra su cola durable `bis.message.attachment-deletion.requested.v1`.
Messaging administra la cola de resultados. Los permisos del broker reservan
la publicación del comando a Messaging y la del resultado a FS.

FS compara autor y destino con su reserva para admitir la baja. Si coinciden,
registra el comando y cierra la reserva antes del ACK. Usa el mismo
[marcador y registro por generación](MESSAGE_ATTACHMENT_CLEANUP.md#marcador-y-baja-por-generación)
que la limpieza de intentos abandonados.

`COMPLETED` acredita un marcador vivo y la resolución de las generaciones
conocidas al cerrar la tarea. La política de retención de GCS determina cuándo
se libera el espacio. `FAILED` conserva una obligación sin resolución física, por ejemplo
por reserva incompatible o por agotamiento técnico. FS conserva el resultado
antes de publicarlo. Si recibe de nuevo el mismo comando terminal, reenvía el
resultado. Messaging confirma el mensaje de resultado después de guardarlo.

Messaging intenta publicar el comando inmediatamente después del commit. Con
el replay habilitado en Messaging, un barrido de 12 horas reenvía comandos con
publicación confirmada y sin resultado de FS. El barrido semanal recupera las
bajas sin confirmación de publicación. Con replay deshabilitado, el barrido
semanal recupera todas las bajas sin resultado. Ambos reenvían el mismo
`deletion_id`. FS despierta una baja pendiente o reemite su resultado durable
si ya terminó. Un resultado terminal deja de ser elegible en Messaging.
Por cada baja reclamada, Messaging emite `WARN` con el evento
`attachment_deletion_weekly_pending`, `deletion_id`, `upload_id`, `message_id`
y `publication_confirmed`. Emite el aviso al relevar la baja, antes de intentar
republicar el lote.
