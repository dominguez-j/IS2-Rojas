# Informe QA — Pruebas de carga y stress de Discordia

Fecha de las pruebas: 25/11/2026

## Conclusión

El cuello de botella es **messaging-service**. Con una sola instancia, el chat se mantiene ágil hasta unos **80 usuarios simultáneos**; con dos, llega a unos **230**. Recomendamos **1 instancia cada ~100 usuarios conectados, más una de margen**. server-service se mantiene por debajo de 50 ms de p95 incluso con el sistema saturado.

## Qué se probó

Se levantó un entorno QA local con Docker Compose, compilado desde `main` de cada repositorio. Después se lo cargó con [k6](https://k6.io), simulando usuarios que navegan y chatean contra el gateway igual que lo hace la app.

| Componente | Por qué se incluyó | Límite asignado |
| --- | --- | --- |
| api-gateway-java | Todo pedido del cliente pasa por él (JWT, rate limit, ruteo) | 1 CPU · 768 MB |
| user-service | Registro de usuarios de prueba y consultas del gateway | 1 CPU · 768 MB |
| server-service | Servidores, canales y miembros (navegación) | 1 CPU · 768 MB |
| messaging-service | Chat: mensajes, WebSocket, leídos y conversaciones | 0,5 CPU · 512 MB por réplica |
| Postgres ×3, Redis, RabbitMQ, nginx | Infraestructura de los servicios; nginx reparte la carga entre las réplicas de messaging | 0,5 CPU c/u |

Los límites fijos hacen que los resultados no dependan de lo que esté haciendo la máquina en ese momento.

Quedaron afuera:

- el frontend, porque k6 reproduce sus pedidos HTTP y WebSocket;
- payments, porque depende de Mercado Pago;
- notifications, imágenes y voz, porque no forman parte del uso continuo de navegar y chatear.

Como notifications-service no se levantó, en messaging se desactivó el envío de push (`CHAT_PUSH_EVENTS_ENABLED=false`).

**Datos sembrados:** 200 usuarios, 10 servidores con 5 canales cada uno, 3 servidores por usuario y 3000 mensajes.

**Escenarios:**

1. **Carga:** usuarios navegando y chateando durante un tiempo fijo (uso normal sostenido).
2. **Stress por escalones:** la navegación sube 50 → 100 → 200 → 300 → 400 usuarios, con 30 chateando todo el tiempo. La prueba corta sola si los errores superan el 10 % o el p95 HTTP pasa de 5 s.
3. **Escalado:** el mismo stress con 1, 2 y 3 réplicas de messaging-service.

Cada usuario virtual recorre servidores, canales, miembros, mensajes, leídos y conversaciones. Los que chatean abren el WebSocket y envían un mensaje periódico. Se mide cuánto tarda la confirmación (ack) y cuánto tarda el mensaje en llegarle a otro usuario conectado al canal.

## Qué tarda más

Lo más lento es todo lo que pasa por messaging-service: enviar un mensaje, cargar los mensajes de un canal y los leídos.

La tabla es del stress con 1 réplica de messaging, hasta 330 usuarios, ordenada por p95:

| Operación | Servicio | Mediana | p95 | p99 |
| --- | --- | --- | --- | --- |
| WS: mensaje enviado → le llega a otro | messaging | 1,29 s | 21,14 s | 24,20 s |
| WS: mensaje enviado → ack | messaging | 899 ms | 21,02 s | 24,34 s |
| WS: conexión → ready | messaging | 1,42 s | 12,18 s | 12,52 s |
| GET /channels/read-states | messaging | 2,21 s | 6,59 s | 8,04 s |
| GET /channels/{id}/messages | messaging | 2,19 s | 6,24 s | 7,40 s |
| GET /conversations | messaging | 1,58 s | 5,42 s | 5,87 s |
| GET /servers/{id}/members | server | 15 ms | 41 ms | 109 ms |
| GET /servers/{id}/channels | server | 9 ms | 31 ms | 806 ms |
| GET /servers/ | server | 6 ms | 27 ms | 1,08 s |
| GET /servers/{id}/channels/grouped | server | 9 ms | 26 ms | 89 ms |
| GET /servers/{id} | server | 6 ms | 20 ms | 64 ms |

Con carga baja (10 navegando + 10 chateando), todo responde con un p95 menor a 350 ms, salvo la conexión WebSocket (565 ms).

Durante el stress, `docker stats` mostró messaging-service clavado en su cuota de CPU, mientras que server-service no pasó del 53 % de la suya.

## Saturación y escalado de messaging

Agregar una segunda réplica de messaging más que duplica la capacidad. La tercera mejora todavía más el chat, pero el sistema total deja de crecer en unos 190 pedidos por segundo. Eso pasa porque la máquina de prueba (4 núcleos) se queda sin CPU para el resto de los servicios.

| Réplicas | Usuarios con p95 HTTP < 1 s | Máx. pedidos/s | p95 ack del chat | Errores HTTP | Mensajes sin ack |
| --- | --- | --- | --- | --- | --- |
| 1 | ~80 | ~110 | 21,02 s | 0,21 % | 1,20 % |
| 2 | ~230 | ~205 | 2,75 s | 0,21 % | 0,00 % |
| 3 | ~230 | ~196 | 990 ms | 0,00 % | 0,00 % |

Cómo se comportó cada configuración:

- **1 réplica:** la latencia pasa de 1 s al llegar a 130 usuarios. A los 330 usuarios la prueba se cortó sola por superar los 5 s de p95.
- **2 y 3 réplicas:** la prueba llegó al último escalón (430 usuarios) con un p95 HTTP de unos 4,5 s.
- **3 réplicas:** `GET /servers/{id}/members` subió a 4,8 s de p95. Es la señal de que el límite pasó a ser la máquina y no messaging.

**Recomendación:** 1 instancia de messaging-service cada ~100 usuarios conectados a la vez, más 1 de margen. Por ejemplo, 3 instancias para 200 usuarios. messaging-service ya está preparado para correr con varias instancias: cada una tiene su propia cola exclusiva en RabbitMQ y los eventos se distribuyen por el exchange `messaging.events.v2`.

## Caché de permisos de messaging

Antes de aceptar cada mensaje, messaging-service le pregunta a server-service si el usuario puede escribir en ese canal. La caché (ADR-016) guarda esa respuesta en Redis durante 30 s, y server-service la invalida con un evento cuando cambian roles, permisos o silencios. Se corrió la misma prueba con la caché apagada y prendida: 10 usuarios, cada uno manda su primer mensaje, 5 seguidos y uno más 35 s después.

| Mensaje (mediana) | Sin caché | Con caché |
| --- | --- | --- |
| Primer mensaje de cada usuario | 646 ms | 1,03 s |
| Siguientes 5 seguidos | 181 ms | 129 ms |
| Uno más, 35 s después (TTL vencido) | 95 ms | 69 ms |

Conclusiones:

- **Con la caché, los mensajes siguientes tardan cerca de un 30 % menos** (de 181 ms a 129 ms de mediana), porque no consultan a server-service.
- **El primer mensaje es lento en los dos casos.** Con la caché vacía es incluso más lento, porque suma la búsqueda en Redis y el guardado de la respuesta a la consulta a server-service. La lentitud del primer mensaje no la resuelve la caché.

Para el cambio de permisos, un miembro manda un mensaje cada 250 ms mientras el dueño del servidor le quita el permiso de escribir. Se midió cuánto tarda en rechazarse el envío y cuántos mensajes entraron en el medio.

| Cambio | Sin caché: se aplica en | Con caché: se aplica en | Con caché: mensajes aceptados |
| --- | --- | --- | --- |
| Sacarle el rol al miembro | 19 ms | 1,16 s | 4 |
| Quitarle `send_messages` al rol | 16 ms | 1,18 s | 4 |
| Silenciar al miembro | 40 ms | 932 ms | 3 |
| Quitarle `send_messages` al rol en el canal | 22 ms | 846 ms | 3 |

- **Sin caché**, el cambio se aplica en el mensaje siguiente.
- **Con caché**, tarda alrededor de 1 s y en ese tiempo entran 3 o 4 mensajes. Ese segundo coincide con el intervalo con el que server-service publica los eventos de su outbox (`OUTBOX_POLL_INTERVAL_MS`, 1000 ms por defecto). La invalidación por evento funciona en los cuatro casos: sin ella, la ventana sería el TTL completo de 30 s.
- Devolver el permiso también tarda alrededor de 1 s.

Este es el trade-off de la caché: un 30 % menos de latencia por mensaje a cambio de una ventana de aproximadamente 1 s en la que un usuario que perdió el permiso todavía puede escribir. Achicar el intervalo del outbox achica esa ventana.

La caché viene apagada por defecto en messaging-service (`CHANNEL_ACCESS_CACHE_ENABLED=false`). Las pruebas de carga y de stress de las secciones anteriores se corrieron con la caché apagada.

### Stress con la caché prendida

Se repitió el stress con 1 réplica de messaging, ahora con la caché prendida:

| 1 réplica, hasta 330 usuarios | Sin caché | Con caché |
| --- | --- | --- |
| WS: mensaje enviado → ack (mediana / p95) | 899 ms / 21,02 s | 740 ms / 18,82 s |
| WS: mensaje enviado → le llega a otro (mediana / p95) | 1,29 s / 21,14 s | 847 ms / 18,81 s |
| GET /channels/read-states (p95) | 6,59 s | 6,05 s |
| GET /channels/{id}/messages (p95) | 6,24 s | 5,87 s |
| Mensajes sin ack | 1,20 % | 0,19 % |
| Pedidos HTTP por segundo | 79,1 | 81,4 |
| Usuarios hasta que el p95 HTTP pasa 1 s | ~80 | ~80 |

Con la caché, los mensajes de chat mejoran un poco: la mediana del ack baja un 18 % y los mensajes sin confirmar caen de 1,2 % a 0,19 %. Pero **la capacidad no cambia**: en las dos corridas la latencia pasa de 1 s cerca de los 130 usuarios y la prueba se corta a los 330.

Esto muestra que lo que satura a messaging no es la consulta de permisos a server-service, sino su propio trabajo: leer mensajes, marcas de lectura y conversaciones. Por eso, lo que aumenta la capacidad es agregar réplicas, no la caché.

## Limitaciones

- Los números absolutos dependen de la máquina (notebook de 4 núcleos y 11 GB) y de los límites de CPU asignados. Lo que se puede comparar entre corridas son las tendencias: dónde se degrada cada servicio y cuánto mejora al escalar.
- k6 genera los access tokens con el secreto JWT de QA, con los mismos claims que emite el gateway. Así la prueba mide la app y no el rate limit del login.
- Los usuarios de prueba se registran directo contra user-service, porque por el gateway el registro está limitado a 1 por segundo.

## Cómo reproducirlo

El entorno de pruebas está en el repositorio [qa-environment](https://github.com/Discord-Orbs/qa-environment). Necesita api-gateway, user-service, server-service y messaging-service clonados al lado (ver su `README.md`):

```bash
cd qa-environment
bash qa.sh fuentes      # trae main de cada servicio (git worktree, no toca otras ramas)
bash qa.sh up           # compila y levanta el entorno
bash qa.sh seed         # carga los datos de prueba
bash qa.sh carga        # prueba de carga
bash qa.sh estres       # stress por escalones + tabla por tramo de tiempo
bash qa.sh escala 1 2 3 # stress con 1, 2 y 3 réplicas de messaging
bash qa.sh cache        # caché de permisos: sin y con caché
bash qa.sh down -v      # baja todo y borra las bases
```

Cada corrida guarda en `resultados/` tres archivos:

- la tabla de latencias (`.txt`);
- el resumen de k6 (`.json`);
- la serie de tiempo (`.csv`, que no se versiona por su tamaño).
