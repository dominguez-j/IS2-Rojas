# ADR 0004: bajas por familia de carga

Estado: aceptado.

## Decisión

El servicio de perfiles solicita baja v3 mediante upload_id, sin enumerar recursos
del proveedor. FS resuelve internamente las ubicaciones administradas para esa carga,
incluidas las conocidas por su control y promociones. La confirmación v2 tampoco
expone generaciones ni buckets. Validación y firma mantienen su contrato actual.

Se puede cancelar antes de recibir una notificación de carga. FS conserva esa
cancelación y las barreras permanentes, descubre versiones al ejecutar y no elimina
objetos de procedencia contradictoria. Nuevas cargas siempre tienen otro UUID.
Se mantienen inbox/outbox, cinco fallos técnicos por ciclo y recuperación por reservas.

Los marcadores válidos del mismo upload son equivalentes sin exigir una generación
fija ni privilegiar una ubicación. No se implementa una garantía de continuidad del
marcador entre comprobaciones. Sí se conservan las precondiciones de generación de
cada escritura y borrado para no operar sobre una versión distinta de la autorizada.

## Razón

El consumidor puede necesitar eliminar un upload cuyo resultado nunca recibió y,
por lo tanto, desconocer sus generaciones. Exigirlas impide cerrar esa obligación.
Conocer los recursos físicos corresponde a FS, no al dominio de perfiles.

## Consecuencias

Solicitud v3 y resultado v2; el despliegue exige versiones y bindings compatibles. No existe
un endpoint HTTP ni se mueve la firma. El borrado no implica purga de retención del
proveedor. No se agregan limpieza por edad ni antivirus.

Perfiles cancela definitivamente al vencer su plazo de espera y solicita la baja;
una aprobación tardía no restaura el upload. La baja lógica de usuario no cancela
sus validaciones ni elimina sus imágenes. Los demás motivos conservan sus reglas.
