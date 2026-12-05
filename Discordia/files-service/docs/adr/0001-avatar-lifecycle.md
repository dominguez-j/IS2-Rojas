# ADR 0001: flujo seguro de carga, consulta y eliminación de avatares

Estado: aceptado como diseño de integración.

## Contexto

Una imagen enviada por un usuario debe comprobarse antes de usarse como avatar.
El sistema necesita soportar cargas simultáneas, resultados repetidos o fuera de
orden y eliminación segura, sin hacer que el servicio de perfiles procese los archivos.
Este ADR documenta aquí la decisión de integración. Los mensajes y restricciones
necesarios están en [contratos técnicos locales](../../contracts/README.md).

## Decisión

El servicio de perfiles es dueño de las autorizaciones, los intentos y la elección del avatar. FS es
responsable del procesamiento y almacenamiento de archivos. Cada servicio conserva
sus propios datos y no accede a tablas del otro.

El servicio de perfiles registra un intento antes de entregar una URL temporal de carga. El cliente
sube directamente a un bucket pendiente. FS recibe la notificación, comprueba
el contenido y guarda la imagen aprobada en el bucket validado antes de publicar
el resultado. Una carga completada no equivale a una aprobación.

El servicio de perfiles aplica los resultados de forma idempotente y elige el intento más reciente
entre los aprobados por orden de solicitud, no por orden de llegada de mensajes.
La descarga se autoriza temporalmente para la versión concreta del avatar vigente;
el servicio de perfiles no transporta los bytes ni necesita consultar a FS para cada lectura.

El servicio de perfiles solicita eliminaciones de forma asincrónica. FS conserva el original durante
la promoción y respeta el plazo de borrado posterior al vencimiento de la URL de
carga. La solicitud de baja identifica el upload; FS resuelve su familia y opera sobre
versiones exactas.
Cancelar un avatar impide que una aprobación tardía lo restablezca.

FS publica también los rechazos mediante outbox y el broker. El servicio de perfiles recibe el
resultado y solicita la eliminación a FS. Si no recibe resultado en las 24 horas siguientes al vencimiento de la URL,
el servicio de perfiles cancela definitivamente el intento y solicita su baja.
Una aprobación posterior no lo restaura, y el avatar vigente se conserva.
La baja lógica del usuario no cancela validaciones ni elimina imágenes. FS ejecuta el comando respetando versiones y
plazos; el resultado negativo por sí solo no dispara eliminación autónoma en FS.

## Razones

La carga y descarga directas simplifican los servicios y evitan pasar archivos por
el servicio de perfiles. Los buckets separados impiden tratar un archivo sin comprobar como aprobado.
El orden de solicitudes mantiene una elección estable aunque los resultados se
demoren. El borrado diferido evita que una URL aún vigente recree el archivo.
Operar por versión protege archivos nuevos ante mensajes atrasados.

## Consecuencias

Los efectos y resultados deben tolerar repeticiones y sobrevivir a reinicios.
No se supone una transacción única entre base de datos, almacenamiento y broker.
Una autorización temporal de descarga ya emitida no se revoca inmediatamente
cuando se elimina el avatar.

Estado de implementación: [README](../../README.md).
Recorrido: [flujo de avatar](../AVATAR_FLOW.md).
Contratos exactos: [detalle técnico](../../contracts/README.md).
