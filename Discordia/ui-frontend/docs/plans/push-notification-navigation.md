# Plan de navegación al tocar una notificación push

Fecha: 26/11/2026. Rama: `feat/JIRA-370-notificaciones-push`.
Base revisada: `2ebc33ad3a136b172dda41b5f43d17458113f981`.
El frontend oficial se integra con la base Vercel indicada por el equipo;
este plan no cambia ramas ni workflows de despliegue.

Plan preparado con `.agents/skills/frontend-implementation-plan/SKILL.md`.
Estado: pendiente de implementación. Ningún checkbox acredita código nuevo.

## Alcance y límites

Al tocar una push de DM o canal, abrir ese destino en Android, tanto con la
app abierta como en segundo plano o iniciada desde la notificación. Esperar
la restauración de sesión y la disponibilidad del navegador antes de navegar.
No navegar solo por recibir la push. Mantener el comportamiento Web Push.

Reutilizar la navegación y los repositorios actuales de Home. No agregar
endpoints, otro WebSocket, otro mecanismo de autenticación ni dependencias.
No saltar a un mensaje específico: el payload incluye `messageId`, pero
no existe en este alcance un contrato verificado para localizarlo o paginar
hasta él. No implementar iOS push como efecto secundario: hoy usa el fallback.

El problema del ID de instalación web al cambiar de cuenta es independiente:
este plan no corrige el registro ni convierte logout push en una garantía.

## Evidencia y contratos externos

| Parte | Comprobado en código | Límite o pendiente externo |
| --- | --- | --- |
| NS / Expo y Web Push | `data.version = 1`, `messageId`; DM: `scope = dm`, `conversationId`; canal: `scope = channel`, `serverId`, `channelId`. Ver `expo_push_sender.py` y `web_push_sender.py` en NS. | No incluye URL, cuenta receptora, entorno ni vencimiento del destino. No inventar esos campos ni inferir el receptor desde el autor. |
| GW | El cliente envía JWT a GW. GW autentica y los servicios propietarios autorizan recursos. | El payload es una intención de navegación, no una autorización. IAM y el corte GW/NS se verifican fuera de este plan. |
| SDK instalado | Expo SDK 57; `expo-notifications` 57.0.25 expone `addNotificationResponseReceivedListener`, `getLastNotificationResponse`, `clearLastNotificationResponse` y `DEFAULT_ACTION_IDENTIFIER`. | Verificar el arranque real con APK. Expo Go no prueba push remota Android. No instalar otra versión del SDK para resolver este flujo. |
| Home | `/home?conversationId=…` o `/home?serverId=…&channelId=…`. `HomeRoute` fija `initialLocation` con `useState`; `HomeScreen` la aplica una vez con `restoredLocationRef`. | Un segundo toque con Home montada necesita una solicitud nueva; no basta asumir que `router.push` vuelve a aplicar `initialLocation`. |
| Login | `Stack.Protected` protege Home. `afterLoginPath` solo admite invitaciones. | No ampliar `next` a URLs arbitrarias. PIN/2FA deben finalizar antes de abrir el destino. |
| Web | `public/push-service-worker.js` implementa `notificationclick`, navegación same-origin y apertura de ventana alternativa. | Probar regresión en navegador y sesión expirada. No importar TypeScript directamente en ese JS público. |

Fuentes de plataforma: [Expo SDK 57: Notifications](https://docs.expo.dev/versions/v57.0.0/sdk/notifications/)
y [manejo de notificaciones](https://docs.expo.dev/push-notifications/receiving-notifications/).
Se revisaron las declaraciones del SDK instalado, además de la documentación.

## F1 · Interpretar y validar un destino

**Problema.** El SDK entrega datos externos. Aceptar una URL o IDs ambiguos
podría abrir una ruta equivocada; NS entrega campos estructurados, no una URL.

**Propuesta.** Agregar `features/push/model/PushNavigationTarget.ts` con una
unión discriminada para DM y canal y un parser puro. Validar versión 1,
`messageId` UUID y los UUID requeridos por scope. Rechazar objetos nulos,
arrays, campos necesarios ausentes y combinaciones contradictorias de DM/canal.
Ignorar metadata adicional inocua para no acoplar el cliente a todos los campos.
Nunca ejecutar una URL, un path o un nombre de pantalla recibido en `data`.

**Aceptación.** Solo se producen destinos tipados internos válidos. No hay
I/O, navegación, logs del payload ni decisiones de autorización en el parser.

- [ ] **B · 1.1 · Pruebas del contrato.** Agregar `features/push/__tests__/PushNavigationTarget.test.ts`: DM/canal válidos con fixtures de NS, UUID inválido, versión desconocida, datos incompletos, ambigüedad y URL externa ignorada.
- [ ] **B · 1.2 · Modelo y traducción.** Implementar el parser y traducir el resultado a una solicitud interna identificada. Centralizar el armado de los parámetros de Home en la feature, sin fabricar endpoints HTTP.
- [ ] **B · 1.3 · Correspondencia con NS y web.** Contrastar los fixtures con ambos senders de NS y el service worker. Si cambia el payload externo, registrar esa dependencia fuera de los checkboxes de cliente antes de asumirla.

## F2 · Capturar el toque, restaurar sesión y consumir una sola vez

**Problema.** Un listener solo puede perder el arranque en frío. La última
respuesta del SDK también puede reaparecer y causar dos navegaciones. El
usuario puede estar restaurando sesión, completando PIN/2FA o cambiar de cuenta.

**Propuesta.** Separar captura y navegación:

- Puerto mínimo `PushNotificationResponses` en `features/push/model/`: suscribir
  respuestas, leer la inicial y limpiarla. Adaptador `.android.ts` en `data/`
  con Expo Notifications y fallback base sin import nativo para web/iOS.
- `usePushNotificationNavigation` en `viewmodel/` y estado de solicitud pendiente
  en un provider de la feature. Componer en `_layout.tsx`, dentro de
  `AuthProvider` y `ToastProvider`, fuera del Stack protegido. El hook se monta
  antes del retorno de carga de `RootNavigator` y no depende de estar autenticado.
- Suscribir antes de leer la respuesta inicial. Aceptar solo el toque estándar
  (`DEFAULT_ACTION_IDENTIFIER`), no la mera recepción. Deducir duplicados por
  identificador nativo/acción y `messageId` dentro de la sesión de navegación.
  No registrar títulos, cuerpo ni tokens.
- Conservar una sola intención pendiente: el último toque distinto reemplaza al
  anterior. Copiar el destino validado a memoria y limpiar la última respuesta
  del SDK sin borrar una respuesta más nueva recibida durante ese proceso.
  El fallo de limpieza no autoriza repetir una intención ya consumida.
- Esperar sesión autenticada y router listo. La cola vive en memoria; no guardar
  JWT ni contenidos en almacenamiento. Usar diez minutos desde el toque como
  límite UX local del pendiente, sin atribuirle una garantía del backend.

Si la intención entró con A autenticado, asociarla a A y a la generación local
de sesión. Al expirar la sesión, cancelar I/O y permitir continuar únicamente
si A vuelve a autenticarse dentro del plazo. Logout explícito, cambio a B o
desmontaje definitivo descartan el pendiente y cancelan su trabajo. Si el toque
entró sin sesión conocida, conservarlo durante el login y resolver con la
cuenta que el usuario elija, comprobando acceso mediante los servicios actuales.
El payload no permite demostrar que esa cuenta fuera la receptora original;
no cambiar de cuenta automáticamente ni afirmar esa garantía.

No ampliar `afterLoginPath`: Home se abre por el flujo normal tras autenticarse
y el provider entrega después la intención. Mantener el manejo de
`oauthredirect` en `+native-intent.tsx`.

**Aceptación.** Arranque en frío y app abierta procesan cada toque una sola vez.
Una intención vieja no reaparece al refrescar, volver a foreground o entrar con B.

- [ ] **B · 2.1 · Pruebas del ciclo.** Agregar tests del ViewModel/puerto para respuesta inicial, toque posterior, duplicado inicial/listener, acciones no soportadas, datos inválidos, último toque prevalente y limpieza fallida.
- [ ] **B · 2.2 · Pruebas de sesión.** Cubrir loading → autenticado, login con PIN/2FA, expiración y reingreso de A, logout, cambio a B y vencimiento del pendiente. Verificar cancelación de respuestas tardías y ausencia de replay al remontar.
- [ ] **B · 2.3 · Adaptador y composición.** Implementar el puerto, adaptador Android, fallback y provider/hook. Inyectar dependencias en `_layout.tsx`; no mezclar escucha del toque con `usePushRegistration` ni con `ApiClient`.
- [ ] **B · 2.4 · Estado acotado.** Limitar y limpiar las claves de deduplicación por ciclo de sesión; no mantener un historial ilimitado de notificaciones. Probar que el listener se retira al desmontar y que recibir una push no navega por sí mismo.

## F3 · Aplicar la intención sobre Home y resolver el acceso

**Problema.** Home ya puede estar montada. Forzar su remount para reutilizar
`initialLocation` puede perder borradores y desmontar `VoiceProvider`. Tampoco
alcanza con asignar un ID si la conversación todavía no cargó o ya no es accesible.

**Propuesta.** Extender `app/home.tsx` y `HomeScreen` con una solicitud externa
identificada y confirmación de manejo, independiente de `initialLocation`.
Mantener la restauración inicial de URL y evitar el bucle con `onLocationChange`
y `router.setParams`. Aplicar una intención nueva sobre Home ya montada, sin
recrear sus providers ni su repositorio de voz. Si hay una pantalla modal, volver
a Home con el mecanismo existente del Stack sin apilar copias de Home.

Reutilizar `serverWorkspace.selectServerChannel`, `serverWorkspace.selectHome`,
`directMessages.setActiveConversationId` y los helpers de layout de selección.
Para DM, esperar y resolver la conversación mediante
`useDirectMessagesViewModel`, `shared/hooks/useDirectMessages.ts` y
`HttpDirectMessageRepository`; no fabricar una conversación ni un destinatario
cuando no aparece en los datos autorizados. Para canal, reutilizar
`useServerWorkspaceViewModel`/`useServerViewModel` y sus repositorios HTTP para
cargar servidor/canal y tratar denegaciones o baja. Las consultas viajan por GW.

Cancelar la resolución si llega otro toque o cambia la sesión. No confirmar
éxito solo por cambiar la URL. Confirmar manejo al seleccionar el destino o
cerrar el intento con un resultado terminal, conservando la deduplicación.
Las selecciones manuales mantienen su comportamiento actual de voz y borradores.

**Aceptación.** Un toque a un DM mientras se ve un servidor abre ese DM, y un
toque a otro canal cambia el canal aun con Home montada. No se muestran mensajes
cacheados de otra cuenta ni se considera la push un permiso de lectura.

- [ ] **B · 3.1 · Pruebas de destinos y Home caliente.** Extender `HomeScreen.test.tsx` y agregar pruebas de composición de ruta: DM desde servidor, canal desde DM, dos toques sucesivos, destino ya activo, URL sincronizada y providers conservados. No eliminar la protección de una sola restauración inicial sin reemplazarla por consumo explícito de solicitudes.
- [ ] **B · 3.2 · Pruebas de resolución y errores.** Cubrir carga tardía de conversaciones, canal de otro servidor, expulsión, borrado, 403/404, caída transitoria, cambio de cuenta y respuesta tardía tras reemplazar la intención. Usar contratos y errores reales de repositorios, sin inventar códigos de backend.
- [ ] **B · 3.3 · Selección y confirmación.** Conectar provider → ruta → ViewModels, conservando la selección manual y la URL. Aplicar una intención solo después de tener sesión y datos suficientes; no forzar un remount como solución.
- [ ] **B · 3.4 · Feedback accesible.** Mantener los estados de carga existentes. Ante destino inaccesible, volver a una ubicación segura y mostrar «Esta conversación ya no está disponible». Ante fallo transitorio, mostrar «No se pudo abrir la notificación. Intentá nuevamente» y ofrecer reintento accesible con `SecondaryButton` en el estado de error existente. El reintento es explícito, limitado al destino vigente y cancelable; no añadir un loop automático.

Usar `ToastProvider`/`useToast` cuando el aviso no necesita acción y los estados
de error existentes para el reintento. Reutilizar `colors.textPrimary`,
`colors.textMuted`, `colors.danger`, `colors.accent`, `spacing` y
`minTouchTarget` del design system. Mantener texto legible y anuncio por lector
de pantalla, foco visible/teclado en web y alternativa táctil en Android.
No abrir el teclado del compositor automáticamente al seleccionar el destino.
Si hace falta una superficie nueva, aplicar primero la skill de diseño del repo.

## F4 · Regresión universal y verificación en dispositivo

**Problema.** Los dobles del SDK no prueban que Android entregue la respuesta
inicial, ni que el toque encuentre sesión y router listos en una APK real.

**Propuesta.** Mantener el service worker web y el registro push existentes.
Verificar fixtures de navegación equivalentes en web y Android y después una
APK real del perfil `android-push`, con backend de prueba coordinado.

- [ ] **B · 4.1 · Regresión web.** Verificar `notificationclick`: ventana controlada, ventana no controlada, apertura alternativa, DM y canal, sesión restaurada y ausencia de navegación a un origen externo. No introducir imports de Expo Notifications en bundles web. Probar también que no se rompió el regreso desde invitaciones ni OAuth.
- [ ] **B · 4.2 · Calidad.** Ejecutar Node 22: `npm run typecheck`, `npm run lint`, `npm run test`, `npm run format:check` y `npm run build:static` por los cambios de routing/plataforma. Registrar resultados y cualquier warning previo por separado; no marcar pruebas manuales a partir de mocks.
- [ ] **B · 4.3 · Matriz APK.** Tocar DM y canal con app abierta, en segundo plano y terminada; probar el doble evento inicial/listener, dos toques rápidos, sesión vencida, login/PIN/2FA, logout/cambio de cuenta, destino eliminado, permiso retirado, red caída y un caso durante una llamada de voz. Distinguir app terminada de force-stop del sistema y usar una build instalada con las credenciales push de prueba.
- [ ] **B · 4.4 · Documentación y evidencia.** Actualizar `docs/android-push.md` y `docs/web-push.md` con pasos, estados esperados y resultado real de la matriz. Registrar versiones de app/backend y dispositivo; nunca tokens, contenido ni credenciales. Confirmar que la prueba apuntó al GW oficial del entorno elegido.
- [ ] **NB · 4.5 · iOS.** Evaluar captura y navegación iOS cuando se acuerde su registro push y exista build/dispositivo para verificarlo. El fallback actual no acredita esa plataforma y no bloquea el alcance Android/web.
- [ ] **NB · 4.6 · Posicionar el mensaje.** Evaluar apertura sobre `messageId` solo tras acordar búsqueda/paginación con MS. Por ahora se abre la conversación o canal, sin prometer scroll al mensaje.

## Cómo retomar

Primera tarea concreta: **B · 1.1**, fixtures y pruebas del parser con el payload
actual de NS. Seguir F1 → F2 → F3 → F4. La captura se implementa antes de
conectar el cambio de selección. No dar por cerrado el flujo sin Home caliente
y la prueba de arranque en frío en APK.

La revisión previa del frontend tuvo 211 suites y 1.777 tests aprobados,
incluidos 39 de push, y typecheck aprobado; lint tuvo seis warnings fuera de
push. Es evidencia del estado previo, no de este plan sin implementar.
