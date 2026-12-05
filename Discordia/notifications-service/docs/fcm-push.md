# Firebase Cloud Messaging directo para Android

Esta página describe la configuración histórica. El despliegue actual envía push mediante
[Expo](expo-push.md). Para retirar una revisión anterior, seguir el
[plan de migración](plans/migracion-push-expo.md).

NS elige el proveedor de cada instalación y envía a FCM HTTP v1 cuando el
registro indica `provider: "fcm"`. El envío usa la identidad de servicio de
Cloud Run. NS obtiene un token OAuth temporal del servidor de metadatos y lo
renueva antes de que venza. [Identidad de Cloud Run](https://docs.cloud.google.com/run/docs/securing/service-identity) · [FCM HTTP v1](https://firebase.google.com/docs/cloud-messaging/send/v1-api)

## Habilitación en Cloud Run

1. Habilitar Firebase Cloud Messaging API y otorgar a la cuenta de servicio de
   NS el rol `roles/firebasecloudmessaging.admin` en el proyecto Firebase de Android.
   Si NS usa una cuenta de otro proyecto, seguir la
   [configuración entre proyectos](https://firebase.google.com/docs/cloud-messaging/send/v1-api#authorize-with-a-service-account-from-a-different-project).
2. Desplegar NS con `PUSH_FCM_ENABLED=false`. La migración asigna el proveedor
   `expo` a las instalaciones existentes. Esperar a que las revisiones anteriores
   dejen de consumir eventos antes de habilitar el registro de tokens FCM.
3. Configurar `FCM_PROJECT_ID` con el ID del proyecto Firebase y habilitar
   `PUSH_FCM_ENABLED=true`. Usar `PUSH_DM_SIMULATION_ENABLED` y
   `PUSH_CHANNEL_SIMULATION_ENABLED` para habilitar los consumidores respectivos.
   El nombre histórico de esas flags se conserva para los despliegues existentes.

| Variable | Predeterminado | Uso |
| --- | --- | --- |
| `PUSH_FCM_ENABLED` | `false` | Habilita registro Android FCM y envío real a FCM |
| `FCM_PROJECT_ID` | Vacío | Requerido cuando se habilita FCM |
| `FCM_PUSH_SHOW_PREVIEW` | `false` | Muestra `contentSlice` en el cuerpo |
| `FCM_PUSH_TIMEOUT_SECONDS` | `5` | Tiempo total por intento |
| `FCM_PUSH_CONCURRENCY` | `4` | Límite de solicitudes simultáneas por proceso |

## Comportamiento y prueba

El envío es best effort. El payload incluye título y cuerpo visibles en el
canal de Android `default`, y datos de navegación para DM o canal. La aceptación
por FCM indica que recibió la solicitud. La entrega en el teléfono se verifica
con una APK configurada para registrar su token FCM.

Un `UNREGISTERED` confirmado por FCM desactiva únicamente la versión de
instalación que se intentó usar. Un token renovado durante el envío conserva su
registro. Los fallos de permisos, transporte y cuota conservan el registro.
El backend omite tokens, credenciales y contenido de sus logs.
[Códigos de error de FCM](https://firebase.google.com/docs/cloud-messaging/error-codes)
