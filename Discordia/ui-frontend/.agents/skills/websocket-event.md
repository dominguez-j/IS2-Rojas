---
name: websocket-event
description: Implementar en Discordia frontend el consumo de un frame WebSocket como comando y reutilizar la suscripción de audiencia de la sesión.
---

# Procesar un aviso WebSocket en el frontend

Antes de implementar, confirmar el `type`, el schema público, el identificador del recurso, la audiencia y el efecto local. Si el aviso invalida un dato, identificar el puerto que consulta su estado vigente. Los avisos pueden faltar, repetirse o llegar tarde. Para recuperar cambios importantes de estado, combinar el comando WebSocket con un comando periódico según [scheduled-event.md](scheduled-event.md).

## 1. Reutilizar la fuente reactiva de sesión

`RealtimeProvider` crea y dispone el runtime autenticado. `ReactiveMessagingSocket` envuelve el mismo `MessagingSocket` que expone `useMessagingSocket()` al chat. Usa el endpoint `Endpoints.messaging.websocket` del gateway (`/api/v1/ws`), con el token de sesión, y espera `ready`. La fuente expone frames sin replay y un estado que conserva el último valor, con generación de conexión. Los callbacks del transporte reemplazado quedan invalidados. La carga inicial sigue en el repositorio de la feature.

Usar el pipeline compartido para avisos de negocio. Reservar el cliente de transporte para el protocolo de conexión, suscripciones y acciones del chat. Evitar otro socket, listeners de frames en Views, cambios al procesamiento de acks y una copia del estado de conexión por pantalla. Los nonces del chat y los identificadores de suscripción correlacionan respuestas. Los avisos de negocio pueden repetirse en una misma conexión.

## 2. Elegir la audiencia y reutilizar su alta

| Audiencia del frame | Qué hace el cliente |
| --- | --- |
| Usuario autenticado | Usar la sesión conectada. La entrega al usuario no requiere abrir un DM ni enviar un alta adicional. |
| Servidor visible | Usar `ServerInterestController`. Home ya comunica el servidor seleccionado con `select(id)` y retira el interés con `select(null)` al ir a Inicio o DMs. Un nuevo handler para el servidor visible aprovecha ese interés existente. |
| Canal | Confirmar si el contrato entrega al canal abierto, a observadores de actividad o a ambos. El canal abierto usa `MessagingSocket.subscribe(channelId, handler, afterSeq?)` en el flujo de chat. Cada alta local devuelve su propia baja. El primer oyente abre la suscripción y el último la retira. En reconexión se conserva el mayor cursor para recuperar mensajes de chat. Para observación de canales, revisar `onActivity` y `refreshWatchedChannels()` (`watch.refresh`). Son mecanismos de interés del transporte. El frame nuevo se procesa en el pipeline. |

### Contrato para observar un servidor

Hay un servidor observado por conexión. El cliente solicita el reemplazo y espera la confirmación del mismo par de identificadores.

```jsonl
{"type":"server.watch.set","serverId":"29b08615-b762-441d-8dca-980bb650ca7b","requestId":"ce030bdc-1699-4056-927f-2ea74d8e0cbb"}
{"type":"server.watch.set.ack","serverId":"29b08615-b762-441d-8dca-980bb650ca7b","requestId":"ce030bdc-1699-4056-927f-2ea74d8e0cbb"}
```

- `serverId` es UUID o `null` para retirar el interés. El ack devuelve el valor solicitado. Un rechazo correlacionable llega como `{"type":"error","requestId":"<uuid>","code":"…","detail":"…","nonce":null}`.
- El controlador distingue el servidor deseado del confirmado. Envía con `MessagingSocket.sendServerWatch` al estar listo y genera un UUID por intento. Ignora acks y errores de intentos reemplazados, incluso si se volvió a seleccionar el mismo servidor. Un rechazo o timeout de 10 s deja la selección sin confirmar. El interés anterior puede haberse retirado al solicitar el cambio.
- Tras cada reconexión, `ready` permite restablecer el último interés deseado. La selección explícita fallida puede mostrar un toast. El reintento en primer plano de un interés sin confirmar es silencioso y tiene su propio período de cinco minutos.
- El ack confirma la observación. Pueden faltar avisos durante el cambio o la reconexión, y pueden llegar avisos del servidor previo. Si el ID del recurso es local al servidor, incluir `serverId` en el contrato, la clave y el store. Decidir si una entrega tardía puede actualizar esa caché o debe descartarse por alcance. Mantener el fallback HTTP independiente de la confirmación del watch.

## 3. Registrar el handler y ejecutar el comando

Rutas relativas a `apps/client/src/`.

1. En `features/<feature>/model/`, definir un schema Zod con `type` literal y los campos acordados. Crear un `FrameHandlerRegistration<Context>` con `origin: 'socket'`. Su `handler.createCommand(input)` valida y devuelve un comando o `null`. Mantener el handler libre de HTTP y escrituras. El transporte descarta JSON inválido y el pipeline descarta tipos y payloads inválidos en silencio.
2. En `app/_layout.tsx`, agregar el registro en `AuthenticatedProfileProvider.createPipeline`. `FrameHandlerRegistry` resuelve `(origin, type)`; `RealtimeCommandFactory` obtiene el comando y `RealtimeCommandExecutor` lo ejecuta. La fuente fija el origen `socket`. Un campo del JSON nunca habilita un handler registrado como `timer`.
3. Dar al comando una clave estable por recurso y una política consistente por clave. Usar `coalesce` cuando la intención más reciente pueda reemplazar a la pendiente, como al consultar estado vigente. Espera 250 ms de silencio y la hace elegible a más tardar un segundo desde la primera intención pendiente. Usar `fifo` si cada entrada admitida debe ejecutarse en orden por clave. El ejecutor admite cuatro claves concurrentes por defecto y una ejecución en vuelo por clave. Esa cola local no recupera avisos que faltaron en la red.
4. Inyectar un puerto de la feature en el contexto tipado del ejecutor. En `execute`, pasar `session.signal` al I/O y proteger la escritura síncrona posterior a los awaits con `session.commit`. Implementar HTTP en `features/<feature>/data/` y publicar en el store canónico que consumen las vistas. Evitar I/O en React y estado duplicado por superficie. Si el frame lleva un ID de carga, comprobar qué significa en el contrato antes de usarlo para ordenar versiones.
5. Distinguir admisión de ejecución. `dispatch` indica si se admitió el comando. `results$` publica `{key, status}` al terminar, con `success`, `failed` o `cancelled`. Si un aviso y el fallback consultan el mismo recurso, compartir clave y política. Reiniciar el plazo solo tras un resultado que confirme el refresco.

## 4. Verificar

- Usar `shared/realtime/__tests__/RealtimeCommandPipeline.test.ts` como referencia. Cubrir frame válido, tipo o payload desconocido, origen incorrecto, repetición, resultado fallido y cierre de sesión durante I/O. Verificar que el store actualice una vista ya montada.
- Si cambia el manejo de audiencia, cubrir selección rápida, ack tardío, error o timeout, retiro con `null` y reconexión. Seguir las suites de `ServerInterestController` y `MessagingSocket`.
- Consultar la [arquitectura del runtime y pipeline](../../docs/architecture.md#infraestructura-reactiva-de-realtime-f1), la [observación del servidor visible](../../docs/architecture.md#recursos-de-perfil-y-suscripción-al-servidor-visible) y el [ejemplo de TN](../../docs/pending/implementacion-notificaciones-tiempo-real.md#f3-operación-exclusiva-de-tn). La implementación de referencia es `features/profile/model/ThumbnailRefreshCommand.ts`.
