# ADR-001 — Estrategia de persistencia

**Estado:** Propuesto

**Proyecto:** Discordia

## Contexto

Discordia se implementará mediante microservicios con responsabilidades separadas.

El sistema necesita almacenar tanto información persistente —usuarios, servidores, canales, mensajes, roles, permisos, etc.— como información temporal que cambia constantemente, por ejemplo sesiones, cache o presencia de usuarios.

Además, el trabajo requiere utilizar una tecnología SQL y una NoSQL.

## Decisión

Se utilizarán **PostgreSQL** y **Redis** como tecnologías de persistencia del sistema.

### 1. PostgreSQL

PostgreSQL será la persistencia principal de los microservicios.

Se utilizará para toda la información que deba conservarse de forma permanente, incluyendo:

- usuarios y perfiles;
- servidores y membresías;
- canales y categorías;
- mensajes;
- roles y permisos;
- moderación;
- estado persistente de notificaciones y administración.

Cada microservicio administrará sus propias tablas y migraciones.

PostgreSQL se selecciona porque la mayor parte del dominio presenta relaciones claras entre entidades y necesita restricciones, índices y transacciones.

También permite mantener una tecnología de persistencia homogénea entre los distintos servicios, simplificando desarrollo, despliegue y mantenimiento.

### 2. Redis

Redis se utilizará para información **temporal o de acceso rápido** que no deba considerarse la fuente de verdad del sistema.

Entre sus posibles usos se encuentran:

- cache;
- presencia de usuarios;
- participantes conectados a canales de voz;
- estado temporal de conexiones;
- sesiones o información con expiración;
- rate limiting, si Seguridad decide implementarlo.

Los datos críticos del sistema deberán poder reconstruirse aunque Redis pierda su contenido.

## Aplicación

Un dato debe persistirse en PostgreSQL cuando necesite mantenerse después de reinicios o tenga valor permanente para el dominio.

Redis deberá utilizarse únicamente cuando el dato sea temporal, reconstruible o requiera una vida útil limitada.

Los archivos como avatares, imágenes o adjuntos no se almacenarán directamente en estas bases. La base conservará únicamente la referencia o URL al recurso almacenado externamente.

## Consecuencias

### Positivas

- PostgreSQL concentra la persistencia permanente del sistema.
- Se reducen las tecnologías que el equipo debe operar.
- Las relaciones e invariantes pueden resolverse con mecanismos propios de una base relacional.
- Redis queda reservado para casos donde realmente aporta baja latencia y expiración de datos.
- Se cumple la utilización de tecnologías SQL y NoSQL con responsabilidades diferenciadas.

### Negativas

- PostgreSQL deberá soportar cargas con características diferentes, incluyendo el historial de mensajes.
- Será necesario definir correctamente índices y estrategias de paginación para las tablas de mayor crecimiento.
- El equipo deberá desplegar y mantener tanto PostgreSQL como Redis.

## Alternativas consideradas

**MongoDB para Mensajería:** permite modelar el historial de mensajes naturalmente como documentos, pero agrega una tercera tecnología de persistencia y complejidad operativa que no resulta necesaria para el alcance actual.

**Una única base PostgreSQL sin Redis:** simplifica todavía más la infraestructura, pero no resulta conveniente para estados efímeros, presencia y datos con expiración frecuente.
