# Dependencia de los endpoints de identidad de users-service

El gateway no accede a la tabla de usuarios, no solicita hashes por un endpoint público
ni duplica la verificación de credenciales. Users Service es dueño de esa decisión y
expone el contrato interno mínimo que se describe abajo.

## Contrato implementado

`POST /internal/identity/verify` con body JSON:

```json
{"identifier":"email o username","password":"contraseña en texto recibida en login"}
```

Si las credenciales son válidas, responde `200` con:

```json
{"username":"nombre-unico"}
```

El servicio de usuarios debe resolver el identificador, verificar el hash de la contraseña y devolver
solo el `Username` normalizado necesario para el JWT. Una identidad inexistente o contraseña errónea debe
devolver un mismo resultado de credenciales inválidas, sin revelar cuál de los dos falló. El gateway
lo traduce a `400` público. Las fallas de red o del servicio no deben confundirse con credenciales
inválidas. HTTPS cifra el canal y la credencial de servicio autentica al gateway.

El gateway envía `Authorization: Internal <credencial>`. Ambos servicios obtienen esa credencial de
`INTERNAL_IDENTITY_SECRET`, con un mínimo de 32 bytes. Una solicitud sin la credencial exacta recibe
`401`; el valor real se almacena en el gestor de secretos del despliegue y no en el repositorio.

## Verificación federada (Google)

`POST /internal/identity/federated` con body JSON:

```json
{"provider":"google","idToken":"<id_token emitido por Google>"}
```

users-service valida el id_token (firma mediante el JWKS de Google, emisor,
audiencia y `email_verified`) y resuelve la cuenta: la vincula si ya existe por
email o la crea si es nueva. Responde `200` con el mismo contrato que `verify`:

```json
{"username":"nombre-unico"}
```

`Username` reemplaza al UUID como identidad de cuenta y se usa como `sub` del JWT. El
cambio se despliega coordinadamente con Users Service porque no existe un período en el
que ambos formatos sean válidos.
Errores:

- `401` `invalid_federated_identity`: id_token inválido o email no verificado.
- `502` `federated_provider_unavailable`: el proveedor externo no responde.
- `422`: request mal formado.

El gateway traduce `401` a `401 invalid_federated_identity` y `502` a
`502 federated_provider_unavailable`. Cualquier otra falla del servicio se
mapea a `502 identity_service_unavailable`.

## Reglas comunes

Las fallas de red o del servicio no deben confundirse con identidad inválida.
Ambos endpoints requieren `Authorization: Internal <INTERNAL_IDENTITY_SECRET>`;
el cliente HTTP del gateway envía la misma credencial tanto al login local como al
federado. HTTPS cifra el canal, pero no sustituye esa autenticación. La configuración
del gestor de secretos y las restricciones de red corresponden al despliegue.
