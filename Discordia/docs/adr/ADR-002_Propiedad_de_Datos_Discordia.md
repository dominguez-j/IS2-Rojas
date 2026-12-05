# ADR-002 — Propiedad de datos por microservicio

**Estado:** Propuesto

**Proyecto:** Discordia

## Contexto

Discordia utiliza una arquitectura basada en microservicios.

Aunque varios servicios trabajen con entidades relacionadas, permitir que todos accedan directamente a las mismas tablas produciría un fuerte acoplamiento entre ellos.

Por ejemplo, Mensajería necesita conocer el identificador del autor de un mensaje y el canal al que pertenece, pero no debería modificar directamente las tablas de usuarios o canales.

Es necesario definir quién es responsable de cada dato y cómo se representan las relaciones que atraviesan servicios.

## Decisión

Cada microservicio será **propietario exclusivo de los datos correspondientes a su dominio**.

El servicio propietario será el único responsable de:

- crear y modificar esos datos;
- definir sus tablas;
- administrar sus migraciones;
- aplicar sus restricciones de integridad;
- exponerlos al resto del sistema.

Otro microservicio no deberá consultar ni modificar directamente sus tablas.

## Relaciones dentro de un servicio

Cuando dos entidades pertenezcan al mismo microservicio podrán utilizarse relaciones normales de PostgreSQL, incluyendo foreign keys.

Por ejemplo:

```text
Server
 └── Channel
```

Si ambas entidades pertenecen al servicio responsable de Comunidad, `Channel.server_id` puede ser una foreign key hacia `Server.id`.

Esto permite que las invariantes internas del dominio sean controladas directamente por la base de datos.

## Relaciones entre microservicios

Cuando una entidad necesite hacer referencia a información perteneciente a otro servicio se almacenará solamente su identificador.

Los identificadores transversales serán **UUID**.

Por ejemplo:

```text
Identity.User.id = UUID

Messaging.Message.author_id = UUID
Messaging.Message.channel_id = UUID
```

`author_id` identifica a un usuario de Identity, pero no será una foreign key hacia la tabla de usuarios.

De la misma forma, `channel_id` identifica un canal perteneciente a otro dominio sin generar una dependencia física entre las bases.

La validez de esas referencias deberá resolverse mediante los mecanismos de comunicación definidos por Arquitectura.

## Distribución de responsabilidad

A nivel conceptual, los datos quedarán agrupados según el dominio que los administra:

| Dominio | Datos principales |
|---|---|
| Identidad | Usuarios, perfiles y recuperación de cuenta |
| Comunidad | Servidores, miembros, invitaciones, canales y categorías |
| Autorización / Moderación | Roles, permisos y baneos |
| Mensajería | Mensajes e historial |
| Notificaciones | Estado de lectura y actividad |
| Voz | Estado asociado a canales y participantes |
| Administración | Consume información de los servicios propietarios |

La separación concreta en microservicios podrá ajustarse por Arquitectura, pero deberá mantenerse la regla de que cada dato tiene **un único propietario**.

## Comunicación entre servicios

Cuando una operación necesite información perteneciente a otro microservicio deberá utilizar:

- una API del servicio propietario, cuando se necesite una respuesta inmediata; o
- mensajería asincrónica, cuando el resto de los servicios pueda reaccionar posteriormente al cambio.

No se utilizarán joins ni foreign keys entre bases pertenecientes a microservicios diferentes.

Tampoco deberán implementarse cascadas de borrado entre servicios mediante la base de datos.

Por ejemplo, eliminar un canal podrá producir posteriormente un evento para que Mensajería elimine o marque los mensajes relacionados.

## Consecuencias

### Positivas

- cada servicio controla completamente su modelo;
- se reduce el acoplamiento entre microservicios;
- los cambios internos de una base afectan menos al resto del sistema;
- existe una única fuente de verdad para cada entidad;
- las integraciones entre dominios quedan explícitas.

### Negativas

- no pueden realizarse joins directos entre microservicios;
- algunas operaciones requieren llamadas adicionales o eventos;
- pueden existir períodos breves de consistencia eventual;
- eliminar o modificar información relacionada entre servicios requiere coordinación mediante integración.

## Alternativas consideradas

**Base compartida entre todos los microservicios.**

Aunque simplificaría algunas consultas y permitiría utilizar foreign keys entre todas las entidades, haría que los servicios dependan directamente del esquema interno de los demás.

Por ese motivo se mantiene la propiedad independiente de los datos.
