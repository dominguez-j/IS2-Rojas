# Respaldo del despacho asíncrono

El respaldo recupera tareas que perdieron su señal o quedaron elegibles sin
avanzar. Al arrancar y cada 12 horas, un scheduler por réplica organiza los
turnos de los grupos habilitados. Los grupos son flujos de trabajo, como
validación, miniaturas, bajas de avatares, bajas de emojis, señales de
reconciliación y outbox. La búsqueda de obligaciones de baja sin tarea tiene
su propio turno, distinto del que recupera señales de reconciliación existentes.
El barrido de miniaturas faltantes tiene programación y ejecutor propios.

## Avisos poscommit

Al insertar una tarea, `TaskAdmissionEventFactory` construye el aviso local
para el tipo de trabajo. En una baja, usa la familia persistida para elegir
el grupo de avatares o emojis. Outbox conserva su aviso local de publicación.

El adaptador publica el aviso con `ApplicationEventPublisher` dentro de la
transacción JPA. `PlatformTransactionManager` vincula esa transacción al hilo
y Spring entrega el aviso a `@TransactionalEventListener` después del commit.
Un rollback descarta ese despacho. El publicador transaccional reactivo sirve
para transportar el contexto cuando la transacción usa Reactor.

## Cola local, ventanas y tandas

La **cola de turnos vive en RAM** en cada réplica. Lleva el grupo y el estado
de avance del barrido. Las colas de LavinMQ transportan señales de ejecución
por ID de tarea. PostgreSQL guarda las tareas durables y una fila de control
por grupo en `worker_dispatch_recovery`.

Al tomar su primer turno con capacidad, el grupo intenta abrir una **ventana**
en PostgreSQL. La consulta hace las tres operaciones en una sentencia:

```sql
UPDATE worker_dispatch_recovery
SET next_scan_at = statement_timestamp() + interval '12 hours'
WHERE kind = :kind
  AND next_scan_at <= statement_timestamp()
RETURNING statement_timestamp();
```

El `WHERE` exige que ya se pueda abrir otra ventana. El `UPDATE` guarda la próxima
fecha permitida y `RETURNING` devuelve la **hora de corte** si se modificó la fila.
Si dos réplicas compiten por el mismo grupo, PostgreSQL serializa los cambios
sobre esa fila. Después del commit de la primera, la condición de la segunda
encuentra la fecha en el futuro. Grupos distintos pueden quedar a cargo de
réplicas distintas. `FOR UPDATE SKIP LOCKED` se usa al reclamar filas de tareas
y al seleccionar obligaciones de baja sin tarea.

El corte fija la referencia temporal del trabajo de esa ventana, por ejemplo
excluye tareas creadas después del corte. `next_scan_at` limita la frecuencia
del respaldo entre réplicas y arranques. Se calcula desde la apertura efectiva.
Al llegar esa fecha, el siguiente intento del scheduler puede abrir otra ventana.

Una **tanda** es el trabajo de un turno. El grupo de señales lee hasta 100 IDs
en orden y conserva el último como cursor local. El outbox reclama una
publicación por turno. El respaldo de bajas sin tarea admite hasta 100
reconciliaciones por turno. Si hay que seguir buscando, el grupo vuelve al
final de la cola con el mismo corte. Si la consulta se agota, deja de tomar
turnos hasta el siguiente ciclo. Por ejemplo, con validación y miniaturas
pendientes, el orden puede ser validación → miniaturas → validación.

Si la réplica cae, pierde la cola y el cursor locales. El control de la ventana
y las tareas sobreviven en PostgreSQL. Si la ventana ya había sido reclamada,
otra réplica puede recuperar lo pendiente al abrir una ventana posterior.
Las señales que LavinMQ conserva siguen su circuito habitual de entrega.

## Capacidad y ejecutores

Un permiso del semáforo representa capacidad para un trabajo local. El
ejecutor devuelve el permiso cuando termina la función, también ante un fallo.
Antes de acceder a PostgreSQL, el scheduler intenta reservar capacidad. Si el
grupo está saturado, cede su turno. Si todos los pendientes están saturados,
vuelve a intentar en un segundo. Esta espera comprueba semáforos en RAM y
puede repetirse mientras siga ocupada la capacidad. El barrido periódico que
abre ventanas sigue corriendo cada 12 horas.

| Trabajo del respaldo | Ejecutor actual |
|---|---|
| Señales de validación y miniaturas, y publicaciones pendientes del outbox | Outbox. Comparte permisos con el despacho y la publicación normales. Los consumidores que validan imágenes o generan miniaturas usan sus propios ejecutores. |
| Señales de bajas y reconciliación, y búsqueda de bajas sin tarea | Bajas. Comparte permisos con los consumidores de bajas y reconciliación y con el despacho normal de sus señales. |
| Miniaturas faltantes | Ejecutor dedicado, con un permiso. |

## Evaluación de un ejecutor dedicado

Un ejecutor de virtual threads para el respaldo aislaría los permisos de sus
lecturas de PostgreSQL y publicaciones en LavinMQ. Los despachos poscommit y
los consumidores seguirían usando sus ejecutores habituales. La publicación
de outbox recuperada puede ejecutarse en el pool de respaldo para mantener ese
aislamiento, conservando el reclamo por token y los confirms de publicación.

Con el scheduler actual, cada réplica ejecuta **una tanda del respaldo a la
vez**. Un permiso en un ejecutor dedicado cubriría ese comportamiento.
Aumentar el número de permisos solo daría paralelismo entre tandas si el
scheduler también habilitara varias en vuelo. Una tanda que tarda en esperar
confirms puede demorar a los demás grupos aunque tenga un ejecutor propio.

Aumentar los permisos de los ejecutores compartidos deja más margen para
ambos tipos de trabajo, con competencia por esos mismos permisos durante un
pico. Dedicar un permiso al respaldo evita esa competencia local con poco
paralelismo adicional. En ambos casos, el pool de conexiones PostgreSQL y el
broker siguen siendo recursos compartidos. Conviene medir la latencia de
publicación normal y la duración del barrido con backlog antes de aumentar
su concurrencia. La separación de ejecutores está evaluada y queda pendiente
de decisión.

[Programación y capacidad](PERIODIC_SCHEDULING.md) ·
[Configuración](CONFIGURATION.md) · [Fase 7](../plans/ASYNC_WORK_DISPATCH_MIGRATION.md)
