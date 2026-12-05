# Selector de cuentas y notificaciones push por dispositivo

JIRA-384 · Referencia funcional del frontend hasta F3. Los flujos describen
una instalación con Gateway (GW) y Notifications Service (NS) compatibles con
múltiples cuentas. El [plan de implementación](plans/account-switcher.md)
registra el estado de la integración y las fases siguientes.

## Instalación y sesiones guardadas

GW administra las cuentas vinculadas a la instalación y devuelve su cupo.
En web, el navegador presenta la cookie `HttpOnly` de instalación al llamar
a las rutas nuevas de autenticación. En nativo, el cliente guarda la credencial
opaca en SecureStore. Una vez elegida la cuenta, el JWT activo se mantiene en
memoria y autentica las peticiones a GW.

1. Al arrancar, el frontend pide a GW la lista vigente. Si la última cuenta
   seleccionada sigue vinculada y puede renovar su sesión, entra directamente
   con esa cuenta. Si requiere login, el selector conserva su fila.
2. Desde el perfil se puede agregar otra cuenta. La vinculación se confirma
   al completar la autenticación, incluido el segundo factor cuando corresponda.
   Si se alcanza el cupo, el selector muestra el límite devuelto por GW y
   permite quitar una cuenta para liberar un lugar.
3. Al cambiar de A a B, el cliente pide el JWT de B. Si su sesión venció o se
   revocó, pide autenticar a B y verifica que el login corresponda a esa cuenta.
   Hasta confirmar el cambio, A sigue activa. Cancelar conserva A.
4. Con B confirmada, las vistas, el cliente HTTP y la conexión en tiempo real
   pasan a su contexto. Una respuesta tardía de A queda descartada. Solo se
   refresca la sesión activa durante el uso normal. Las demás se revisan al
   seleccionarlas.

Una pérdida de las sesiones en Redis puede dejar las cuentas todavía visibles
como vinculadas, pero con login pendiente. Si la credencial de instalación
vence o se pierde, GW exige crear una instalación y volver a vincular las
cuentas. Ante un fallo transitorio de red o GW, se conserva la última lista
confirmada para reintentar.

## Registro y recepción de push

El destino físico representa una suscripción Web Push o un token Android.
El frontend conserva un identificador físico por entorno y URL de GW en
`localStorage` o SecureStore. En web, la identidad de la suscripción es su
endpoint canónico. En NS, cada cuenta tiene una asociación independiente con
ese destino, con su propio ETag, estado de pausa y vencimiento.

1. Al entrar con A, el frontend verifica el permiso de la plataforma. Si
   requiere autorización, la solicita al elegir «Activar». Con permiso
   concedido, obtiene la suscripción existente o crea una y sincroniza
   la asociación de A a través de GW.
2. Al seleccionar B, el cliente reutiliza el mismo destino y registra la
   asociación de B con su sesión. A y B pueden recibir avisos en ese dispositivo
   aunque solo una esté activa en la app.
3. Al volver a una cuenta, refrescar su sesión o retomar la app, el frontend
   verifica su asociación. Renueva cuando le queda un día o menos, o si venció,
   siempre que no esté pausada. Los 15 días se cuentan desde la última
   renovación aceptada por NS. Una cuenta guardada puede dejar de recibir
   avisos aunque todavía conserve una sesión renovable.
4. Si gira el token de plataforma, se actualiza el destino físico. Las
   asociaciones de las demás cuentas conservan su pausa, ETag y vencimiento.
   Ante un `412`, el cliente relee solo la asociación de la cuenta activa y
   reintenta una vez si el cambio sigue pendiente. Un `409` indica que el
   destino entra en conflicto con otra instalación y el cliente evita
   reasignarlo.

GW valida la sesión y aporta la identidad autenticada a NS. NS gestiona la
entrega, la vigencia y las preferencias de push. El username en el payload
identifica al destinatario de un aviso para su presentación. La autorización
de las operaciones sobre la cuenta proviene de la sesión validada por GW.

## Pausar, reanudar y quitar una cuenta

| Acción | Resultado |
| --- | --- |
| Pausar A desde el perfil | NS actualiza solo el vínculo de A en el dispositivo actual. B sigue recibiendo avisos. A conserva sus preferencias en otros dispositivos. |
| Volver a A después del vencimiento | El cliente conserva la pausa. Al reactivar los avisos, pide una renovación si la asociación ya venció o está por vencer. |
| Quitar A del selector | El frontend espera el `204` de GW. GW revoca la sesión y NS retira la asociación de push correspondiente a ese `sid`. Si A era la cuenta activa, el cliente vuelve al selector. B y las otras instalaciones de A conservan sus vínculos. |

El control de pausa del perfil afecta las notificaciones de la cuenta en
este dispositivo. Los silencios de un DM o canal se administran desde sus
propios controles.

## Presentación de los avisos

En web, el aviso prefija el título con el alias público del destinatario o
con su username cuando el alias está vacío. El identificador del aviso
combina mensaje, entorno y username. Así se reemplaza un duplicado sin ocultar
avisos de otra cuenta ni mensajes distintos. En Android, NS incluye la
etiqueta del destinatario en el título que muestra el sistema en segundo plano.
La agrupación visual depende de la plataforma.

Hasta F4, tocar un aviso web multicuenta abre Inicio. La selección de la
cuenta destinataria y la apertura del DM o canal forman parte del
[flujo de navegación push](plans/push-notification-navigation.md).

## Cómo verificar el flujo

El frontend conecta el repositorio HTTP con
`EXPO_PUBLIC_ACCOUNT_PUSH_ENABLED=true`. En un entorno de prueba limpiable,
activar primero el registro multicuenta en NS con el procedimiento de corte
y habilitar el selector y el push de la plataforma en la build. Abrir la app
con una sesión vinculada que GW haya emitido o renovado tras el cambio.
También se puede probar la interfaz con el repositorio simulado en desarrollo.

1. Para la simulación, iniciar el frontend en desarrollo con
   `EXPO_PUBLIC_ACCOUNT_SWITCHER_ENABLED=true`,
   `EXPO_PUBLIC_ACCOUNT_PUSH_SIMULATION_ENABLED=true` y el push de la
   plataforma habilitado. Web requiere su clave VAPID.
2. En un solo navegador o dispositivo Android, vincular A y B, conceder
   permiso de notificaciones y abrir ambos perfiles. Pausar A, seleccionar B
   y comprobar que sigue habilitada. Volver a A y comprobar que sigue pausada.
3. Con NS integrado, enviar un aviso a cada cuenta antes y después de pausar A.
   Confirmar que llega el de B, que la etiqueta corresponde al destinatario
   y que quitar A deja intactas las entregas de B. Repetir con una asociación
   vencida y con una rotación de la suscripción.

La simulación reinicia las asociaciones al reiniciar la app y conserva el
identificador físico local. El envío de avisos y su presentación real
requieren un ambiente con NS conectado al proveedor y el payload de destinatario.
