# ADR-006 — Estrategia de Despliegue en la Nube e Infraestructura

**Estado:** Reemplazado en parte por el [ADR-011](ADR-011_Migracion_Azure_y_Vercel.md)

**Proyecto:** Discordia

## Estado actual (noviembre 2026)

Esta es la propuesta original. Lo que se implementó difiere así:

| Propuesta | Hoy |
|---|---|
| Backend en una VM de Compute Engine con Docker Compose | Cloud Run (`us-central1`) deployado por Cloud Build desde `main`, y Azure Container Apps desde `chore/deploy-azure` (ver [ADR-011](ADR-011_Migracion_Azure_y_Vercel.md)) |
| Frontends en Cloudflare Pages | Web: Firebase Hosting desde `main` y Vercel desde `chore/migracion-vercel`. Backoffice: Netlify desde `main` y Vercel desde `chore/migracion-vercel` |
| 9 microservicios | 7 servicios más el gateway (ver ADR-004) |
| Grafana Cloud con Loki, Prometheus y Tempo | En GCP corre Grafana Alloy en Cloud Run y envía los logs a Loki (server-service lee de ahí el registro de auditoría). En Azure, Log Analytics. Prometheus y Tempo no están configurados |
| RabbitMQ en CloudAMQP | LavinMQ administrado por CloudAMQP (compatible con AMQP) |
| Archivos en GCS | GCS, con el Files Service (`bucket-and-images-processor`) a cargo de validar, copiar, generar miniaturas con ImageKit y borrar |

## Contexto

Discordia es una plataforma de comunicación y gestión de comunidades diseñada sobre una arquitectura distribuida de microservicios. Requiere hospedar:
- 1 **API Gateway** (Java 21 / Spring Boot) como punto único de entrada, ruteo, autenticación y rate limiting.
- 9 **Microservicios de backend** (User, Server, Messaging con Python/FastAPI, Notification, Moderation, Voice, Payment, Administration, Metrics).
- 2 **Aplicaciones frontend web** (Web Application y Backoffice, ambas en React).
- 1 **Aplicación móvil** (React Mobile / React Native empaquetada como APK).
- Persistencia políglota (SQL para la lógica de dominio relacional y NoSQL para tokens/sesiones/caché).
- Comunicación asíncrona mediante broker de mensajería (eventos de dominio).
- Comunicación en tiempo real (WebSockets persistentes y canales de voz/video WebRTC).
- Almacenamiento externo de archivos multimedia (avatares, adjuntos, íconos y emojis).
- Telemetría centralizada, métricas y trazabilidad distribuida (APM).

La consigna exige que los servicios estén desplegados en la nube mediante PaaS, orquestador o directamente un cloud provider, con un entorno productivo reproducible desde CI/CD, automatizado y sustentable bajo planes gratuitos o de bajo costo para el ámbito universitario.

## Decisión

### 1. Hosting del Backend: Google Cloud (Google Compute Engine con Docker)

Todo el backend (API Gateway y los 9 microservicios) se desplegará en **Google Cloud Platform (GCP)** sobre una instancia de máquina virtual en **Google Compute Engine (GCE)** ejecutando los contenedores mediante Docker y Docker Compose.

- **Procesos Always-On:** Evita los cold starts de las aplicaciones en Java 21 / Spring Boot, manteniendo las aplicaciones calientes en memoria y listas para responder de inmediato.
- **Soporte nativo para WebSockets:** A diferencia de plataformas serverless por petición, una VM en Google Cloud permite sostener conexiones bidireccionales de larga duración para el servicio de mensajería y el gateway sin penalizaciones de facturación por tiempo de conexión abierta ni límites agresivos de timeout.
- **Paridad absoluta con el entorno local:** Al orquestarse con Docker Compose, el entorno productivo en Google Cloud es idéntico al entorno de desarrollo local, simplificando la reproducibilidad y el despliegue automatizado desde GitHub Actions.

### 2. Frontends Web: Cloudflare Pages

Las aplicaciones web (**Web Application** de usuario y **Backoffice** de administración) se alojarán en **Cloudflare Pages**.

- Despliegue continuo automático conectado a los repositorios de GitHub ante cada push a la rama principal.
- Distribución global ultrarrápida mediante la red perimetral (Edge CDN) de Cloudflare con certificados SSL/TLS automáticos.
- Nivel gratuito generoso con builds ilimitados y sin costos por ancho de banda de salida (egress).

### 3. Dominio y Gestión DNS: Name.com

Para dotar al proyecto de identidad y centralizar el acceso a la plataforma:
- Se utilizará **Name.com** para el registro del dominio principal (ej. `discordia.me` o similar).
- Gestión de registros DNS (CNAME y A) apuntando el tráfico web a Cloudflare Pages y las peticiones de API hacia el servidor backend en Google Cloud.

### 4. Base de Datos Relacional (SQL): NeonDB (PostgreSQL Serverless)

La persistencia relacional principal del sistema se implementa en **NeonDB**.

- **Aislamiento por microservicio:** Cada servicio posee su propia base de datos lógica y credenciales independientes (User DB, Community DB, Messaging DB, Notification DB, Moderation DB, Voice DB, Payment DB, Admin DB y Metrics DB), garantizando el principio de que cada microservicio es dueño exclusivo de sus datos.
- **Serverless PostgreSQL:** Permite autoescalado de recursos y suspensión automática de cómputo en periodos de inactividad dentro del free-tier.

### 5. Base de Datos NoSQL y Tokens: Upstash Redis (Serverless)

La persistencia de datos temporales, tokens y control de flujo se gestiona en **Upstash Redis**.

- **Casos de uso principales:**
  - Almacenamiento de sesiones activas y lista de revocación (blacklist) de tokens JWT.
  - Rate limiting distribuido en el API Gateway para mitigar abusos e intentos de fuerza bruta.
  - Presencia temporal de usuarios (estados online/offline) con expiración automática mediante TTL.
  - Caché de lectura rápida.
- **Acceso:** Conexión segura y optimizada para entornos cloud, sin necesidad de mantener instancias Redis dedicadas siempre activas en la VM.

### 6. Broker de Mensajería: CloudAMQP (RabbitMQ Gestionado)

Para la comunicación asíncrona entre microservicios se utilizará **CloudAMQP** (RabbitMQ administrado en la nube).

- Desacoplamiento de procesos mediante eventos de dominio (ej. `usuario.suspendido`, `mensaje.creado`, `servidor.miembro_agregado`).
- Mecanismo de Pub/Sub para propagar eventos a múltiples consumidores e instancias.
- **Optimización de recursos:** En el plan gratuito se mantendrá una única conexión TCP multiplexada con canales independientes por proceso de microservicio para no saturar el límite de conexiones concurrentes.

### 7. Canal de Voz y Video en Tiempo Real: LiveKit Cloud (WebRTC)

Para resolver la comunicación multimedia de canales de voz y llamadas privadas se adopta **LiveKit Cloud**.

- **WebRTC Gestionado:** Resuelve de forma integral la infraestructura de Selective Forwarding Unit (SFU), negociación ICE y servidores STUN/TURN, eliminando la necesidad de exponer miles de puertos UDP o aprovisionar servidores dedicados.
- **Coordinación:** El microservicio `Voice Service` se encarga de autorizar al usuario y emitir el token criptográfico de acceso para que el cliente (Web/Mobile) se conecte directamente a la sala de LiveKit Cloud.

### 8. Almacenamiento de Archivos (Object Storage): Google Cloud Storage (GCS)

El almacenamiento de archivos multimedia se delega a **Google Cloud Storage (GCS)** dentro del ecosistema de Google Cloud.

- Utilizado para avatares de usuario, íconos de servidores, emojis y archivos adjuntos en mensajes.
- **Patrón de persistencia:** Los binarios nunca pasan por la base de datos relacional ni se guardan en el filesystem efímero del contenedor; el backend genera URLs públicas o URLs firmadas (presigned URLs) y almacena únicamente la URL resultante en la base de datos.
- Satisface las restricciones de tamaño y tipos MIME del enunciado (imágenes de hasta 5 MB, adjuntos de hasta 10 MB).

### 9. Telemetría y Observabilidad: Grafana Cloud

La observabilidad centralizada, el monitoreo y el APM se resuelven a través de **Grafana Cloud** en su plan gratuito (Free Tier), alineado con las decisiones de observabilidad y logging del proyecto:

- **Logs con Grafana Loki:** Recolección centralizada de logs estructurados en formato JSON desde los contenedores, con retención de 14 días y cuota de 50 GB mensuales, permitiendo filtrar por niveles (`ERROR`, `WARN`, `INFO`, `DEBUG`).
- **Métricas con Prometheus:** Supervisión de métricas operativas de los servicios y del runtime (JVM, FastAPI, latencia HTTP, uso de memoria y CPU) bajo el límite de 10.000 series activas, aplicando convenciones de baja cardinalidad (evitando IDs de usuarios o mensajes en las etiquetas).
- **Trazabilidad Distribuida con Grafana Tempo & OpenTelemetry (OTel):** Exportación de spans y trazas a través del protocolo OTLP hacia Tempo, permitiendo correlacionar flujos distribuidos completos mediante Trace IDs / correlation IDs propagados entre servicios.
- **Dashboards en Grafana:** Panel unificado accesible por el equipo para visualizar el estado de salud, incidentes y telemetría de toda la plataforma.
- **Healthchecks diferenciados en cada servicio:**
  - `/livez`: Liveness probe (valida que el proceso HTTP responde localmente sin dependencias externas).
  - `/readyz`: Readiness probe (valida que las dependencias críticas, como NeonDB o RabbitMQ, están operativas).

### 10. Aplicación Móvil y Entorno Local

- **Cliente Móvil:** Implementado en **React Mobile** (React Native) y compilado para Android como archivo APK descargable.
- **Entorno Local Reproducible:** Todo el ecosistema de backend, bases de datos y broker se puede levantar de forma local y offline mediante el archivo `docker-compose.yml` para desarrollo y evaluación de la cátedra.

## Topología de Despliegue

| Componente | Tecnología | Proveedor / Servicio | Rol en el Sistema |
|---|---|---|---|
| **Frontend Web** | React | Cloudflare Pages | Aplicación web para usuario final |
| **Backoffice** | React | Cloudflare Pages | Panel web de administración y auditoría |
| **Cliente Móvil** | React Mobile (React Native) | Compilación APK | Aplicación para dispositivos móviles |
| **Dominio / DNS** | DNS / CNAME | Name.com | Resolución de nombres y dominio propio |
| **Backend & API Gateway** | Java 21 / Spring Boot & FastAPI | Google Cloud (Compute Engine / Docker) | API Gateway y 9 microservicios en contenedores |
| **Base de Datos SQL** | PostgreSQL | NeonDB | Persistencia relacional (1 DB por servicio) |
| **Base de Datos NoSQL** | Redis | Upstash | Blacklist de tokens, sesiones, caché y rate limiting |
| **Broker de Mensajería**| RabbitMQ | CloudAMQP | Eventos de dominio asíncronos y pub/sub |
| **Audio y Video (Voz)**| WebRTC | LiveKit Cloud | SFU gestionado para salas de voz y llamadas |
| **Object Storage** | Cloud Storage | Google Cloud Storage (GCS) | Almacenamiento de fotos de perfil, adjuntos y emojis |
| **Telemetría y APM** | Loki, Prometheus, Tempo | Grafana Cloud (OTel) | Monitoreo centralizado, trazas distribuidas y logs |

## Consecuencias

### Positivas
- **Estabilidad de WebSockets:** Al correr en una VM en Google Cloud, las conexiones de mensajería en tiempo real no sufren timeouts agresivos ni incurren en cobros por segundo de conexión activa.
- **Sin cold starts:** Los microservicios en Spring Boot permanecen activos en memoria, garantizando respuestas rápidas y predecibles durante las demostraciones.
- **Observabilidad completa sin sobrecargar la VM:** Grafana Cloud (SaaS) asume el almacenamiento y procesamiento de métricas, logs y trazas sin consumir memoria RAM ni disco en el servidor de backend.
- **Costos nulos o previsibles:** Uso combinado de los Always Free / Free Tiers de Google Cloud, Cloudflare Pages, Neon, Upstash, CloudAMQP, LiveKit Cloud y Grafana Cloud.
- **Aislamiento de responsabilidades:** Cada servicio es dueño de su base de datos y la comunicación asíncrona se desacopla mediante eventos.

### Negativas
- **Administración de la instancia de cómputo:** A diferencia de una solución puramente serverless, se debe configurar inicialmente la VM de Google Cloud (instalación de Docker, firewall y configuración de systemd/compose).
- **Límites de conexiones concurrentes en tiers gratuitos:** El tier gratuito de CloudAMQP (20 conexiones) exige multiplexar canales sobre una única conexión física por contenedor.
- **Gestión de variables y secretos:** Requiere configurar y sincronizar las credenciales de múltiples proveedores en los secretos de GitHub Actions.

## Alternativas consideradas

### Google Cloud Run (Serverless Containers)
**Descartada.**  
Cloud Run factura por tiempo de instancia activa y está optimizado para cargas HTTP request/response sin estado. Para Discordia, donde el servicio de Mensajería mantiene miles de conexiones WebSocket abiertas permanentemente, Cloud Run mantendría instancias encendidas todo el tiempo generando costos imprevistos o cortando conexiones por inactividad. Además, la inicialización de múltiples contenedores JVM (Spring Boot) desde cero genera demoras severas por cold starts (10-30 segundos). Se opta por Google Cloud (Compute Engine con Docker) para tener procesos always-on estables.

### Stack de Observabilidad auto-alojado en la VM (Grafana + Prometheus + Loki + Tempo self-hosted)
**Descartada.**  
Desplegar y mantener el stack completo de Grafana dentro de la misma VM consumiría la gran mayoría de la memoria RAM y CPU de la instancia, compitiendo directamente con los 10 contenedores del backend. Se adopta **Grafana Cloud Free**, que ofrece exactamente el mismo stack pero como servicio administrado con endpoint OTLP sin consumo de recursos locales.

### Orquestador Kubernetes autogestionado (k3s en VM gratuita)
**Descartada.**  
Requiere operar, mantener y configurar manualmente un cluster Kubernetes, ingress controller, certificados y almacenamiento persistente. La complejidad operativa y el riesgo de caída superan ampliamente los beneficios para el alcance del cuatrimestre, bastando Docker Compose sobre la VM.

### Almacenamiento de archivos en base de datos o disco local
**Descartada.**  
Expresamente prohibido por la consigna. Provoca degradación severa en el rendimiento de la base de datos e impide la portabilidad de los contenedores. Se adopta Google Cloud Storage.
