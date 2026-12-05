# ADR 0002: responsabilidades independientes y comunicación asincrónica

Estado: aceptado.

## Contexto

FS reúne utilidades de imágenes y buckets utilizadas por otros servicios. Mezclar
el manejo de archivos con perfiles o hacer depender una operación de negocio de
una llamada remota inmediata acoplaría esas responsabilidades.

## Decisión

FS controla procesamiento y operaciones de almacenamiento. Los servicios que
usan estas utilidades conservan sus datos y decisiones de negocio. En particular,
el servicio de perfiles decide qué avatar está vigente; FS no replica esa selección ni consulta su base.

La comunicación entre microservicios es async-first, mediante comandos y eventos.
Toda excepción que requiera HTTP de negocio entre servicios necesita un ADR con
necesidad concreta, alternativas evaluadas y consecuencias. Sin justificación válida,
el intercambio se modela asincrónicamente. Las excepciones vigentes son la
[reserva de adjuntos](0008-message-upload-reservation.md) y las
[URLs de avatar](0010-avatar-url-http.md).

Separar reglas y casos de uso de las integraciones externas permite mantener los
contratos aunque cambien proveedores o herramientas. En el diseño hexagonal, el
núcleo define interfaces para persistencia, almacenamiento y publicación; los
adaptadores las implementan. El núcleo no depende de Spring, JPA ni del SDK GCS.
La [organización técnica local](../../ARCHITECTURE.md) concreta esta separación.

## Consecuencias

Cada servicio conserva datos propios. Los resultados pueden llegar más tarde y
repetirse; el procesamiento debe ser recuperable e idempotente. La tecnología de
entrega se describe en documentación general o técnica, sin convertir cada elección
de herramienta en una nueva decisión arquitectónica.

Ver [arquitectura](../../ARCHITECTURE.md) y [flujo seguro de avatar](0001-avatar-lifecycle.md).
