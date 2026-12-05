# Prueba de push en Android

El push de Android está habilitado por defecto. El perfil EAS `apk` genera
un APK con el paquete `com.discordiamobile` en el proyecto Expo existente.
Configurá `EXPO_PUBLIC_ANDROID_PUSH_ENABLED=false` al compilar para desactivarlo.

1. Configurar en Firebase la app Android `com.discordiamobile`. Cargar su
   `google-services.json` en el entorno EAS `preview` como variable de tipo
   archivo `GOOGLE_SERVICES_JSON`. Para un build local, se puede usar
   `apps/client/google-services.json`, ignorado por Git.
2. Asociar la clave de cuenta de servicio FCM v1 al paquete `com.discordiamobile`
   en las credenciales Android de EAS. En el NS del entorno de prueba, habilitar
   `PUSH_EXPO_ENABLED` y los consumidores correspondientes. Si Expo exige
   autenticación del servidor, configurar `EXPO_ACCESS_TOKEN` en NS.
3. Desde `apps/client`, ejecutar:

   ```bash
   npx eas-cli build --platform android --profile apk
   ```

4. Instalar la APK, iniciar sesión y aceptar el permiso de notificaciones. La app
   obtiene un `ExpoPushToken` y registra `platform: "android"` y
   `provider: "expo"` en NS a través del Gateway.
5. Desde otra cuenta, enviar un DM y un mensaje a un canal que pueda leer la
   cuenta del teléfono. Verificar la recepción con la app en segundo plano y
   cerrada.

## Silencios de notificaciones push

Los controles de silencio están habilitados por defecto en todos los perfiles
y funcionan sin una instalación push. Usá `EXPO_PUBLIC_PUSH_MUTES_ENABLED=false`
al compilar para ocultarlos.

- **Servidor.** Abrí el menú junto al nombre del servidor y elegí
  **Notificaciones del servidor**.
- **Canal de texto.** Tocá el icono de silencio junto al canal.
- **DM.** Tocá el icono de silencio en el encabezado de la conversación.
  NS guarda la preferencia para el usuario de esa conversación.

Confirmá primero que llega una push desde ese destino. Aplicá un silencio,
volvé a segundo plano y pedí otro mensaje desde la misma cuenta emisora.
Volvé a abrir el control para reactivar las notificaciones y repetir la prueba.

El cliente reutiliza el UUID y el ETag guardados por proyecto Expo y URL del
Gateway al actualizar una instalación existente a Expo. Repite el registro al
volver a primer plano y obtiene un nuevo token Expo cuando cambia el token nativo. El cierre de sesión usa la
revocación de Gateway y NS. La flag habilita el registro únicamente en Android.

- [Configuración de Expo Push](https://docs.expo.dev/push-notifications/push-notifications-setup/)
- [Variables de archivo en EAS](https://docs.expo.dev/eas/environment-variables/manage/#secrets-and-file-variables)
