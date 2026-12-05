# Lineamientos de diseño y desarrollo

Este documento define las reglas para evolucionar `notifications-service`. Complementa
`AGENTS.md`; los ADR y contratos específicos tienen prioridad ante un conflicto explícito.

## Arquitectura elegida

El servicio usa arquitectura hexagonal, sin imponer DDD ni CQRS. La separación protege la
lógica de procesamiento de cambios en FastStream, LavinMQ, PostgreSQL y el proveedor de correo.
No se crean entidades, commands, queries ni carpetas para satisfacer un patrón por sí mismo.

```text
Mensaje AMQP -> consumer -> [mapeo opcional] -> puerto de entrada
                                           -> servicio de aplicación
                                           -> puertos de salida -> adaptadores
```

- `adapter/inbound` contiene subscribers, contratos Pydantic, traducción de mensajes, manejo de
  ack/retry/descarte y probes operativos. Un consumer cumple el papel de controller de mensajes.
- `application` contiene los puertos de entrada y salida, sus servicios de aplicación y las
  políticas de coordinación. Un puerto de entrada expresa una operación completa del servicio.
- `adapter/outbound` implementa los puertos de salida para persistencia, SMTP y otros sistemas.
- `domain` contiene modelos e invariantes propios del problema **si hacen falta**. Una tabla de
  inbox o una clase ORM no son automáticamente entidades de dominio.
- `main.py` es el composition root: crea adaptadores, servicios y conexiones y los entrega a los
  consumers. No contiene reglas de entrega.

La dirección de imports es `adapter -> application -> domain`. Aplicación declara los puertos
de salida; los adaptadores los implementan y nunca son importados por aplicación o dominio.
Se admiten dependencias de bibliotecas generales en aplicación solo mediante una decisión
concreta que no acople sus operaciones a un framework de transporte o persistencia. Una
excepción que importe adaptadores desde aplicación requiere un ADR que explique el costo de
reemplazarlos: no se considera parte del diseño hexagonal habitual.

## Puertos y servicios

Cada operación consumida desde el broker expone un puerto de entrada en aplicación. Su
implementación, también en aplicación, coordina los puertos de salida y devuelve un resultado
independiente del transporte. Se usa el patrón interfaz + implementación para las
colaboraciones entre el consumer y aplicación, y entre aplicación y los sistemas externos.
En Python puede expresarse con `Protocol`; no se exige herencia nominal ni una clase adicional
si no representa una colaboración distinta.

Los puertos de salida se definen en aplicación y **se implementan en infraestructura**. Por
ejemplo, `DeliveryRepository` no tiene una implementación SQL en aplicación, sino en
`adapter/outbound/persistence`. Los modelos SQLAlchemy y las transacciones permanecen allí.

No se separa una operación en `command handler`, `use case` y `application service` cuando los
tres tendrían el mismo comportamiento. El servicio de aplicación es la operación ejecutable;
un dataclass de entrada puede usarse para transportar sus datos sin adoptar CQRS. Las consultas
se implementarán cuando exista una necesidad real de lectura, sin una jerarquía obligatoria.

## Entrada, traducción e inyección

El consumer recibe el mensaje, valida su forma con un contrato Pydantic en
`adapter/inbound/messaging`, lo traduce a tipos de aplicación y llama al puerto de entrada.
No decide reglas de negocio ni accede directamente a repositorios. En este servicio también
coordina ack, publicaciones de retry y descarte porque son decisiones de transporte; la
política que determina intentos y vencimiento permanece fuera del adaptador.

Cuando el mapeo de un contrato sea suficientemente complejo para justificar una clase, se
puede extraer un traductor o facade dentro del adaptador de entrada. No se crea una capa
`Application Service` en infraestructura por defecto: ese nombre se reserva para el servicio
que implementa el puerto de entrada en aplicación. La traducción no debe alterar reglas ni
conocer detalles de persistencia.

FastStream ofrece `Depends`, pero su contenedor no es requisito de la arquitectura. El
composition root puede construir los objetos y pasarlos al consumer mediante constructor o
provider, como ocurre hoy. Si se usa `Depends`, queda confinado al adaptador de entrada; ni el
puerto ni su implementación importan FastStream. Esto limita el costo de cambiar de framework.

El contrato Pydantic valida formato, tipos y versión del mensaje. La aplicación y el dominio
validan las precondiciones e invariantes que les correspondan; no duplican mecánicamente todas
las comprobaciones del esquema. Los DTO de transporte y modelos ORM no sustituyen modelos de
dominio cuando estos aporten reglas propias.

## Diseño del código

- Mantener `async`/`await` para I/O sin bloquear el event loop; las funciones puras pueden ser
  síncronas.
- Usar nombres de operaciones y responsabilidades reconocibles; organizar por capacidad
  cuando aumente el número de operaciones, sin forzar un paquete por cada clase.
- Mantener el resultado de aplicación independiente de `RabbitMessage`, excepciones de
  FastStream, `Session` de SQLAlchemy y respuestas SMTP crudas.
- No inventar brokers, colas, routing keys, eventos ni estados fuera de los contratos y ADR.
- Preservar la política vigente de idempotencia, retry y descarte en
  [message-delivery.md](message-delivery.md) y [ADR 0005](adr/0005-discard-terminal-email.md).

## Tests y verificación

Los tests deben cubrir el comportamiento nuevo o modificado en su nivel adecuado: reglas de
aplicación con dobles de puertos, traducción y ack en el consumer, persistencia con PostgreSQL
real y semántica AMQP con LavinMQ real cuando corresponda. Incluir casos de éxito, error,
redelivery, vencimiento e inputs inválidos según la operación. Los probes HTTP solo requieren
pruebas de endpoint si se modifican. Mantener el mínimo de cobertura del 70 %.

Antes de entregar un cambio, desde WSL: ejecutar tests relacionados, `make test`, `make lint`
y hooks pre-commit relevantes; verificar imports, `uv.lock`, secretos y artefactos generados.
Si cambia Dockerfile, dependencias o arranque, construir la imagen. Documentar cualquier
excepción nueva a los límites arquitectónicos.
