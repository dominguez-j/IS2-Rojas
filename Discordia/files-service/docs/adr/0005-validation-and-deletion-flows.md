# ADR 0005 · Ejecución de validaciones y bajas de imágenes

## Contexto

Las cargas se completan en GCS y las bajas se solicitan desde el servicio de
perfiles. Una ejecución puede caerse entre un efecto físico y su registro.

## Decisión

FS admite las notificaciones de carga y los comandos de baja como trabajo
durable. La validación inspecciona firma, estructura y cabeceras con límites
configurables. Una aprobación promueve la generación exacta y un rechazo
registra el resultado. El servicio de perfiles decide cuándo solicitar la baja.
El despacho y los reintentos siguen el [ADR 0009](0009-async-work-dispatch.md).

La baja espera `not_before`, instala marcadores permanentes y elimina versiones
autorizadas por su generación. Los marcadores impiden que una carga o promoción
tardía vuelva a ocupar la clave. Se conservan porque retirarlos sin un protocolo
adicional reabriría esa carrera. Ver [bajas por familia](0004-upload-family-deletion.md).

## Consecuencias

Una reserva vencida permite recuperar el trabajo aunque la operación anterior
siga en vuelo. Se acepta cómputo repetido en ese caso. El token limita el cierre
a quien tenga el reclamo vigente y las precondiciones protegen los efectos
físicos. El primer resultado durable se conserva ante reentregas.

[Flujos de validación, baja y reconciliación](../detailed/OPERATION_COORDINATION.md)
