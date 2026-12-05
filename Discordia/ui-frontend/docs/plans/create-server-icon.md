# SCRUM-387 - Modal e icono al crear un servidor

El formulario ya permite elegir la imagen y confirmar el recorte. El alcance
es la creación del servidor y la imagen que se muestra después de crearlo.

| Comportamiento existente | Evidencia |
| --- | --- |
| Scroll | `CustomScroll` dibuja el indicador en posición absoluta. El formulario debe reservar espacio para la pista. |
| Validación de imagen | El perfil verifica PNG, JPG o WEBP, hasta 5 MB, 8192 px por lado y 15 millones de píxeles. El backend conserva la validación definitiva del archivo. |
| Contrato del ícono | SS devuelve un `uploadId` al reservar la carga. Se consulta ese intento hasta que se apruebe, se rechace o termine la espera. La lista de íconos devuelve la imagen vigente. |

## F1 - Modal y desplazamiento

**Problema.** La pista de scroll comparte el espacio del formulario y las
acciones se desplazan junto con los campos.

**Propuesta.** Mantener el contenido en `CustomScroll` con espacio al final de la
línea y ubicar `FormActions` en un pie fijo. Reutilizar `spacing`, las acciones y
sus estados de foco y deshabilitado.

- [x] **B · 1.1 · Tests.** Verificar que el scroll reserva espacio para el
  indicador, que el pie queda fuera y que Crear conserva la validación.
- [x] **B · 1.2 · Implementación.** Ajustar la composición de
  `CreateServerScreen` y `CreateServerForm`. Mantener el ajuste de teclado
  de `CustomScroll` en plataformas nativas. El test del modal confirma el
  espacio reservado y que Crear permanece fuera del scroll.

## F2 - Imagen optimista

**Problema.** Tras crear el servidor, la lista usa las iniciales mientras
el servicio de imágenes valida la carga.

**Propuesta.** Publicar una vista previa recortada después de recibir el ID del
servidor. Mantenerla en memoria, acotada a la cuenta y al servidor, hasta
obtener la imagen vigente o cerrar el intento.

- [x] **B · 2.1 · Tests.** Cubrir formato, tamaño y dimensiones. Verificar que
  la vista previa sobrevive al cierre del modal, que una ausencia temporal
  de imagen confirmada la conserva y que aprobación, rechazo o error limpian
  el intento correcto.
- [x] **B · 2.2 · Implementación.** Reutilizar las restricciones del
  selector y el validador de bytes del perfil. Conectar el borrador del
  formulario con la proyección de íconos, conservar el recorte elegido y
  liberar los recursos locales al terminar con la vista previa.
- [x] **B · 2.3 · Documentación y regresión.** Registrar las comprobaciones
  de creación, validación y presentación. Ejecutar tests, tipos y lint.

Al confirmar la creación, la vista previa reutiliza el recorte elegido y se
guarda en memoria por cuenta y servidor. Si el intento se aprueba antes de
que su URL esté disponible, la lista vuelve a consultarla. Cuando llega la
imagen del mismo intento, reemplaza la vista previa. Si hay un rechazo o
error, la lista vuelve a las iniciales y el servidor sigue disponible. La
vista previa local tiene un vencimiento de cinco minutos y libera su URL
temporal al retirarse.

Pasaron los 1947 tests en 231 suites, el chequeo de tipos, ESLint (ocho
advertencias preexistentes) y la exportación web local.
