# API Gateway

## Maven Wrapper

El repo incluye `mvnw` / `mvnw.cmd` (Maven Wrapper 3.3.4, fijado en `.mvn/wrapper/maven-wrapper.properties` a Maven 3.9.9). Usar siempre `./mvnw` en vez de `mvn` — así todos en el equipo y el CI corren exactamente la misma versión de Maven, sin depender de lo que cada uno tenga instalado localmente. No hace falta tener Maven instalado: la primera vez que se corre `./mvnw`, el script descarga esa versión automáticamente.

## Setup local

Con Docker:

```
make up
```

Sin Docker:

```
make run
```

Copiá `.env.example` a `.env` y completá `REDIS_URL` y `DISCORDIA_JWT_SECRET` antes de usar Docker Compose.

El gateway incorpora el rol global devuelto por User Service en el claim JWT `roles`. Las rutas
`/api/v1/admin/**` requieren `STAFF`; las consultas de usuarios y servidores se enrutan a sus
servicios propietarios y los resúmenes de actividad de expedientes se enrutan a Messaging Service.
El namespace `auth:v4` de refresh tokens conserva el rol durante la
rotación, por lo que los tokens almacenados con versiones anteriores dejan de ser válidos.

### Persistencia del selector de cuentas

`ACCOUNT_SWITCHER_ENABLED` viene desactivado. Al activarlo, GW ejecuta Flyway
al arrancar mediante `DEVICE_ACCOUNTS_JDBC_URL` y usa `DEVICE_ACCOUNTS_R2DBC_URL`
para las operaciones reactivas. Ambas URLs apuntan a la misma base y esquema
propios del GW. Configurar `DEVICE_ACCOUNTS_DB_USERNAME` y
`DEVICE_ACCOUNTS_DB_PASSWORD` con un rol con permisos sobre ese esquema.
El cupo por instalación es `DEVICE_ACCOUNT_LIMIT` (5) y la vigencia desde el
último uso autenticado del contexto es `DEVICE_CONTEXT_TTL` (`P90D`). Las
operaciones internas tienen un presupuesto configurable `DEVICE_ACCOUNTS_IO_TIMEOUT`
(`PT2S`). En el modo habilitado, `/readyz` también comprueba PostgreSQL.
Ver el [contrato del selector](docs/AUTHENTICATION.md#selector-de-cuentas-por-instalación).

Para ejecutar las pruebas SQL también fuera de CI, definir
`GW_TEST_POSTGRES_JDBC_URL`, `GW_TEST_POSTGRES_R2DBC_URL`,
`GW_TEST_POSTGRES_USERNAME` y `GW_TEST_POSTGRES_PASSWORD` en un PostgreSQL aislado.
Las pruebas crean y eliminan un esquema temporal en esa base. Con esas variables
configuradas y `GW_TEST_REDIS_URL` apuntando a un Redis aislado, `./mvnw verify`
incluye las pruebas HTTP del selector y comprueba formato y cobertura.

Los retiros intentan publicar el evento durante la petición. El barrido corre
a las 09:00 y las 21:00 de Buenos Aires con `DEVICE_ACCOUNTS_MAINTENANCE_CRON`.
Usar `-` para desactivarlo. Recupera los avisos pendientes y retira por lotes
los vínculos de instalaciones vencidas. La purga requiere una retención mínima
de `DEVICE_ACCOUNTS_EXPIRED_RETENTION` (`P1D` por defecto), el retiro de todos
los vínculos y la confirmación del broker para sus eventos.

## Deploy en Cloud Run

El contenedor escucha el `PORT` inyectado por Cloud Run y permite configurar por entorno los destinos de los microservicios, Redis, JWT y CORS. La guía completa está en [docs/CLOUD_RUN.md](docs/CLOUD_RUN.md).

Resumen del despliegue desde esta carpeta:

```bash
cp cloudrun.env.example.yaml cloudrun.env.yaml
# completar cloudrun.env.yaml con las URLs reales

gcloud run deploy discordia-gateway \
  --source . \
  --region REGION \
  --allow-unauthenticated \
  --port 8080 \
  --env-vars-file cloudrun.env.yaml \
  --set-secrets DISCORDIA_JWT_SECRET=discordia-gateway-jwt:1,REDIS_URL=discordia-redis-url:1,INTERNAL_IDENTITY_SECRET=discordia-internal-identity:1
```

`cloudrun.env.yaml` está ignorado por Git. Los secretos se cargan desde Secret Manager y no deben guardarse en ese archivo.

## Comandos

| Comando      | Qué hace                                                                          |
|--------------|-----------------------------------------------------------------------------------|
| `make logs`  | Muestra los logs de los servicios                                                 |
| `make run`   | Levanta la app sin Docker                                                         |
| `make test`  | Corre los tests                                                                   |
| `make lint`  | Valida el formato de código (Spotless) sin modificar nada — es lo que corre el CI |
| `make fmt`   | Autoformatea el código                                                            |
| `make build` | Empaqueta el `.jar`                                                               |
| `make clean` | Elimina los contenedores y volúmenes                                              |
| `make up`    | Levanta el compose                                                                |
| `make down`  | Para el compose                                                                   |

## Pre-commit

```
pip install pre-commit
pre-commit install
```

A partir de ahí, cada commit corre automáticamente el chequeo de formato y los hooks genéricos (trailing whitespace, archivos grandes, claves privadas) antes de dejarte commitear.
