# ADR 0009: identidad de usuario aportada por Gateway

## Estado

Aceptada para la implementación local de F6. Corte desplegado pendiente.

## Contexto

NS validaba el JWT de Discordia y consultaba las marcas de sesión revocada en
Redis de GW. El retiro de Redis requiere conservar la responsabilidad de
autenticación en el servicio que la posee. GW oficial corre en Azure; el GW
anterior de GCP se conserva como respaldo de migración.

## Decisión

GW autentica al usuario, comprueba revocación y obtiene `sub` y `sid` desde su
principal autenticado. Elimina del request saliente el JWT de usuario y todas
las ocurrencias de `X-Discordia-Username` y `X-Discordia-Session-Id` recibidas del
cliente. Reconstruye esas dos cabeceras exclusivamente desde el principal.

La credencial de servicio continúa en `X-Serverless-Authorization`, con audiencia
de NS, y Cloud Run comprueba la invocación IAM. NS no autentica nuevamente al
usuario ni consulta Redis. Valida la representación de username y SID y los
usa para autorizar titularidad, sesión cuando corresponda y operaciones sobre
sus datos. `ENVIRONMENT` sigue siendo configuración de NS, no entrada del caller.
No se agrega otro token de usuario.

Los casos de uso mantienen sus reglas y no conocen JWT, IAM, STS ni cabeceras.
La API conserva rutas, métodos, `If-Match`, `ETag` y respuestas de dominio.
El logout push sigue siendo best-effort; no es la comprobación de revocación
de acceso HTTP. El correo conserva sus retries e idempotencia.

## Consecuencias

El contrato necesita un límite de servicio confiable: las cabeceras por sí solas
no acreditan la identidad de GW. Se mantienen registrados los accesos amplios
en la [auditoría IAM](../gateway-access-audit.md). El usuario autorizó implementar
localmente y difirió cambios de cuentas y pruebas nuevas de seguridad de
invocación. Esa postergación no acredita que el despliegue sea exclusivo de GW.

No habilitar HTTP directo de SS sin autorizar su identidad por operación.
NS no debe aceptar indiscriminadamente a otro invocador como si fuera GW.
LavinMQ sigue siendo el transporte base de SS.

Coordinar revisiones de GW y NS al desplegar. La reversión a NS anterior requiere
GW que reenvíe el JWT en `Authorization` y la configuración JWT/Redis anterior.
Se conservan datos y compatibilidad SQL hasta cerrar esa ventana. Ver
[contrato HTTP](../push-installations.md) y [F6](../plans/plan-push-sin-redis.md).
