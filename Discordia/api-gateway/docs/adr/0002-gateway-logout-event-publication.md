# ADR 0002: Publicación del evento de logout en Gateway

Estado: Aceptado.

## Contexto

Algunos servicios operan principalmente de forma asincrónica, y otros pueden llegar a necesitar el registro de cierto evento para garantizar consistencia eventual. El caso concreto que trata este ADR es el cierre de sesión de la cuenta de un usuario; los servicios no pueden acceder a la Redis del Gateway, por lo que buscamos implementar un mecanismo para realizar esta notificación.

Es importante para servicios como el de mensajería o el de notificaciones, que deberían evitar continuar sus operaciones para con usuarios que cerraron sesión.

## Decisión

GW publica el evento final `auth.session.revoked.v1` directamente al exchange
fanout existente de LavinMQ. Los servicios interesados lo reciben en sus
propias colas. El logout clásico usa una publicación best-effort. El retiro de
cuentas del selector conserva el aviso en un outbox de PostgreSQL y cuenta con
un barrido de respaldo.

1. GW invalida la sesión en Redis. En el selector registra `removing` antes de
   revocarla y guarda el aviso en la misma transacción que elimina el vínculo.
2. GW intenta publicar directamente en LavinMQ. En el selector el intento
   empieza después del commit del aviso. GW espera la confirmación, un error o
   el vencimiento del intento, acotado a dos segundos por el publicador.
3. GW responde `204` tras el intento tanto si el broker confirmó como si falló.
   El `204` acredita el cierre local. La entrega a los suscriptores sigue siendo
   asíncrona. Si el cierre local falla, se devuelve un error. Para el selector
   también se requiere que el aviso quede guardado.
4. Para el selector, el barrido de respaldo corre por defecto a las 09:00 y a
   las 21:00, hora de Buenos Aires. Completa retiros pendientes y reintenta
   avisos del selector sin confirmación de NS. El outbox espera esa respuesta
   aunque LavinMQ ya haya confirmado la publicación. Los reintentos reutilizan
   el `event_id` y el `sid`. El logout clásico no se agrega al outbox.
5. Para pedir confirmación, el selector adjunta la cabecera AMQP booleana
   `x-discordia-ns-confirm=true`. NS publica `event_id` y `session_id` después
   del commit, incluso al reconocer un duplicado. GW completa la tarea al
   verificar ambos identificadores. La espera de NS ocurre en segundo plano.

## Consecuencias

### Positivas
1. Esto permite desacoplar la instancia de Redis del Gateway de las demás, al mismo tiempo que se notifica a los servicios interesados del cierre de sesión.
2. No es necesario que el Gateway conozca a los consumidores del evento, simplemente lo publica para quienes lo quieren.
3. Agregar un nuevo consumidor es tan fácil como declarar una nueva cola en Lavin.
4. El camino habitual despacha el aviso en el momento. El barrido del selector recupera los fallos desde PostgreSQL en horarios espaciados.

### Negativas
1. Se introduce latencia para que los servicios interesados reciban el evento, ya que no es instantáneo, y más si hay fallas en la publicación.
2. La respuesta HTTP espera el resultado del intento de publicación, con un timeout. Si falla el intento en el logout clásico, el aviso puede perderse. En el selector, el aviso puede quedar pendiente hasta el siguiente barrido.

### Neutras
1. El Gateway debe prepararse para publicaciones repetidas.
2. Los consumidores del evento deben prepararse para publicaciones repetidas.

## Alternativas consideradas

1. Publicar una intención interna para que Gateway la consuma y publique el aviso final. Los cambios locales ya se procesan durante la petición, por lo que se eligió el despacho directo al exchange de logout.
2. Enviar webhooks a cada servicio. Gateway tendría que conocer y administrar la lista de suscriptores.
3. Compartir Redis con Gateway. Eso aumenta la coordinación, el acoplamiento y el tráfico de una base propia de Gateway.
