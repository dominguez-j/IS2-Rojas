# JIRA-391 · Web Push para Microsoft Edge en Windows

Rama `fix/JIRA-391-agregar-soporte-edge-notif-push`. **B** indica una tarea bloqueante.

Edge en Windows generó una suscripción con el host `wns2-bl2p.notify.windows.com`.
El `GET` inicial devolvió `404` porque el destino todavía no existía. El `PUT` de
alta devolvió `422 INVALID_REQUEST` porque el validador de NS exige que el host
esté en su lista de proveedores. El registro y el envío reutilizan el proveedor
`webpush`, los contratos de destino y asociación y la configuración VAPID vigente.
[Contrato HTTP multicuenta](../push-installations.md#registro-multicuenta-jira-384)

## F1 · Registrar destinos de Microsoft WNS

**Problema.** El validador compartido por las operaciones de registro rechaza
los hosts de WNS que entrega Edge.

**Aceptación.** Una suscripción WNS nueva permite crear el destino con `204` y
su asociación con `200`. Las suscripciones de los proveedores vigentes siguen
siendo válidas. Las URLs fuera de la política siguen devolviendo `422` sin
exponer el endpoint ni sus claves.

- [x] **B · 1.1 · Pruebas HTTP primero.** Cubrir el alta con dos hosts sintéticos
  del patrón WNS observado, el rechazo de dominios similares o ajenos y la
  compatibilidad con FCM, Mozilla y Apple. Incluir URL mal formada, esquema
  distinto de HTTPS, credenciales en la URL y puerto no estándar. Comprobar
  que las entradas rechazadas no llegan al repositorio. Ampliar
  `tests/test_push_installation_api.py` y las pruebas del registro multicuenta.
- [x] **B · 1.2 · Implementación.** En `PushRegistrationBody`, reconocer el host
  parseado con coincidencia completa para `wns2-<id>.notify.windows.com` y
  conservar la lista de hosts exactos. Validar HTTPS, puerto estándar y
  ausencia de credenciales en la URL. Reusar la misma identificación de WNS
  en el adaptador de envío. Conservar la URL completa, incluida la query que
  identifica la suscripción, y la normalización vigente del JSON.
- [x] **B · 1.3 · Integración PostgreSQL.** Extender
  `tests/test_push_installation_postgres.py` para registrar y asociar un destino
  WNS sintético. Verificar el `ETag`, la elegibilidad para recibir avisos y que
  la misma suscripción no pueda reclamarse desde otra instalación.

Las pruebas HTTP reprodujeron el rechazo WNS antes del cambio. Con PostgreSQL
16 local se verificaron el alta, la asociación, la elegibilidad y el conflicto
al intentar reutilizar la suscripción desde otra instalación.

## F2 · Entregar el payload cifrado a WNS

**Problema.** El adaptador `WebPushSender` usa `pywebpush` con VAPID y TTL de
300 segundos. La llamada actual no incluye los headers de notificación raw
que usa WNS. [Headers de WNS](https://learn.microsoft.com/windows/apps/develop/notifications/push-notifications/push-request-response-headers)

**Aceptación.** El transporte HTTP de prueba observa un `POST` cifrado y firmado
con VAPID, TTL positivo y headers WNS en el destino correcto. Los demás
proveedores conservan sus headers habituales. Un `404` o `410` del proveedor
invalida solo la generación intentada.

- [x] **B · 2.1 · Pruebas del adaptador primero.** Ampliar
  `tests/test_web_push_sender.py` para cubrir headers específicos de WNS,
  ausencia de esos headers en los demás proveedores y manejo de `404`, `410`
  y fallos transitorios. Comprobar que una redirección no envía la solicitud
  ni sus credenciales a un host fuera de la política.
- [x] **B · 2.2 · Implementación.** Agregar `X-WNS-Type: wns/raw` y
  `Content-Type: application/octet-stream` solo para WNS. Reusar `pywebpush`
  para el cifrado y la firma. Impedir que el transporte siga redirecciones a
  hosts ajenos a la política. Conservar TTL, timeout, payload de DM y canal,
  y el tratamiento vigente de destinos vencidos. Mantener los tokens y las
  URLs de suscripción fuera de los logs.
- [x] **B · 2.3 · Integración local.** Con PostgreSQL y LavinMQ de prueba,
  registrar y asociar el destino WNS, consumir un DM y capturar el `POST` en
  un transporte HTTP de prueba. Usar claves sintéticas y `pywebpush` real para
  comprobar los headers finales, el cifrado y el payload al descifrarlo.
  Verificar que un rechazo definitivo invalida la generación anterior sin
  borrar una suscripción rotada. Ejecutar `make test` y `make lint`.

La integración local usó PostgreSQL 18 y LavinMQ 2.10.3. La prueba verificó la
firma VAPID, descifró el payload de DM y comprobó que un `410` tardío conserva
la suscripción rotada. Un `410` de la generación vigente la deja inelegible.

### Corrección del formato de la clave privada VAPID

**Problema.** El destino y la asociación de Edge quedaban registrados, pero NS
registraba `push.chat.send_failed` con `ValueError` al intentar notificar.
El error ocurría antes del POST a WNS.

**Causa.** Cloud Run inyecta `WEB_PUSH_VAPID_PRIVATE_KEY` como texto PEM desde
Secret Manager. El adaptador pasaba ese texto directamente a `pywebpush`, que
interpreta una cadena con el contenido de la clave como raw o DER codificado.
La prueba original usaba raw y por eso no reproducía el fallo.

**Solución.** El adaptador carga la clave una vez con `py-vapid`. Usa el lector
PEM para el secreto desplegado y conserva el lector raw o DER codificado.
Pasa el objeto VAPID a `pywebpush` y, ante una clave inválida, informa el nombre
de la variable sin incluir su valor. El mismo par de claves mantiene vigentes
la clave pública del cliente y las suscripciones actuales.

**Verificación.** La integración con PostgreSQL y LavinMQ registra y asocia un
destino WNS sintético y verifica la firma, el cifrado y la invalidación con
una clave PEM y una clave raw.
