# TP Individual - 2026c2

Jonathan Dominguez - 110057

## Índice
- [Introducción](#introducción)
- [Arquitectura](#arquitectura)
- [Decisiones de versiones y dependencias](#decisiones-de-versiones-y-dependecias)
- [Desafíos encontrados](#desafíos-encontrados)
- [Desafíos Opcionales](#desafíos-opcionales)
- [Testing](#testing)
- [Pre-requisitos](#pre-requisitos)
- [Variables de entorno](#variables-de-entorno)
- [Comandos de Docker](#comandos-de-docker)
- [Página de demostración](#página-de-demostración)
- [Swagger](#swagger)

## Introducción
Se implementa un servicio de chat desarrollado con SpringBoot. Se expone una API REST para administrar canales 
y un WebSocket por canal a través del cual el usuario envía y edita mensajes en tiempo real.
La persistencia de datos se maneja con PostgreSQL y se incluye una página demo, que se conecta al WebSocket para ver los mensajes en vivo. 

## Arquitectura
El servicio sigue una arquitectura en capas (Controller - Service - Repository - Entity), organizada por dominio en vez de por capa. Cada funcionalidad (canales, mensajes, WebSocket) vive en su propio paquete, con sus propias capas internas:

```
├── channel/
│   ├── *.java                  
│   ├── dto/                        
│   └── exception/                  
├── message/
│   ├── *.java                   
│   ├── dto/                        
│   └── exception/                  
├── websocket/
│   └── *.java       
├── config/
│   └── *.java   
└── common/
    ├── dto/
    └── exception/
```

## Decisiones de versiones y dependecias
- **Java**: ya venía familiarizado con este lenguaje y  tuve un proyecto similar.
- **Versión 21 de Java**: es la versión LTS y la JVM (Java Virtual Machine) consume menos.
- **Spring Boot**: ya lo usé antes y provee soporte nativo para testing.
- **PostgreSQL**: es un estandar con Java y tiene una muy buena integración con Maven y Spring Boot.
- **Versión 17 de PostgreSQL**: es la versión LTS y la más estable.
- **Lombok**: hace que el código quede más limpio dado que con anotaciones 
te permite no definir constructores, getter, setter, etc.
- **JPA**: permite interactuar con la base de datos mediante objetos de Java, evitando escribir código SQL.
A su vez, automatiza la generación de consultas complejas solamente definiendo la firma del método en la interfaz del repository.
Y también con Jakarta te permite aplicar restricciones sobre los modelos o dtos.

## Desafíos encontrados
Cuando cursé IS1 tuve un proyecto también con una API REST pero solamente era GET y POST.
El uso de WebSockets fue interesante, dado que ocurren temas de concurrencia y mantener una sesión activa, 
y se debe de actualizar en tiempo real el chat.

También venía acostumbrado a solamente el uso de test unitarios. 
La creación de tests de integración y E2E, hace que sean más difíciles de pensar dado que no se puede tener todos los casos posibles en cuenta.

## Desafíos Opcionales
De los desafíos opcionales propuestos se implementaron los siguientes:

### 1. Middleware para manejo centralizado de errores
Se implementó un `@ControllerAdvice (GlobalExceptionHandler)` global que intercepta las excepciones de negocio lanzadas por los servicios 
y las traduce a respuestas RFC 7807 (`application/problem+json`). 
Esto evita que los controllers tenga que manejar sus propios errores con bloques `try/catch`, manteniendo los controllers enfocados solo en el manejo de las requests.

### 2. Historial al conectarse (WebSocket)
Al abrir una conexión WebSocket a un canal, el servidor envía automáticamente los últimos mensajes del canal antes de empezar a retransmitir los nuevos en tiempo real. Esto evita que un cliente que se conecta a una conversación ya iniciada vea la lista vacía hasta que llegue el próximo mensaje.

### 3. Mejoras a la solución
Algunas posibles mejoras:

- **Paginación del historial de mensajes**: actualmente `GET /channels/{channelId}/messages` devuelve el historial completo; cuando en verdad capaz convendría paginar la respuesta.
- **Autenticación real**: se usa un `authorId` que viaja explícito sin autenticación. Aparte de que el usuario puede cambiar su id las veces que quiera en el front.
- **Limite de transmisión por el WebSocket**: no hay ningún límite a la frecuencia de envío de mensajes por conexión, lo cual podría saturar el broadcast de un canal.
- **Tests de concurrencia**: si bien se testea el broadcast a múltiples clientes, no se testean explícitamente escenarios de alta concurrencia.

### 4. Docker Compose
Se agregó `compose.yaml`, definiendo los servicios `db` (PostgreSQL) y `api` (el backend, construido a partir del mismo `Dockerfile` del proyecto). 

### 5. CI/CD con GitHub Actions
Se configuró un workflow de GitHub Actions (`.github/workflows/ci.yaml`) que se ejecuta automáticamente en cada `push` a `main`/`develop` y en cada `pull request` contra `main`. El pipeline tiene tres jobs:

1. **`lint`**: verifica que el código cumpla el formato esperado mediante `./mvnw spotless:check`.
2. **`test`**: ejecuta la suite completa de tests con `./mvnw test`.
3. **`build`**: compila el `.jar` del proyecto (`./mvnw package -DskipTests`), y solo se ejecuta si `lint` y `test` finalizaron exitosamente (`needs: [lint, test]`).

#### Adaptación a producción
- Variables de entorno y credenciales sensibles en GitHub Secrets, con valores distintos por ambiente.
- Agregar un job que corra los tests contra PostgreSQL en vez de con H2.
- Un job final de despliegue que dispare la actualización del servicio.

## Testing
Se utilizó [JUnit 5](https://docs.junit.org/5.11.4/user-guide/index.html#user-guide) como framework principal de testing, en conjunto con `MockMvc` para tests de integración de los endpoints REST y un cliente WebSocket real (`StandardWebSocketClient`) para los tests end-to-end del WebSocket.

Cada caso de uso de la especificación cuenta con al menos una prueba de integración o E2E, incluyendo:
- Creación y listado de canales (casos exitosos y de validación).
- Consulta del historial de mensajes, incluyendo el caso de canal inexistente (404).
- Flujo completo de WebSocket: conexión, creación y edición de mensajes, broadcast a múltiples clientes, aislamiento entre canales, frames de error, y cierre de conexión con código 1008 para canales inexistentes.

Para medir la cobertura de los tests, se utilizó el coverage integrado del IDE Intellij.

## Pre-requisitos
- **Java**: Versión 21
- **Maven**: el proyecto incluye Maven Wrapper, que descarga la versión correcta de maven automáticamente.
- **Docker**: Versión 24.x
- **Docker Compose**: Versión 2.x
- **GNU Make**: Versión 4.x
- **pre-commit**: Versión 3.x

## Variables de entorno
Se definieron estas variables en el `.env`, a modo de ejemplo estos podrían ser los valores:
```
IMAGE_NAME=chat-api
NETWORK_NAME=chat-net
DB_CONTAINER=db-container
DB_IMAGE=postgres:17-bookworm

HOST=0.0.0.0
PORT=8080
ENVIRONMENT=development
DATABASE_HOST=db-container
DATABASE_PORT=6767
DATABASE_NAME=chat-db
DATABASE_USER=admin
DATABASE_PASSWORD=1234
```

## Comandos de Docker
A modo de facilitar la ejecución del docker, se creó un Makefile para correr cada comando:

- Construye la imagen Docker del backend: `make build`
- Levanta el contenedor de la base de datos: `make db-run`
- Corre el contenedor del backend (requiere la base de datos corriendo): `make app-run`
- Levanta el entorno completo con Docker Compose (base de datos + backend): `make up`
- Detiene y elimina los contenedores creados con Compose: `make down`
- Detiene y remueve contenedores y redes: `make clean`
- Ejecuta los tests con Maven en Docker: `make test`
- Muestra los logs: `make logs`
- Muestra los comandos existentes: `make help`

## Página de demostración

Se cuenta con un `index.html`en `client/`, que se conecta al WebSocket de un canal y muestra los mensajes en tiempo real.

Para verla:

1. Levantar el servicio (`make up`).
2. Abrir la [página](client/index.html) en el navegador.
3. Crear un canal desde la sección "Channels" de la página, o ingresar el ID de uno existente.
4. Hacer clic en "Connect" para escuchar los mensajes del canal en tiempo real. Opcionalmente, se pueden enviar y editar mensajes directamente desde la página para probar el flujo completo.

## Swagger
Se utilizó swagger para ver todos los endpoints de forma visual, el mismo se puede acceder mediante:

`http://localhost:8080/swagger-ui/index.html`
