<div align="center">

<img src="ui-frontend/packages/design-system/assets/images/discordia-mascot.png" alt="Capibara de Discordia con un globo de chat" width="180" />

# Discordia

**Armá tu server. Sumá tu gente. Hablá en tiempo real.**

[orbs.devs.surf](https://orbs.devs.surf) · Web, Android e iOS

</div>

---

Discordia es una plataforma de comunidades: creás un servidor, invitás a tu gente y organizás todo en canales de texto y de voz. Cada servidor tiene sus propios roles, reglas y moderación.

La mensajería es en tiempo real, con menciones, reacciones, adjuntos e historial. Los canales de voz permiten sumarse a una charla en vivo, compartir pantalla y prender la cámara, y también hay llamadas privadas 1 a 1.

## Qué se puede hacer

| | |
|---|---|
| **Cuentas** | Registro, login con email o Google, PIN por dispositivo, 2FA, varias cuentas en el mismo dispositivo |
| **Perfil** | Foto con recorte, estado de actividad (en línea, ausente, no molestar, invisible) y estado personalizado |
| **Servidores** | Crear, invitar con link, ícono propio, emojis personalizados, categorías y canales ordenables |
| **Mensajería** | Canales y DMs en tiempo real, menciones, reacciones, adjuntos, búsqueda, bloqueo de usuarios |
| **Voz** | Canales de voz, llamadas privadas, cámara, pantalla compartida, indicador de quién habla |
| **Roles y permisos** | Jerarquía de roles, permisos por canal, rol por defecto para miembros nuevos |
| **Moderación** | Expulsar, banear, silenciar temporalmente, reportes, palabras prohibidas y registro de auditoría |
| **Notificaciones** | No leídos, menciones, push en web y Android, sonidos de interfaz |
| **Puntos** | Compra de puntos con Mercado Pago para potenciar un servidor |
| **Backoffice** | Panel para el staff en [backorbs.devs.surf](https://backorbs.devs.surf): usuarios, servidores y moderación a nivel plataforma |

## Arquitectura

Microservicios detrás de un API Gateway, con un cliente universal para web y mobile.

```
  ui-frontend (Expo · React Native Web)          ui-backoffice (React Router)
                    │  HTTPS + WebSocket                    │
                    └──────────────┬────────────────────────┘
                                   ▼
                             api-gateway  ── valida JWT, rate limit, sesiones
        ┌──────────┬───────────┬───┴──────┬──────────────┬───────────────┐
        ▼          ▼           ▼          ▼              ▼               ▼
   user-service server-service messaging voice-service notifications payments
                                   │          │
                                   │       LiveKit (WebRTC)
                                   ▼
             RabbitMQ / LavinMQ · Redis · PostgreSQL · GCS + Pub/Sub → BIS
```

| Repo | Qué hace | Stack |
|---|---|---|
| [`ui-frontend`](ui-frontend) | Cliente universal (web, Android, iOS) | Expo, React Native Web, TypeScript, MVVM |
| [`ui-backoffice`](ui-backoffice) | Administración para el staff ([backorbs.devs.surf](https://backorbs.devs.surf)) | React Router, TypeScript |
| [`api-gateway`](api-gateway) | Entrada única: auth, sesiones, rutas, WebSocket | Java 21, Spring Cloud Gateway |
| [`user-service`](user-service) | Usuarios, perfiles, presencia y bloqueos | Java 21, Spring Boot, hexagonal |
| [`server-service`](server-service) | Servidores, canales, roles, permisos y moderación | Java 21, Spring Boot, hexagonal |
| [`messaging-service`](messaging-service) | Mensajes en tiempo real, DMs, no leídos | Python, FastAPI, WebSocket |
| [`voice-service`](voice-service) | Salas de voz y llamadas privadas | Java 21, Spring Boot, LiveKit |
| [`notifications-service`](notifications-service) | Notificaciones push y mails | Python, FastAPI |
| [`payments-service`](payments-service) | Puntos y pagos con Mercado Pago | Python, FastAPI |
| [`bucket-and-images-processor`](bucket-and-images-processor) | Archivos, avatares, íconos y miniaturas | Java, GCS, Pub/Sub |
| [`qa-environment`](qa-environment) | Entorno aislado para pruebas de carga, stress y latencia | Docker Compose, k6 |
| [`docs`](docs) | Consigna y decisiones de arquitectura (ADR) | Markdown |

**Infraestructura:** backend en Azure Container Apps con GCP Cloud Run de respaldo, frontend en Vercel, PostgreSQL en Neon, Redis, LavinMQ (CloudAMQP), LiveKit Cloud para la voz y Loki para la auditoría.

## Equipo

<div align="center">

<table>
  <tr>
    <td align="center" width="170">
      <a href="https://github.com/Mateo-Serrano-2004"><img src="ui-frontend/apps/client/assets/images/team/mateo.jpg" width="100" height="100" alt="Mateo Serrano" /></a><br />
      <b>Mateo Serrano</b><br />
      <a href="https://github.com/Mateo-Serrano-2004">@Mateo-Serrano-2004</a>
    </td>
    <td align="center" width="170">
      <a href="https://github.com/dominguez-j"><img src="ui-frontend/apps/client/assets/images/team/jonathan.jpg" width="100" height="100" alt="Jonathan Dominguez" /></a><br />
      <b>Jonathan Dominguez</b><br />
      <a href="https://github.com/dominguez-j">@dominguez-j</a>
    </td>
    <td align="center" width="170">
      <a href="https://github.com/fedeza01"><img src="ui-frontend/apps/client/assets/images/team/federico.jpg" width="100" height="100" alt="Federico Zanor" /></a><br />
      <b>Federico Zanor</b><br />
      <a href="https://github.com/fedeza01">@fedeza01</a>
    </td>
  </tr>
  <tr>
    <td align="center" width="170">
      <a href="https://github.com/joaquinschapira"><img src="ui-frontend/apps/client/assets/images/team/joaquin.jpg" width="100" height="100" alt="Joaquín Schapira" /></a><br />
      <b>Joaquín Schapira</b><br />
      <a href="https://github.com/joaquinschapira">@joaquinschapira</a>
    </td>
    <td align="center" width="170">
      <a href="https://github.com/VictorAOM"><img src="ui-frontend/apps/client/assets/images/team/victor.jpg" width="100" height="100" alt="Victor Oliva" /></a><br />
      <b>Victor Oliva</b><br />
      <a href="https://github.com/VictorAOM">@VictorAOM</a>
    </td>
    <td align="center" width="170">
      <a href="https://github.com/SantiagoRocco"><img src="ui-frontend/apps/client/assets/images/team/santiago.jpg" width="100" height="100" alt="Santiago Rocco" /></a><br />
      <b>Santiago Rocco</b><br />
      <a href="https://github.com/SantiagoRocco">@SantiagoRocco</a>
    </td>
  </tr>
</table>

**Corrector**

<img src="ui-frontend/apps/client/assets/images/team/jose.jpg" width="100" height="100" alt="Jose Slavkis" /><br />
<b>Jose Slavkis</b>

</div>

## Entornos

| Entorno | Para qué | Cómo |
|---|---|---|
| **Producción** | La app y el backoffice publicados | App en [orbs.devs.surf](https://orbs.devs.surf) y backoffice en [backorbs.devs.surf](https://backorbs.devs.surf), los dos en Vercel; backend en Azure con GCP de respaldo |
| **Desarrollo** | Todo el sistema en local: infra en Docker, servicios y clientes en el host | [`dev-stack`](dev-stack) con `./run.sh doctor`, `./run.sh all` y `./run.sh status` |
| **QA** | Pruebas de carga, stress y latencia con recursos fijos y datos sembrados | [`qa-environment`](qa-environment) con `bash qa.sh up`, `bash qa.sh seed` y las pruebas de k6 |

Para probar solo el cliente alcanza con el frontend apuntando al gateway desplegado:

```bash
cd ui-frontend && npm install && npm run web
```

Cada repo tiene su propio README con los detalles, y la documentación transversal (consigna y ADRs) está en [`docs`](docs).

---

<div align="center">
<sub>Hecho por el equipo <b>Discord Orbs</b> · 2026</sub>
</div>
