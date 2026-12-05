# QA efímero de Notifications Service

Ejecutar desde WSL con Git, Docker Compose, Docker BuildKit y `uv`.

```bash
QA_MS_CONTEXT=../messaging-service \
QA_SS_CONTEXT=../servers-service \
QA_US_CONTEXT=../users-service \
QA_VS_CONTEXT=../voice-service \
make test-qa
```

NS se construye desde este checkout. Para MS, SS, US y VS se puede elegir un directorio
local o clonar desde Git. El Dockerfile de cada checkout compila y construye su imagen.
La primera corrida puede descargar imágenes base y dependencias.

En Windows, el equivalente a `make test-qa` con Git, Docker Compose y `uv`
disponibles es `uv run --locked pytest --qa-compose tests/qa -q -s`, con las
mismas variables de contexto o de Git.

La entrega de canal y las invalidaciones usan PostgreSQL y el protocolo v2.
SS debe implementar ese contrato. NS no recibe configuración ni credenciales
Redis; Redis permanece en Compose para las dependencias de los otros servicios.
Los fixtures inyectan las cabeceras de identidad de GW en las llamadas locales
a NS. No prueban autenticación de servicio ni seguridad de invocación IAM,
diferidas por indicación del usuario.

| Variable por servicio | Uso |
| --- | --- |
| `QA_<MS\|SS\|US\|VS>_CONTEXT` | Directorio con Dockerfile. Incluye cambios locales sin commit. |
| `QA_<MS\|SS\|US\|VS>_REPO` | URL Git. Por defecto usa el repo correspondiente de Discord-Orbs en GitHub. |
| `QA_<MS\|SS\|US\|VS>_BRANCH` | Rama a clonar. Por defecto `main`, con `chore/deploy-azure` para VS. |
| `QA_<MS\|SS\|US\|VS>_COMMIT` | SHA completo opcional que pertenece a la rama. |

Ejemplo con ramas remotas de despliegue y la rama de VS que publica
`voice.push.call-ringing.v1` mientras se integra a su rama de despliegue:

```bash
QA_MS_REPO=git@github.com-fiuba:Discord-Orbs/messaging-service.git \
QA_SS_REPO=git@github.com-fiuba:Discord-Orbs/server-service.git \
QA_SS_BRANCH=chore/deploy-azure \
QA_US_REPO=git@github.com-fiuba:Discord-Orbs/user-service.git \
QA_US_BRANCH=chore/deploy-azure \
QA_VS_REPO=git@github.com-fiuba:Discord-Orbs/voice-service.git \
QA_VS_BRANCH=feat/JIRA-398-push-de-llamada-entrante \
make test-qa
```

El runner imprime los SHA elegidos y señala los checkouts con cambios locales.
Para repos privados, usar el acceso Git de WSL. Los tests esperan revisiones que
implementen las capacidades de las feature flags de push y lectores.
Para incorporar un servicio adicional, declarar su configuración y contexto en
el Compose, incluir su fuente en `SERVICES` y agregar su base y probe si corresponde.

## Ciclo de vida y aislamiento

Una fixture pytest con alcance de sesión levanta un proyecto Compose por corrida.
Todos los casos reutilizan NS, MS, SS, US, VS, PostgreSQL, LavinMQ y Redis.
Los servicios tienen bases separadas. La fixture `qa_id` asigna usuarios, nombres y
tokens sintéticos por caso. Los casos AMQP usan colas de observación efímeras y IDs
de correlación propios. Los datos viven hasta el final de la suite. Compose elimina
contenedores, red y volúmenes al finalizar. Los puertos publicados son aleatorios y
están ligados a loopback. Ejecutar en un único proceso pytest para compartir el stack.

## Flujos cubiertos

- Crear cuentas en US, registrar dos instalaciones en NS y enviar un DM por WebSocket
  a MS. Verificar dos intentos del proveedor simulado de NS. Silenciar al autor y
  comprobar que se omite el DM siguiente.
- Crear un servidor y canal de texto en SS, publicar la consulta AMQP de lectores
  y verificar la respuesta correlacionada.
- Enviar un mensaje de canal desde MS y comprobar que NS consulta a SS y solo
  genera un intento para el lector con instalación. Probar los silencios de autor,
  canal y servidor, la invalidación tras expulsar al lector y el retiro del último
  binding. [Configuración de F4](channel-push.md)
- Iniciar una llamada privada real en VS, observar su evento en LavinMQ y
  verificar un envío al destino activo del destinatario a través de Expo
  simulado. Reentregar el evento y publicar uno vencido para comprobar que no
  generan envíos adicionales. MS sigue enviando `call-refresh` por WebSocket
  a ambos participantes durante el timbrado y el rechazo.

La suite firma JWT de prueba con una clave generada por corrida. La entrega push
se observa en el proveedor simulado y el flujo usa los servicios directamente.
