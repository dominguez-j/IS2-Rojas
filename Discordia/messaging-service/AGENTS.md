# AGENTS.md — Discordia Python Service

## Propósito

Este repositorio forma parte de **Discordia**, proyecto de Ingeniería de Software II basado en una arquitectura de microservicios.

Este archivo define reglas de trabajo para agentes de IA que modifiquen este repositorio. No reemplaza al `README.md`, los ADR ni la documentación de arquitectura. Ante un conflicto, respetar primero las decisiones documentadas específicamente para el servicio.

## Antes de modificar código

1. Leer `README.md`.
2. Revisar los ADR y documentación disponible en `docs/` si existen.
3. Inspeccionar la implementación actual antes de crear módulos, endpoints o dependencias nuevas.
4. Reutilizar patrones ya presentes en el servicio.
5. No modificar código ajeno a la tarea salvo que sea estrictamente necesario.
6. No introducir nuevas tecnologías, dependencias o infraestructura sin una necesidad concreta y justificada.

## Contexto de arquitectura

Discordia utiliza una arquitectura de microservicios.

- Cada microservicio debe ser responsable de su propio dominio y sus propios datos.
- Un servicio no debe acceder directamente a tablas o repositorios pertenecientes a otro servicio.
- No duplicar lógica de negocio que pertenezca claramente a otro microservicio.
- Respetar los contratos HTTP y eventos existentes.
- No inventar endpoints, eventos, colas o dependencias entre servicios sin revisar primero la arquitectura y los ADR.
- Cuando una decisión arquitectónica no esté definida, hacer el cambio mínimo y dejar explícito el supuesto realizado.

## Stack del servicio

Este servicio utiliza:

- Python 3.13+
- FastAPI
- Uvicorn
- `uv` para dependencias y ejecución
- Pydantic Settings
- SQLAlchemy 2
- asyncpg
- PostgreSQL
- python-jose
- structlog
- FastStream con un broker AMQP 0-9-1 (LavinMQ o RabbitMQ)
- Redis compartido con el Gateway para comprobar revocaciones de sesión
- pytest / pytest-asyncio
- Ruff
- Docker

No introducir `pip`, Poetry u otro gestor de dependencias como flujo principal mientras el proyecto utilice `uv`.

## Organización del backend

El código fuente se encuentra bajo `src/app/`.

La implementación usa puertos y adaptadores:

```text
src/app/
├── adapter/
│   ├── inbound/       # REST, WebSocket y consumidores AMQP
│   ├── messaging/     # Contratos, topología y bindings AMQP
│   └── outbound/      # PostgreSQL, Redis, clientes HTTP y publicación AMQP
├── application/
│   ├── model/         # Modelos y reglas del dominio
│   ├── port/          # Contratos de entrada y salida
│   └── service/       # Casos de uso
├── core/
└── main.py
```

Los routers, frames y schemas Pydantic del cliente están en `adapter/inbound/web/`.
`main.py` conecta los adaptadores con los casos de uso durante el arranque. Mantener las reglas
de negocio en `application/` y los detalles de transporte y persistencia en `adapter/`.

Al cambiar un evento, revisar por separado el contrato AMQP, la audiencia local y el frame
WebSocket. El [README](README.md#eventos-y-recuperación) describe los contratos vigentes.

No colocar lógica de negocio compleja ni consultas de base de datos directamente en los routers si pueden encapsularse en una capa adecuada.

## FastAPI y contratos HTTP

- Mantener endpoints pequeños y explícitos.
- Utilizar modelos Pydantic para requests y responses cuando corresponda.
- Declarar códigos HTTP coherentes con el resultado de la operación.
- No devolver estructuras arbitrarias si ya existe un schema para ese contrato.
- Mantener estable el contrato público salvo que la tarea requiera explícitamente modificarlo.
- Seguir las convenciones REST ya utilizadas por Discordia.

## Async

El servicio utiliza FastAPI y `asyncpg`, por lo que el código asíncrono debe conservarse correctamente.

- Utilizar `async` / `await` para operaciones de I/O asíncronas.
- Evitar llamadas bloqueantes dentro del event loop.
- No mezclar APIs síncronas y asíncronas sin una razón explícita.
- No convertir una función a `async` si no realiza ni coordina operaciones asíncronas.
- No crear concurrencia adicional si no aporta una mejora concreta.

## Persistencia

- Utilizar SQLAlchemy para persistencia cuando corresponda.
- Utilizar PostgreSQL como base relacional del servicio.
- No acceder directamente a la base de datos de otro microservicio.
- No duplicar como fuente de verdad datos cuyo dueño sea otro servicio.
- No modificar el modelo de datos sin revisar primero los ADR relacionados con persistencia.

## Configuración y seguridad

La configuración debe gestionarse mediante Pydantic Settings y variables de entorno.

- No hardcodear contraseñas, tokens, URLs privadas ni secretos.
- No commitear archivos `.env` con credenciales reales.
- No implementar criptografía o validación JWT manual si las dependencias existentes ya resuelven el problema.
- No desactivar validaciones de seguridad solamente para facilitar una implementación.

## Logging

`structlog` forma parte del template.

- Preferir logging estructurado frente a `print` para información operativa.
- No registrar tokens, contraseñas u otros secretos.
- Evitar logs excesivos dentro de loops o caminos de alta frecuencia.

## Testing

Agregar o actualizar tests cuando la modificación incorpore lógica o comportamiento verificable.

El proyecto utiliza:

- `pytest`;
- `pytest-asyncio`;
- `httpx` para tests HTTP cuando corresponda.

No eliminar, comentar ni debilitar tests existentes solamente para hacer pasar una implementación.

La configuración del proyecto establece una cobertura mínima del 70%.

## Calidad de código

Ruff es la herramienta de linting y formateo del proyecto.

Respetar:

- longitud máxima configurada de 100 caracteres;
- imports ordenados;
- formato definido por Ruff;
- Python objetivo 3.13.

No introducir otro formatter o linter sin una decisión explícita del equipo.

## Comandos del repositorio

Comandos preferidos:

```bash
uv sync
make run
make test
make lint
make fmt
make docker-build
```

Comandos relevantes utilizados por el Makefile:

```bash
uv run uvicorn app.main:app --reload --app-dir src --port 8080
uv run pytest --cov=app --cov-report=term-missing
uv run ruff check .
uv run ruff format --check .
```

El entorno completo de PostgreSQL puede depender de `discordia-platform` o de infraestructura externa. No asumir que un servicio es dueño de infraestructura compartida sin revisar primero la documentación del proyecto.

## Git y alcance de los cambios

- Mantener cambios pequeños y relacionados con la tarea.
- No realizar refactors masivos sin necesidad.
- No reescribir módulos completos si alcanza con una modificación localizada.
- No borrar documentación, tests o configuración que no esté relacionada con el cambio.
- No trabajar directamente sobre decisiones arquitectónicas sin revisar sus ADR.

## Antes de finalizar una tarea

1. Ejecutar los tests relacionados.
2. Ejecutar `make lint`.
3. Verificar que los imports y tipos utilizados sean correctos.
4. Verificar que no se hayan agregado secretos ni archivos generados innecesarios.
5. Confirmar que el cambio respete la arquitectura y los contratos existentes.
6. Resumir brevemente qué se modificó y cualquier supuesto relevante.
