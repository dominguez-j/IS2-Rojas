# Recorte visual del avatar

El servicio de perfiles guarda el área de presentación por `uploadId`. El archivo
original no cambia. BIS, GCS y los mensajes de validación y baja no reciben estos
datos. El navegador aplica el círculo al mostrar la imagen.

## Valores y garantías

| Campo | Tipo y rango | Significado |
|---|---|---|
| `width`, `height` | Enteros de 1 a 100.000 | Dimensiones declaradas por el cliente |
| `centerX`, `centerY` | Enteros de 0 a 10.000 | Fracción del ancho y alto, respectivamente |
| `radius` | Entero de 1 a 10.000 | Fracción de la mitad del menor lado |

`5000` representa la mitad. Ancho y alto son obligatorios cuando se envía el grupo.
Cada centro omitido o `null` se completa con `5000`. Si falta el radio o es `null`,
se calcula el máximo que cabe según el centro elegido, con la precisión de la escala entera;
se rechazan decimales, strings, dimensiones nulas y círculos que excedan algún borde.
El cliente debe aplicar las mismas reglas para dar feedback inmediato; el backend
siempre vuelve a validarlas. La validación del servidor no depende del cliente.

```text
x = width × centerX / 10000
y = height × centerY / 10000
r = min(width, height) × radius / 20000
r ≤ x ≤ width − r
r ≤ y ≤ height − r
```

El servidor usa productos enteros de 64 bits para comprobar estas desigualdades,
sin truncar coordenadas ni redondear. Las dimensiones son declaradas: no se contrastan
con los bytes y no habilitan reservas de memoria, decodificación ni decisiones de
seguridad. El peso comprimido de 5 MB no determina la cantidad de píxeles.
El cliente debe tolerar dimensiones que no correspondan al archivo real.
Si el centro queda en un borde o no cabe un radio positivo en la escala acordada,
se rechaza el recorte con `422`; nunca se guarda un círculo de radio cero.

## Carga

`POST /api/v1/users/profiles/{username}/avatar` admite el grupo opcional `crop`:

```json
{
  "contentType": "image/png",
  "crop": {
    "width": 1920,
    "height": 1080,
    "centerX": 5000,
    "centerY": 5000,
    "radius": 8000
  }
}
```

Se valida antes de solicitar la firma y se guarda junto al intento antes de devolver
la URL. La respuesta de carga conserva su contrato. El recorte todavía no cambia
el avatar visible: acompaña a su intento cuando se aprueba. Al rechazarlo, cancelarlo
o reemplazarlo se conserva para auditoría, sin aplicarlo a otra carga.

## Actualización

`PATCH /api/v1/users/profiles/{username}` admite `avatarCrop`, solo para el propietario:

```json
{
  "avatarCrop": {
    "uploadId": "11111111-1111-4111-8111-111111111111",
    "width": 1920,
    "height": 1080,
    "centerX": 5000,
    "centerY": 5000,
    "radius": 6000
  }
}
```

Puede combinarse con alias, descripción o estado. El grupo reemplaza el recorte
anterior: ancho y alto son obligatorios y los centros y radio omitidos se recalculan
con los defaults, sin heredarlos del recorte anterior.

Omitir el grupo o enviarlo como `null` conserva el recorte. No hay operación de
borrado de recorte en este contrato. El `uploadId` es obligatorio y debe ser el avatar
vigente del propietario; si no coincide, responde `409`. Datos inválidos: `422`.
Otro propietario: `403`. Perfil inexistente: `404`.

Todo PATCH del perfil adquiere el mismo bloqueo por propietario que usan aprobación,
baja y registro de cargas. Esto también evita que un PATCH de otros campos concurrente
sobrescriba datos al actualizar la fecha del perfil. La comparación del avatar vigente
se hace después del bloqueo. El recorte
y los demás cambios del PATCH se confirman juntos o se revierten juntos; se actualiza
`metadata.updatedAt`. Dos ediciones válidas del mismo avatar se aplican en orden de
bloqueo y prevalece la última. Una edición antigua nunca se aplica al nuevo avatar.

## Lectura y persistencia

`GET /api/v1/users/profiles/{username}/avatar` agrega `crop`, con los mismos cinco
campos, junto a la URL firmada. Sin avatar o sin recorte guardado, devuelve `crop: null`.
El GET general del perfil y la consulta del intento conservan su respuesta actual.

Flyway V21 agrega cinco columnas opcionales a `avatar_uploads`, sin modificar las
cargas existentes ni inventar dimensiones. Los defaults se completan antes de persistir.
La base exige todos los valores o ninguno,
los mismos rangos y la contención del círculo. Las cargas sin recorte siguen admitidas
para conservar compatibilidad; los clientes nuevos pueden enviarlo desde la carga.

Editar solamente el recorte no publica eventos ni notificaciones WebSocket. La
confirmacion de una TN servible si publica un aviso con username y uploadId; ese
aviso no lleva crop. Tanto GET /avatar como GET /avatar/thumbnail consultan el
recorte del mismo AvatarUpload. Ver [notificaciones de TN](AVATAR_THUMBNAILS.md#notificacion-real-time-y-recorte).
