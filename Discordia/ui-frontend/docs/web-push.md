# Notificaciones Web Push

La Web UI registra un service worker y una suscripción Push API después de que el usuario
presiona **Activar notificaciones**. Si el permiso ya está concedido, renueva silenciosamente la
instalación al restaurar la sesión.

## Configuración

La misma pareja VAPID debe configurarse en ambos extremos:

- GitHub Actions (workflow de Vercel): variable `WEB_PUSH_VAPID_PUBLIC_KEY`.
- Notifications Service: `PUSH_WEB_ENABLED=true`, `WEB_PUSH_VAPID_PRIVATE_KEY` y
  `WEB_PUSH_VAPID_SUBJECT=mailto:...`.

La clave privada pertenece a Secret Manager y nunca debe agregarse al repositorio. La clave
pública se incluye en el bundle del navegador. El frontend debe servirse por HTTPS; en desarrollo,
los navegadores también permiten service workers en `localhost`.

## Flujo

1. El navegador registra `/push-service-worker.js`.
2. `PushManager.subscribe` crea la suscripción usando la clave pública VAPID.
3. La Web UI registra `platform: web`, `provider: webpush` mediante Gateway.
4. Notifications Service cifra y firma el mensaje con la clave privada VAPID.
5. El service worker muestra el aviso y abre el servidor, canal o DM al hacer clic.

Una respuesta `404` o `410` del proveedor invalida solamente la versión de la instalación que
falló, por lo que una renovación concurrente no pierde la suscripción nueva.
