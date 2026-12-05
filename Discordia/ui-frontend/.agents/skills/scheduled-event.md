---
name: scheduled-event
description: Agregar una tarea periódica local al runtime autenticado de Discordia, elegir el scheduler global o por recurso y reiniciar el timer después de una confirmación.
---

# Agregar una tarea periódica local

Usar esta guía para trabajo periódico de la sesión autenticada. Para incorporar el disparador WebSocket, leer [websocket-event.md](websocket-event.md).

Si el efecto es actualizar un estado que debe converger aunque falte un aviso, combinar dos entradas. El comando WebSocket reduce la latencia y el comando local consulta la fuente vigente al vencer el plazo. Ambos comparten clave, política y operación si resuelven la misma necesidad. Mantener el fallback activo mientras haya interés en el recurso, aun sin una suscripción confirmada. Esta técnica recupera el estado consultable. Para un efecto que exige procesar cada transición, hace falta un contrato con recuperación de historial o entrega confirmada.

## 1. Elegir el reloj correcto

| Necesidad | Implementación vigente | Qué se reinicia |
| --- | --- | --- |
| Una comprobación de toda la sesión | `PeriodicEventDispatcher` en `apps/client/src/shared/realtime/application/PeriodicEventDispatcher.ts`. Hoy reintenta la suscripción al servidor sin confirmar. | `reset()` vuelve a contar un período completo desde la llamada. |
| Un plazo distinto por recurso | `ThumbnailReconciliation` en `apps/client/src/features/profile/model/ThumbnailReconciliation.ts`. Hoy reconcilia una TN por username relevante. | Cambiar el `dueAt` de ese recurso y programar el próximo vencimiento del conjunto. |

Ambos usan `systemRealtimeScheduler`, en `apps/client/src/shared/realtime/data/systemRealtimeScheduler.ts`. `now()` devuelve milisegundos y `schedule(callback, delayMs)` programa un timeout asíncrono y devuelve su función de cancelación. Inyectar este puerto y usar reloj controlado en tests. El período predeterminado de ambos controladores es 300.000 ms. Al configurar otro, exigir un número finito de al menos 1.000 ms. El tiempo restante hasta un vencimiento puede ser menor de un segundo.

## 2. Registrar la entrada y reutilizar la operación

1. En el modelo de la feature, definir el tipo local y un schema Zod para el payload mínimo. Registrar un `FrameHandlerRegistration<Context>` con `origin: 'timer'`. Un handler de red para el mismo recurso se registra por separado con `origin: 'socket'`. El origen lo asigna el pipeline, fuera del payload. Un frame de red con el tipo del timer queda sin handler.
2. El handler valida y devuelve un `RealtimeCommand<Context>` o `null`. Usar una clave estable por recurso y la misma política para sus disparadores. Elegir `coalesce` si alcanza con consultar el estado vigente una vez ante intenciones repetidas. Pasar al comando los datos que conoce el timer, normalmente un identificador. Reutilizar el puerto de consulta aunque el frame de red contenga campos adicionales.
3. Agregar el registro en `AuthenticatedProfileProvider.createPipeline` de `apps/client/src/app/_layout.tsx`. Inyectar el puerto en el contexto del ejecutor. La vista consume el store canónico. Pasar `session.signal` al I/O cancelable y usar `session.commit(write)` para publicar sincrónicamente si sigue activa. Devolver `success` tras confirmar el trabajo que cuenta como refresco, `failed` si falla y `cancelled` si terminó la sesión. El ejecutor publica `{key, status}` y convierte excepciones en `failed`.
4. Despachar con `commands.dispatch({origin: 'timer', payload})`. El callback del reloj encola y retorna. El booleano indica admisión y `results$` informa el resultado. Para una comprobación síncrona de control de transporte, consultar el patrón de `serverInterest.retry()` en `RealtimeProvider.startPeriodicWork`.

## 3. Implementar el reset

### Tarea con un único plazo

Crear el dispatcher una vez por sesión. En `RealtimeProvider.tsx`, `SessionResource.mount` posee el runtime. `startPeriodicWork` ya conecta visibilidad web con `visibilitychange` y native con `AppState`. Agregar ahí la tarea de sesión o integrar otro controlador con el mismo ciclo de vida.

```ts
const timer = new PeriodicEventDispatcher(scheduler, () => {
  commands.dispatch({origin: 'timer', payload: {type: 'mi-revision'}});
}, 300_000);

// Suscribirse al resultado antes de arrancar.
const subscription = commands.results$.subscribe(({key, status}) => {
  if (key === 'mi-revision' && status === 'success') timer.reset();
});
// En primer plano: timer.start(). En segundo plano: timer.stop().
// Al desmontar: subscription.unsubscribe() y timer.stop().
```

Este ejemplo supone que el handler produce la clave `mi-revision`. `start()` es idempotente y el primer tick espera el período completo. `reset()` cancela el timeout anterior y cuenta desde ahora mientras está activo. Si está detenido, `reset()` no lo arranca. `stop()` cancela el timeout. El dispatcher programa el siguiente tick al volver de su callback síncrono. Para trabajo asíncrono, observar `results$` y conservar una marca de pendiente si corresponde. Si se necesita ejecutar algo inmediatamente al reanudar, el controlador debe despacharlo explícitamente y reprogramar su reloj.

### Plazo por usuario o recurso

Para otra tarea con vencimientos independientes, seguir `ThumbnailReconciliation`.
Crear el controlador en `SessionResource.mount` de `RealtimeProvider.tsx`, después
de crear el pipeline. Conectar `results$` y `connectionState$` en el constructor,
antes del primer despacho. Pasar visibilidad desde `startPeriodicWork`. Exponer a
las vistas un puerto de retención si deben declarar recursos activos. En el cleanup,
detener el trabajo periódico y disponer el controlador antes de disponer el pipeline.
El segundo plano cancela futuros ticks. Un trabajo ya en vuelo puede terminar.

Cada vista debe retener el recurso solo mientras lo usa. Las referencias al mismo ID comparten plazo. Liberar la última elimina su interés. El primer plazo se calcula como `now() + periodMs`.

Al vencer, marcar `pending` antes de despachar. Si se admite, esperar el resultado. Si se rechaza, limpiar `pending` y fijar un próximo intento para evitar un bucle inmediato. El resultado se correlaciona por clave, no por origen ni por frame. Contar los éxitos de ambos orígenes si ambos confirman el mismo refresco. El reset real sigue esta secuencia:

1. Encontrar el recurso activo por `key` en `results$`.
2. Con `success`, limpiar `pending` y fijar `dueAt = scheduler.now() + periodMs`. Un frame recibido o un `dispatch() === true` todavía no representan éxito.
3. Si falla una reconciliación pendiente, limpiar `pending` y fijar el próximo intento un período después, conservando el dato anterior. Un fallo de un aviso sin reconciliación pendiente no posterga el vencimiento. El mecanismo es silencioso.
4. Cancelar el timeout anterior y programar uno solo para el mínimo `dueAt` entre recursos activos sin trabajo pendiente. Calcular el delay como `Math.max(0, dueAt - scheduler.now())`. El éxito de A deja intacto el plazo de B. Mantener un reloj separado para el reintento de audiencia.

En segundo plano, conservar los vencimientos y cancelar el timeout. Al volver, encolar los vencidos una vez. Si el flujo requiere reconciliar tras una desconexión, seguir el patrón de `ThumbnailReconciliation`. El controlador observa `connectionState$` y distingue el primer `ready` de una generación posterior. La reconexión solicita una pasada de los recursos activos, omite los pendientes y, si la app está oculta, difiere la pasada al próximo primer plano. Al cerrar sesión, detener timers, liberar referencias, desuscribirse y disponer el pipeline para abortar su señal.

## 4. Verificar el comportamiento

- Usar fake timers como en `apps/client/src/shared/realtime/__tests__/PeriodicEventDispatcher.test.ts` y `ThumbnailReconciliation.test.ts`. Probar que el reset cancela el tick anterior, que A no posterga B, que varias referencias a A dan una sola reconciliación, que liberar la última evita futuros ticks, que un fallo espera otro plazo y que reconectar o reanudar no reproduce ticks perdidos.
- Probar una operación en vuelo al cerrar sesión y una entrada local falsificada desde WebSocket. Verificar que el timer se detiene y el resultado tardío queda fuera de la sesión nueva.
- Para probar el fallback, cambiar la respuesta HTTP sin enviar un aviso, avanzar el reloj y verificar consulta, caché y actualización de una vista montada. El test de referencia está en `apps/client/src/features/profile/__tests__/HttpPublicProfileRepository.test.tsx`. Correr tipos, lint y las suites afectadas.


## Referencias

- [Arquitectura de reconciliación](../../docs/architecture.md#reconciliación-de-miniaturas) y [ejemplo de TN en F5](../../docs/pending/implementacion-notificaciones-tiempo-real.md#f5-reconciliación-y-periodización). En ese ejemplo, `thumbnail-reconcile` conoce solo el username y `thumbnail-refresh` recibe también el uploadId. Ambos actualizan la TN vigente con clave `thumbnail:<username>`. La retención de recursos se conecta mediante `useThumbnailInterest`.
