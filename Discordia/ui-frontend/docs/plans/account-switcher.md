# Plan de implementación del selector de cuentas y push por instalación

Fecha: 26/11/2026. Rama objetivo: feat/JIRA-384-manejar-multiples-cuentas.
Preparado con `frontend-implementation-plan` y `frontend-design-system`.
Estado: F1 y F2 implementadas y verificadas localmente. **B** bloquea la entrega de su fase y **NB** puede completarse después.

## Alcance y límites

En web y nativo, el usuario puede agregar cuentas, alternar entre ellas, cerrar una en esta instalación y recuperar una sesión vencida sin afectar las demás. Si hay permiso push, cada cuenta puede recibir avisos en web y Android con su propio estado y vencimiento. El dispositivo respeta una pausa local para esa cuenta. El toque abre el DM o canal desde la cuenta destinataria. iOS entra en el selector y conserva su flujo push actual.

GW verifica identidad, administra la instalación, el cupo y el estado de sus sesiones. NS administra suscripciones, preferencias y vigencias push. El frontend conserva la selección y el estado de UI. El envío de push en Azure depende de verificar los permisos de invocación de NS y la limpieza de cabeceras en GW.

## Evidencia y contratos externos

| Parte | Verificado en la rama | Requisito para habilitar |
| --- | --- | --- |
| GW y autenticación | `AuthProvider.tsx` mantiene un usuario. `ApiClient.ts` comparte una promesa de refresh. Web usa la cookie de refresh del GW y nativo guarda tokens con SecureStore. | Nuevo contrato en `gateway/docs/plans/selector-de-cuentas-por-instalacion.md`. Disponibilidad del selector independiente de push multicuenta. |
| Proxy web | Los clientes usan `packages/api-client/src/endpoints.ts` y el proxy de Vercel para las rutas `/api/v1/auth/**`. | Verificar el paso de `Set-Cookie`, cookie en el path de auth, same-origin y `credentials` en la URL oficial. |
| NS y registro | Los registros web y Android comparten `registerInstallation.ts`. Web deriva su clave de almacenamiento del username. La suscripción física tiene un único dueño en NS. | NS separa destino físico y vínculo por cuenta, mantiene ETag y pausa por vínculo y permite rotar el destino sin renovar la vigencia de las cuentas inactivas. Activar tras probar migración de datos anteriores. |
| NS y destinatario | Los payloads actuales incluyen IDs de DM/canal y del mensaje. | Publicar `recipientUsername` canónico y, si está disponible, `recipientAlias` público. Acordar versión y convivencia con payloads anteriores. |
| Navegación | Web tiene `notificationclick` en el service worker. Android tiene registro y renovación. | Reutilizar el [plan de navegación push](push-notification-navigation.md) para arranque frío, respuesta con la app abierta y Home ya montada. La selección por destinatario se suma en F4. |

Enviar `X-Client: web` o `X-Client: native` a las rutas del selector y omitir `Authorization`. El contrato usa `POST /api/v1/auth/device` para crear o reutilizar explícitamente la instalación. En esa misma base, `GET /accounts` devuelve `accountLimit`, `username` y `sessionState` (`ready`, `reauth_required`, `removing`). `POST /accounts/login`, `/accounts/google`, `/accounts/two-factor` y `/accounts/pin` agregan o reautentican al completar identidad. `POST /accounts/{username}/refresh` devuelve un JWT de esa cuenta. `DELETE /accounts/{username}` confirma la desvinculación con `204`. Web deja que el navegador envíe la cookie `HttpOnly`; nativo guarda una credencial opaca de instalación en SecureStore y la envía como `X-Discordia-Device-Session` solo a las rutas nuevas de auth.

| Respuesta | Tratamiento en el frontend |
| --- | --- |
| `401 device_session_required` | Marcar la instalación como inaccesible y ofrecer iniciar sesión para crear un contexto nuevo. La lista anterior, si sigue en memoria, pierde validez. |
| `401 reauth_required` | Conservar la cuenta vinculada. Pedir login únicamente si se selecciona. Al volver del login, verificar la cuenta devuelta. |
| `404 account_not_linked` | Actualizar la lista desde GW. Agregar de nuevo únicamente mediante una acción explícita con login. |
| `403 account_identity_mismatch` | Mantener la cuenta previa y pedir iniciar sesión con la identidad esperada. |
| `409 account_limit_reached` | Mostrar el límite del GW y ofrecer quitar una cuenta. Actualizar la lista para reflejar cambios de otra pestaña. |
| `503` o error de red | Mantener la última lista confirmada como temporalmente desactualizada. Ofrecer reintentar y conservar el último contexto activo si sigue autorizado. |

## F1 · Restaurar una instalación y sus sesiones

**Problema.** La selección, el cliente HTTP y la renovación dan por hecho que hay una sola cuenta.

**Propuesta.** Modelar la instalación y la cuenta activa en `packages/auth/src/AuthContext.ts` y `AuthProvider.tsx`. Registrar las rutas en `packages/api-client/src/endpoints.ts` y coordinar su uso en `ApiClient.ts` y `TokenStore.ts`. Mantener las variantes existentes de `tokenStorage.web.ts` y `tokenStorage.native.ts`. En el modo nuevo, la credencial opaca vive en la cookie o SecureStore y los JWT viven en memoria. La última cuenta elegida se puede recordar como preferencia local, sujeta a la lista que devuelve GW.

Solicitar la lista al arrancar. Si la última cuenta sigue vinculada y lista, pedir su JWT y restaurarla. Si necesita reautenticación, mostrar el selector con esa fila marcada. Mientras la app esté en uso, la cuenta activa sigue el refresh normal y las inactivas se consultan solo al seleccionarlas. En cada petición autenticada, capturar la cuenta y la versión de selección de origen. Descartar resultados tardíos de un contexto reemplazado y acotar el refresh compartido a ese mismo contexto.

**Aceptación.** Con A activa y B guardada, recargar restaura solo A. Si se pierde Redis, las filas siguen visibles y piden login al seleccionarlas. Una caída temporal y una cookie inválida tienen estados distintos. Una respuesta tardía de A nunca cambia la identidad de una petición de B.

- [x] **B · 1.1 · Pruebas.** Se agregaron 10 casos en `DeviceAccounts.test.tsx`, `DeviceInstallationStorage.test.ts` y `DeviceSession.test.ts`. Cubren restauración, credencial inválida, pérdida de sesión, fallo transitorio, alta explícita, almacenamiento por plataforma y aislamiento de refresh.
- [x] **B · 1.2 · Contrato y almacenamiento.** Incorporados los DTO y las rutas HTTP del selector. El JWT queda en memoria, la cookie web queda a cargo del navegador y nativo guarda la credencial en SecureStore. El flag `EXPO_PUBLIC_ACCOUNT_SWITCHER_ENABLED` mantiene el modo legado por defecto.
- [x] **B · 1.3 · Ciclo de sesión.** `AuthProvider` restaura solo la cuenta elegida y los formularios actuales usan las rutas nuevas en una build con el flag habilitado. `ApiClient` acota el refresh y las respuestas a la sesión que los inició. Las sesiones del selector mantienen suspendido el registro push legado.

`npm run check` pasó con 214 suites y 1.787 pruebas. La interacción del selector y la transición entre cuentas se verifican en F2.

## F2 · Agregar, cambiar y quitar cuentas

**Problema.** Cambiar de identidad con el árbol autenticado montado puede mostrar datos o ejecutar acciones de la sesión anterior.

**Propuesta.** Ofrecer «Cambiar de cuenta» en `apps/client/src/features/profile/view/UserProfileModal.tsx`. Mantener el selector en una feature del cliente y reutilizar `FormModal`, `CustomScroll`, los botones, tokens semánticos y feedback de `@discordia/design-system`. Mostrar alias si ya está disponible, username como identificador, estado de sesión, opción de quitar y cupo devuelto por GW. Incluir foco de teclado, estado seleccionado para lector de pantalla y objetivos táctiles del sistema. Verificar modal con texto largo, pantalla chica y escritorio.

Mantener A hasta confirmar la sesión de B. Si hace falta, continuar contraseña, Google, PIN o 2FA con `expectedUsername`. Cancelar deja A activa. Al confirmar el cambio, limpiar o particionar peticiones, WebSocket, datos, borradores y navegación por cuenta en `apps/client/src/app/_layout.tsx`, `home.tsx` y los providers de Home. La intención más reciente gana si se eligen varias cuentas. Solo «Agregar cuenta» puede crear un vínculo nuevo. Quitar actúa sobre la instalación actual, espera `204` y vuelve a la selección si se quitó la cuenta activa. Una fila `removing` informa que la operación está pendiente.

**Aceptación.** A y B se alternan sin contraseña mientras puedan renovarse. Una sexta cuenta recibe el límite real de GW. Quitar B conserva A y las demás instalaciones de B. Cualquier respuesta o evento iniciado con A queda aislado al abrir B.

- [x] **B · 2.1 · Pruebas.** Los casos nuevos cubren cupo devuelto por GW, reautenticación con el username esperado, Google, PIN y 2FA, cancelación, elección concurrente, retiro y respuestas tardías.
- [x] **B · 2.2 · Flujo y vistas.** El perfil abre el selector y Bienvenida vuelve a mostrarlo si hay cuentas guardadas. El selector reutiliza las pantallas de login, PIN y 2FA. Confirma el retiro explícito después de recibir el `204` y conserva la fila ante un fallo.
- [x] **B · 2.3 · Aislamiento.** Cada sesión del árbol autenticado usa su propio cliente HTTP. Las vistas, borradores y realtime se remontan al cambiar de sesión. Las cachés privadas conservan su partición por username. Se verificó la apertura desde un DM y desde un canal y la salida a Home sin la ubicación anterior.
- [ ] **NB · 2.4 · Verificación con dispositivos.** Revisar foco, lectura de estado y layouts de la vista en web, Android e iOS con un despliegue de pruebas.

`npm run check` pasó con 216 suites y 1.803 pruebas, 16 agregadas en F2. El
export web pasó con el flag habilitado. La cobertura focalizada de líneas fue
81,92 % entre el cliente HTTP, el hook y la vista del selector. El registro push
para sesiones del selector depende del contrato de NS de F3.

## F3 · Registrar y pausar push por cuenta

**Problema.** Dos cuentas del mismo navegador reutilizan una suscripción física, mientras NS hoy la admite en un único registro. Un logout perdido deja el registro anterior y el segundo recibe `409`.

**Propuesta.** En `features/push/data/webPushRegistration.web.ts`, `androidPushRegistration.android.ts` y `registerInstallation.ts`, separar la identidad física estable por instalación y entorno de la asociación por username. Guardar un ETag por asociación. Ante `412`, leer y reconciliar solamente la asociación de la cuenta autenticada antes de un reintento acotado. Un `409` estable se trata según el contrato de NS sin tomar posesión de otra cuenta. Probar reconciliación de registros anteriores y rotación de suscripción con NS antes de activar.

Los hooks `usePushRegistration.web.ts` y `usePushRegistration.android.ts` registran o renuevan solo la cuenta activa, tras autorización de plataforma y cerca del vencimiento. Los 15 días se cuentan desde la última renovación aceptada por NS. Cuando la cuenta vuelve tras el vencimiento, recuperar su asociación con el estado de pausa acordado. Usar el control de instalación del perfil para pausar esa cuenta en este dispositivo. Los silencios de un DM o canal se siguen gestionando con `PushMuteProvider`. Al quitar una cuenta, GW revoca su sesión y NS usa el `sid` afectado para retirar el vínculo correspondiente. Verificar la entrega de ese evento o la reconciliación acordada antes de activar esta fase. El toque, la lista de cuentas y la validez del refresh no prolongan por sí solos el lease de push.

Al mostrar una push, usar el alias público si está presente y el username como respaldo. Agrupar con el username canónico y el entorno, conservando avisos individuales cuando la plataforma tenga agrupación. Verificar el comportamiento alternativo en las plataformas que no la exponen. La credencial de plataforma nunca se usa para identificar cuál cuenta debe abrirse.

**Aceptación.** A y B reciben avisos por el mismo destino físico con identidad correcta. Pausar o quitar A conserva B y sus ETags. Tras el último lease de B vencido, B puede seguir en el selector con sesión renovable. Si la suscripción física gira, se aplica el contrato de NS sin prolongar las cuentas inactivas.

- [x] **B · 3.1 · Pruebas del cliente.** Cubrir un destino compartido por A/B, aislamiento de pausa, rotación, `412`, `409`, vencimiento y respuestas tardías.
- [x] **B · 3.2 · Flujo del cliente con contrato simulado.** Separar el identificador físico del navegador o Android de la asociación, sincronizar solamente la cuenta activa y permitir pausarla desde el perfil. El repositorio simulado conserva ETags y vencimientos en memoria. La identidad física persiste en localStorage o SecureStore, por entorno y Gateway.
- [x] **B · 3.3 · Presentación web.** Mostrar alias público o username y distinguir avisos por entorno, destinatario y mensaje. En web el `tag` reemplaza avisos iguales y no crea grupos visuales. El toque multicuenta abre Home hasta F4.
- [x] **B · 3.4 · Adaptador HTTP.** Conectar las rutas de destino y asociación al cliente de la cuenta activa. Habilitar por build tras el corte de NS con `EXPO_PUBLIC_ACCOUNT_PUSH_ENABLED=true`.
- [ ] **B · 3.5 · Entrega real.** Verificar en web y Android el payload con la etiqueta del destinatario, la revocación por `sid` y la entrega de dos cuentas. Para Android, comprobar el título que muestra el sistema en segundo plano y la agrupación disponible sin reemplazar avisos.

Para ejecutar la simulación, arrancar una build de desarrollo con
`EXPO_PUBLIC_ACCOUNT_SWITCHER_ENABLED=true`,
`EXPO_PUBLIC_ACCOUNT_PUSH_SIMULATION_ENABLED=true` y habilitar Web Push
con su clave VAPID o habilitar Android Push. Vincular dos cuentas en el mismo
cliente, conceder el permiso y abrir el perfil de cada una. Pausar A, cambiar a B
y verificar que sigue habilitada. Volver a A y comprobar que conserva su pausa.
La simulación no entrega avisos. Al reiniciar la app se reinicia el repositorio
simulado y se conserva el identificador físico local.

## F4 · Abrir el destino con la cuenta receptora

**Problema.** El usuario puede tocar una push de B mientras usa A o después de que venció la sesión de B.

**Propuesta.** Aplicar el [plan de navegación push](push-notification-navigation.md) y extender el ingreso web desde `apps/client/public/push-service-worker.js`. Guardar temporalmente ruta validada y `recipientUsername` como una intención. Esperar a que Auth y Home estén listos, resolver o reautenticar la cuenta exacta y aplicar una vez el DM/canal. Si se canceló, se removió la cuenta o se seleccionó otra intención, descartar la pendiente. Si el vínculo ya no existe, ofrecer volver al selector y un alta explícita. El service worker solo transfiere la intención same-origin. El servicio dueño del DM/canal todavía decide si la cuenta elegida puede acceder.

Los payloads legados se manejan según el plan original mientras solo haya una cuenta. Con varias y destinatario desconocido, abrir la app sin dirigir a un DM/canal. Rechazar URLs externas o destinos incompletos. Probar en web y Android con app abierta, en segundo plano y arranque frío.

**Aceptación.** Tocar un aviso de B con A activa abre el destino con B. Si B requiere login, espera a que finalice y verifica el resultado. Dos toques consecutivos funcionan con Home montada y una intención antigua nunca cambia de cuenta más tarde.

- [ ] **B · 4.1 · Pruebas primero.** Cubrir payload anterior y nuevo, arranque frío, app abierta, cuenta no vinculada, login de otra cuenta, cancelación y toques consecutivos.
- [ ] **B · 4.2 · Entrada e intención.** Implementar el flujo compartido en la navegación del cliente y conectar los adaptadores web/Android previstos. Verificar que los errores de autorización se muestran bajo el usuario correcto.

## F5 · Validar el flujo completo y activar por etapas

**Problema.** El selector puede estar listo antes que el modelo multicuenta de NS. Una activación indiscriminada conserva el conflicto de suscripción del registro anterior.

**Propuesta.** Activar primero el selector con GW compatible. Hasta completar NS, mantener los registros push existentes y suspender el alta o renovación del registro legado para instalaciones del modo nuevo. Habilitar registro y navegación multicuenta juntos cuando estén disponibles la migración, los payloads y el control de invocación. Para revertir, apagar primero el registro nuevo, conservar la compatibilidad de payload y coordinar con GW la vida de los JWT vinculados. Mantener visibles las cuentas durante la transición y documentar cuándo pedir login al volver al modo legado.

**Aceptación.** Verificar de punta a punta en un ambiente aislado con dos perfiles de navegador y una instalación Android. Probar cinco altas y una rechazada, selección después de refresh vencido, pérdida de Redis, retiro confirmado, pausa por cuenta/dispositivo y ambos plazos de sesión y push. Incluir recuperación de un `503`, cambio tardío de pestaña y navegación a DM y canal.

- [ ] **B · 5.1 · Verificación.** Ejecutar `npm run check`, que incluye typecheck, lint, formato y suites. Probar Web Push con el proxy oficial de Vercel en un ambiente autorizado y Android con APK, como indica el plan de navegación.
- [ ] **B · 5.2 · Activación.** Sincronizar el flag del selector con GW y el de push multicuenta con GW/NS. Registrar evidencia de las precondiciones, métricas de fallos por operación y el procedimiento de rollback. Documentar cuándo se requiere reautenticar.

## Orden de implementación

GW F1–F3 habilita frontend F1–F2 en paralelo con la base de navegación Android. Una vez acordados y desplegados los cambios de NS en un entorno de prueba, frontend F3–F4 integra el destino y la identidad. Luego GW F4 y frontend F5 verifican despliegue, permisos y reversión. La publicación de push multicuenta queda condicionada a las verificaciones de NS.
