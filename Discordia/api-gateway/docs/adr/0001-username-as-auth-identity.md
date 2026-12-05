# ADR 0001: username como identidad de autenticación

## Estado

Aceptada.

## Decisión

El Gateway representa a una cuenta mediante su `Username` normalizado. El contrato
interno de Users Service devuelve `{"username":"..."}`; el Gateway lo usa como
`sub` del access token y conserva el claim `username` por compatibilidad con clientes.

Login local y federado comparten esta identidad y el mismo formato de tokens. Se
mantiene la arquitectura reactiva por capas existente del Gateway; no se introduce
otra arquitectura para resolver la integración.

Los refresh tokens guardan `base64url(username):sid`. `sid` es un UUID de sesión,
no una identidad de usuario; se conserva al refrescar y permite cerrar solo esa
sesión, incluidos sus access tokens. `jti` identifica un token individual.
Sus claves se versionan con el namespace `auth:v3:*`, porque el formato v2 que
guardaba solo username no permite recuperar la sesión. No se inventa una sesión
para esos tokens ni se vuelve a incorporar `user_id`. La revocación por cambio de contraseña consume
`UserPasswordChanged.v2`, enlazada por `auth.sessions.revoke.v2`, cuyo payload contiene
`username` en vez de `user_id`.

## Por qué

- Users Service eliminó `user_id` y convirtió `username` en su clave primaria.
- Una sola identidad evita traducciones y discrepancias entre JWT, Redis y eventos.
- Versionar claves y eventos hace visible el cambio incompatible y evita decodificar
  datos UUID antiguos como si fueran del formato nuevo.

## Consecuencias

El despliegue debe coordinar Users Service antes o junto con Gateway. Los refresh tokens
emitidos con los formatos v1/v2 dejan de ser válidos y exigen nuevo login; los access
tokens antiguos sin `sid` son rechazados, y los que tienen UUID en `sub` no autorizan
recursos cuyo servicio espera un username. Las claves Redis v1/v2 pueden
eliminarse después de superar el TTL máximo anterior.

La cola durable `gateway.auth.sessions.revoke.v1` no se reutiliza. Una vez drenada y
finalizada la ventana de rollback, debe eliminarse operativamente junto con su binding;
el código nuevo declara la cola v2.
