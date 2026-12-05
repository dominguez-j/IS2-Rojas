# ADR 0002: username como identidad de usuario

## Estado

Aceptada.

## Decisión

`Username` es la identidad canónica e inmutable de `User`. Su valor normalizado se
usa como clave primaria de `users`, clave de repositorio, identificador de rutas,
identidad de auditoría (`updated_by` y `deleted_by`) y referencia de recupero de
contraseña. El endpoint interno de verificación devuelve únicamente `username` y el
Gateway debe emitir ese valor como `sub` del JWT.

El GET privado recibe el username del path y el principal autenticado, los transforma
en una query y autoriza la lectura solo cuando ambos objetos de valor son iguales. El
controller delega en el model service y no contiene esa regla.

La migración V11 conserva los UUID solo durante la traducción de referencias. Después
normaliza los usernames, crea `users_pkey`, elimina `user_id` y ejecuta un `CLUSTER`
inicial sobre la nueva primary key. Los UUID de otros agregados, como `profile_id`,
`recovery_id` y `event_id`, no cambian.

## Por qué

- El username ya es único y forma parte del lenguaje ubicuo de autenticación.
- Usar la misma identidad en User Service y Gateway elimina traducciones UUID ↔ username.
- Una identidad inmutable evita invalidar paths, sujetos de JWT, auditoría y referencias
  cuando se edita una cuenta; por eso el PATCH de usuario ya no permite cambiar username.
- La consulta privada se modela como query CQRS. No se introduce un use case porque no
  coordina múltiples commands o queries.

## Consecuencias

Este cambio rompe los contratos que exponían `userId`; los consumidores deben migrar
de forma coordinada. `UserPasswordChanged.v2` reemplaza a V1 y transporta `username`.

En PostgreSQL una primary key no es un índice clustered mantenido automáticamente.
`CLUSTER` ordena físicamente la tabla durante V11 y marca `users_pkey` como índice de
clustering, pero las escrituras posteriores degradan ese orden. No se programa un
recluster periódico sin métricas que justifiquen su costo y bloqueo.

## Integración con login federado

Al integrar `main`, V8–V10 ya están reservadas para identidades federadas, unicidad del
email y límites de username. Se conserva esa secuencia y la conversión de identidad
pasa a V11. Esta migración también traduce `user_identities.user_id` a `username`,
reconstruye su foreign key, la unicidad por cuenta/proveedor y su índice, conservando
los vínculos existentes. `identity_id` sigue siendo UUID: identifica el vínculo, no
la cuenta. Ambos métodos de verificación de identidad responden solo `username`.
Ambos endpoints internos requieren `Authorization: Internal <credencial>`; la
verificación federada utiliza la misma protección incorporada para el login local.

## Creación concurrente con clave asignada

El puerto de persistencia distingue `create` (alta) de `save` (actualización o
reactivación). Las altas locales y federadas usan `create`; el adaptador JPA ejecuta
`persist` y `flush` dentro de la transacción. El límite transaccional existente sigue
incluyendo la cuenta y su perfil; un conflicto revierte el alta completa.

Con username asignado como `@Id` y sin `@Version`, Spring Data `save` utiliza `merge`.
No sirve para garantizar un alta: tras comprobar disponibilidad, otra transacción
puede insertar la cuenta y el `merge` terminar actualizándola en vez de rechazarla.
Las consultas previas mejoran los errores pero no garantizan unicidad concurrente.
`create` fuerza un INSERT y deja que la PK y la restricción de email resuelvan esa
carrera; el handler HTTP existente traduce la violación de unicidad a 409.
No se agregan locks globales, dependencias ni cambios al esquema.

Las pruebas comprueban seis altas simultáneas (un 201 y cinco 409, una cuenta y un
perfil) y, de forma determinista, un intento de alta cuando otra transacción ya
insertó el username o el email: debe fallar sin sobrescribir la cuenta original.

La secuencia supone una base nueva o migrada desde `main` (V8 de identidades
federadas). Si un entorno ya ejecutó la antigua V8 de conversión a username, su
historial es diferente y debe conciliarse antes de desplegar esta secuencia. No se
modifica automáticamente `flyway_schema_history` ni se ejecuta `repair`.
