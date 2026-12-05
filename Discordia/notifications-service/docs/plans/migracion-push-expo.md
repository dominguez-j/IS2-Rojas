# Migración de notificaciones push a Expo

El cliente Android pasará a registrar `ExpoPushToken` y Notifications Service (NS) enviará
avisos reales únicamente por Expo. Expo seguirá entregando a Android mediante FCM. El corte
es directo en desarrollo y se acepta que los teléfonos con el APK anterior pierdan push hasta
actualizar y registrarse. iOS queda pendiente de Apple Developer y el navegador queda fuera de
este corte. Se conservan la API de instalaciones, los silencios, la revocación de sesiones y
los contratos AMQP. [API de instalaciones](../push-installations.md) · [Envío por Expo](../expo-push.md)

## Cómo ejecutar el plan

Cada fase tiene un solo flujo. Para cada tarea TDD, escribir primero una prueba que falle por
el comportamiento faltante, implementar el cambio mínimo y refactorizar con las pruebas en
verde. Si aparece otro flujo, darle una fase propia. Las tareas **bloqueantes** cierran el flujo
o habilitan un corte seguro. Las **laxas** pueden quedar pendientes al avanzar de fase.

## Fase 1. Registrar una instalación Android con Expo

### Bloqueantes

- [x] **Rojo.** Adaptar la prueba del cliente para exigir que, con permiso concedido y `projectId`
  válido, se obtenga un `ExpoPushToken` y se registre por Gateway con `platform: "android"` y
  `provider: "expo"`. Cubrir permisos denegados, renovación del token y reintento idempotente.
- [x] **Verde y refactor.** Usar `getExpoPushTokenAsync({ projectId })`, mantener el canal Android
  y la flag vigente, y obtener un token Expo actualizado cuando cambie el token nativo. Mantener
  el UUID, el `ETag`, la renovación al volver a primer plano y la cancelación al cerrar sesión.
- [x] **Verificación local.** Confirmar que el perfil `android-push` selecciona `preview` y que
  la configuración del build pasa `GOOGLE_SERVICES_JSON` a Firebase para `com.discordiamobile`.
- [x] **Verificación en EAS.** Confirmar que la clave FCM v1 está asignada al perfil Android
  de `com.discordiamobile`.
- [ ] **Verificación en dispositivo.** Instalar un APK que registre una instalación Expo con
  una sesión de prueba.

### Laxas

- [ ] Mejorar el diagnóstico local cuando falten permisos o el `projectId`. Omitir tokens de los logs.

## Fase 2. Recuperar una instalación local cuyo registro fue purgado

### Bloqueantes

- [x] **Rojo.** Probar que el cliente se recupera si NS devuelve dos `412` seguidos para el UUID
  guardado, con y sin `If-Match`. Conservar la prueba de reintento idempotente con el mismo UUID
  para el caso de una respuesta perdida.
- [x] **Verde y refactor.** Tras un `412` con versión, reintentar con el mismo UUID y sin `If-Match`.
  NS puede recrear una fila purgada en ese intento. Ante un segundo `412` con la sesión activa,
  guardar un UUID nuevo antes de hacer un único `PUT` sin `If-Match`. Ante un `409`, un error
  transitorio o una sesión cancelada, conservar el UUID. Guardar el `ETag` devuelto por el alta.

### Laxas

- [ ] Añadir un indicador de diagnóstico para el caso de recuperación en builds de prueba.

## Fase 3. Entregar un DM a una instalación Expo

### Bloqueantes

- [x] **Integración automatizada.** Probar el recorrido desde LavinMQ y PostgreSQL hasta el HTTP
  simulado de Expo. Comprobar un envío por instalación, el registro de tickets aceptados y que un
  DM silenciado no genere una solicitud HTTP. La prueba usa el `ExpoPushSender` que ya construye NS.
- [x] **Regresión.** Ejecutar la integración de canales y silencios con el Compose efímero.
- [ ] **Verificación en dispositivo.** En el entorno de prueba del corte, habilitar
  `PUSH_EXPO_ENABLED` y `PUSH_DM_SIMULATION_ENABLED`, y configurar `EXPO_ACCESS_TOKEN` si Expo
  exige autenticación. Enviar un DM real, consultar el recibo y verlo en el teléfono con el APK
  nuevo en segundo plano.

### Laxas

- [ ] Automatizar la consulta de recibos y la baja de destinos `DeviceNotRegistered`. Encapsular
  ese flujo en una fase propia si se incorpora. Al invalidar, comprobar token y versión para
  proteger instalaciones que hayan renovado el token después del envío.

## Fase 4. Retirar el registro y el envío FCM directo de NS

### Bloqueantes

- [x] **TDD de persistencia.** Preparar una base con el esquema anterior y sembrar instalaciones
  FCM y Expo. Agregar la [migración 011](../../migrations/011_retire_direct_fcm_push.sql) y la
  prueba de regresión que comprueba la purga, la conservación de las filas Expo y los arranques
  repetidos. La migración actúa sobre todos los entornos alojados en esa base.
- [x] **Contrato.** Probar que la API rechaza el registro `provider: "fcm"` y que los consumidores
  siguen entregando a Expo con la misma API y revocación de sesión.
- [x] **Implementación.** Retirar el adaptador FCM, la selección por proveedor y su configuración
  de envío. Mantener `provider: "expo"` explícito u omitido, con la semántica actual de `ETag`.
  Actualizar la documentación de configuración y de prueba Android en ambos repositorios.
- [x] **Verificación local.** Probar que la migración conserva las instalaciones Expo y que la
  reconciliación de DM conserva su binding y retira el de una cuenta con solo FCM.
- [ ] **Corte.** Preparar el APK con las fases 1 y 2. Retirar las revisiones anteriores con FCM
  habilitado antes de que arranque la revisión que trae la migración 011. NS aplica los SQL al
  arrancar. Mientras se prepara el corte, excluir la 011 de cualquier despliegue involuntario.
- [ ] **Verificación.** Confirmar que quedaron cero instalaciones FCM y que la reconciliación
  existente de NS quita los bindings de DM de las cuentas sin instalaciones activas y conserva
  los de las cuentas con Expo vigente. Verificar la reconciliación de servidores por su flujo
  existente. Mantener las filas de seguimiento de bindings para que NS pueda retirar los del broker.
- [ ] Instalar el APK nuevo en cada teléfono de prueba, comprobar el alta Expo y repetir el DM
  en segundo plano. Si falla el despliegue, corregir y volver a desplegar. Revertir solo la
  imagen de NS no recupera las filas FCM borradas.

### Laxas

- [ ] Retirar, tras verificar el corte, permisos de envío FCM que hubiera tenido la identidad
  anterior de NS y que ya no estén en uso. Conservar la cuenta de servicio asignada a Expo.
- [ ] Documentar la rotación periódica de la clave de EAS y asignar un recordatorio operativo.
