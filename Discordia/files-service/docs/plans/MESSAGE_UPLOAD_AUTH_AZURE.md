# Migración de la autenticación de reserva a Azure

La migración planificada de MS y FS cambia la credencial entre servicios. MS
conserva el actor derivado de su sesión, la clave de idempotencia y el cuerpo de
la petición. Las reservas y vencimientos se conservan en PostgreSQL.

En FS, `ServiceIdentityVerifier` verifica las credenciales entrantes y devuelve
el sujeto autenticado. La configuración HTTP decide qué sujeto accede a cada
ruta. El adaptador vigente verifica tokens de Google. Las llamadas salientes
de FS para autorizar descargas usan `ServiceIdentityProvider` y la credencial
interna vigente. Messaging es quien obtiene el token para llamar a FS.

1. Registrar en Microsoft Entra ID una API de FS para el entorno destino y
   definir un rol de aplicación para reservar cargas. Asignar el rol a la
   identidad administrada de MS y exigir asignación para obtener acceso a la API.
2. Configurar MS para solicitar un access token para FS con esa identidad y
   enviarlo en `Authorization: Bearer`. Actualizar en FS la validación del
   adaptador HTTP para exigir firma, emisor y tenant esperados, audiencia de FS,
   vigencia, rol de aplicación e identidad autorizada de MS. Configurar cada
   entorno con sus propias identidades y audiencias mediante los vaults.
3. Probar en el destino un MS autorizado, token vencido, audiencia o tenant
   incorrectos, identidad distinta de MS, ausencia de rol y reenvío de una
   reserva existente. Cambiar en MS la URL de FS y el proveedor del token como
   parte del mismo corte. Para volver, restaurar juntos la URL y el proveedor
   anteriores. Si se necesita convivencia, mantener validadores con reglas
   independientes por emisor y retirar la confianza anterior tras el corte.

Si GCS sigue alojando los adjuntos, la firma de URLs V4 y la identidad de FS que
accede a GCS requieren una comprobación separada. Evaluar federación de identidad
con Google Cloud y verificar acceso y firma remota antes del corte. Conservar la
validez de las URLs emitidas hasta su vencimiento.

[Roles de aplicación en Azure Container Apps](https://learn.microsoft.com/en-us/azure/container-apps/authentication-entra) ·
[Identidades administradas](https://learn.microsoft.com/en-us/azure/container-apps/managed-identity) ·
[Federación de identidades con Azure](https://docs.cloud.google.com/iam/docs/workload-identity-federation-with-other-clouds)
