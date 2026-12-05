# ADR-004 — Arquitectura

**Estado:** Aprobado (con cambios, ver «Estado actual»)

**Proyecto:** Discordia

## Contexto

Discordia debe construirse como un conjunto de servicios con responsabilidades bien delimitadas y bases de datos independientes, que soporte tres clientes (web, mobile y backoffice), mensajería y voz en tiempo real, y que garantice consistencia ante fallos parciales en los flujos que involucran múltiples servicios. Se requiere definir:

- La descomposición en microservicios y sus dominios.
- El punto único de entrada al sistema (API Gateway).
- El modo de comunicación entre clientes y backend, y entre servicios entre sí.
- La estrategia de persistencia (bases de datos por servicio, estado compartido).
- El mecanismo de mensajería en tiempo real y propagación de eventos entre instancias.
- La solución para canales de voz.
- Las integraciones con servicios externos (storage, email, pagos, notificaciones push, login federado).

Estas decisiones quedaron plasmadas en el diagrama C4 (nivel contenedor) adjunto (`c4model.png`).

## Decisión

### 1. Descomposición en microservicios

Se usarán **microservicios independientes por dominio**: User Service, Server Service, Messaging Service, Notification Service, Moderation Service, Voice Service, Payment Service, Administration Service y Metrics Service, cada uno con su propia base de datos.

### 2. Lenguajes de los servicios backend

Se usará **Java 21 / Spring Boot** para la mayoría de los servicios (User, Server, Notification, Moderation, Voice, Payment, Administration, Metrics) y **Python / FastAPI** para el Messaging Service, cumpliendo el requisito de al menos dos lenguajes distintos entre microservicios.

### 3. API Gateway

Se usará un **API Gateway propio (Java 21 / Spring Boot)** como punto único de entrada, encargado de enrutar las solicitudes, validar los tokens de sesión (JWT) y aplicar rate limiting.

### 4. Comunicación cliente-backend

Se usará **HTTPS** para las solicitudes request/response y **WebSocket** para mensajería y voz en tiempo real, en ambos casos contra el API Gateway.

### 5. Comunicación entre servicios

Se usará comunicación **síncrona (HTTP/API interna)** solo cuando el flujo requiera una respuesta inmediata, y comunicación **asíncrona basada en eventos** para el resto de las interacciones entre servicios.

### 6. Mensajería asíncrona y pub/sub

Se usará **RabbitMQ (CloudAMQP)** como message broker para la publicación y consumo de eventos de dominio entre servicios, y para la propagación de mensajes entre múltiples instancias del Messaging Service.

### 7. Persistencia por servicio

Se usará **PostgreSQL (Neon)** como base de datos relacional independiente para cada microservicio.

### 8. Estado compartido de sesión, cache y rate limiting

Se usará **Redis (Upstash)** como almacenamiento NoSQL para sesiones, tokens, cache y rate limiting a nivel del API Gateway.

### 9. Canal de voz

Se usará **LiveKit Cloud** (WebRTC gestionado como servicio) para audio/video en tiempo real, en lugar de implementar un SFU propio.

### 10. Almacenamiento de archivos multimedia

Se usará un **Object Storage externo** (ej. AWS S3 / Google Cloud Storage) para avatares, íconos, adjuntos y emojis, persistiendo únicamente la URL en la base de datos correspondiente.

### 11. Clientes

Se usará **React** para el cliente web y el backoffice, y **React Native** para la aplicación mobile.

### 12. Integraciones externas

Se usará un **proveedor de correo** (a definir) para recupero de contraseña, y de forma optativa un **proveedor OAuth/OIDC** , un **proveedor de pagos** y un **servicio de push notifications** (ej. Firebase/APNs).

## Estado actual (noviembre 2026)

Lo implementado difiere de la propuesta en estos puntos:

- **Servicios:** api-gateway, user-service, server-service, messaging-service, notifications-service, voice-service, payments-service y bucket-and-images-processor (Files Service).
  - No hay Moderation, Administration ni Metrics como servicios propios: la moderación (roles, baneos, silencios, reportes, palabras prohibidas y registro de auditoría) vive en server-service.
  - El Files Service no estaba previsto. Recibe las cargas a GCS, valida los archivos, genera miniaturas y borra lo que ya no se usa. Atiende avatares, emojis, íconos de servidor y adjuntos.
- **Lenguajes:** Java 21 / Spring Boot en gateway, user, server, voice y Files Service. Python / FastAPI en messaging, notifications y payments.
- **Broker:** LavinMQ administrado por CloudAMQP (AMQP 0-9-1). El Files Service además recibe las notificaciones de carga de GCS por Pub/Sub.
- **Clientes:** una sola app universal con Expo, Expo Router y React Native Web para web, Android e iOS. El backoffice es una app React aparte.
- **Integraciones:** login con Google (OAuth), pagos con Mercado Pago (payments-service) y notificaciones push con Expo Push / FCM.
- **Despliegue:** ver [ADR-011](ADR-011_Migracion_Azure_y_Vercel.md).

La documentación de cada servicio (arquitectura, contratos y migraciones) vive en su propio repositorio.

## Consecuencias

### Positivas

- Cada microservicio puede escalar, desplegarse y evolucionar de forma independiente, con su propia base de datos.
- El API Gateway centraliza la autenticación y el rate limiting, evitando duplicar esa lógica en cada servicio.
- El uso de eventos vía RabbitMQ desacopla a los servicios entre sí y permite que el Messaging Service escale horizontalmente sin perder mensajes.
- Delegar la voz a LiveKit Cloud reduce el riesgo técnico de implementar y operar un SFU propio.
- Externalizar el almacenamiento de archivos evita sobrecargar las bases de datos y los servidores de aplicación con binarios.

### Negativas

- La arquitectura distribuida exige manejar consistencia eventual, idempotencia y fallos parciales en los flujos que atraviesan varios servicios.
- Depender de servicios administrados (LiveKit Cloud, CloudAMQP, Neon, Upstash) introduce acoplamiento a proveedores externos y sus costos/límites de free tier.
- Mantener contratos de API y de eventos entre servicios implementados en distintos lenguajes (Java/Python) requiere más coordinación y documentación (OpenAPI/Swagger).
- Tener una base de datos por servicio incrementa la cantidad de instancias a operar y dificulta las consultas que combinan datos de varios dominios.

## Alternativas consideradas

- **Monolito modular** en lugar de microservicios: descartado porque la consigna exige servicios con bases de datos independientes y el equipo quiere practicar despliegue y comunicación distribuida.
- **SFU propio (mediasoup)** en lugar de LiveKit Cloud para el canal de voz: descartado por ser la épica de mayor riesgo técnico del cuatrimestre; un servicio gestionado reduce ese riesgo a costa de menor control y posible costo.
- **Kafka o NATS** en lugar de RabbitMQ para eventos/pub-sub: descartado por mayor complejidad operativa para el volumen esperado del proyecto; RabbitMQ (CloudAMQP) cubre pub/sub entre instancias con menor curva de aprendizaje.
- **Base de datos única compartida** entre todos los servicios: descartado porque viola el aislamiento de dominios exigido y acoplaría el esquema de todos los servicios entre sí.
- **Aplicación mobile nativa en Kotlin** en lugar de React Native: se evaluó inicialmente pero se descartó a favor de React Native, ya definido como stack tecnológico del equipo, para reutilizar conocimiento de React entre el cliente web y el mobile.
- **Llamadas síncronas encadenadas entre servicios** como default: descartado como patrón general por el riesgo de cascadas de fallo; se reserva solo para los casos donde el usuario necesita una respuesta inmediata (ej. login).
