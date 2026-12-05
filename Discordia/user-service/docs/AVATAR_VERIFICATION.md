# Verificación y dependencias del flujo de avatares

## Pruebas ejecutadas

Maven Wrapper `verify` terminó correctamente en ambos repositorios, sin reducir
el umbral de cobertura (70 %) ni omitir pruebas:

La evidencia de BIS corresponde al 2026-10-15. users-service se volvió a verificar
el 2026-10-16 sobre feat/JIRA-217-perfiles, después de integrar main y resolver
los conflictos con el refactor de dominio. Se conservaron selección mediante
model service, mantenimiento por use case y un único Clock compartido.

| Repositorio | Pruebas | Fallos / errores / omitidas | Cobertura de líneas |
|---|---:|---|---:|
| BIS | 140 | 0 / 0 / 0 | 92,24 % |
| users-service | 475 | 0 / 0 / 0 | 90,93 % |

Spotless y `git diff --check` pasaron. Se revisaron los enlaces documentales locales;
los contratos JSON/YAML se parsean y se comprueban también mediante tests.

Las pruebas PostgreSQL usan bases nuevas descartables con las migraciones reales.
Cubren conservación de outbox poblado, reconstrucción legacy, rollback ante conflictos,
números históricos conocidos, reclamos concurrentes, tokens obsoletos y reservas vencidas.

La prueba integrada usa PostgreSQL 18 y LavinMQ 2.0.0, este último fijado por digest
en `LavinFixture`, sin Compose ni volúmenes. Comprueba publicación JSON persistente,
confirmación, retorno mandatory sin binding y recuperación con el mismo event_id.
El entorno de tests necesita Docker Linux; puede descargar esas imágenes públicas.
La versión del broker de prueba no prescribe una versión de producción.

Los tests HTTP y de reglas cubren vencimiento exacto y tardío, conservación del vigente,
DELETE de intentos sin resultado y procesamiento con propietario inactivo.
GCS y la firma usan dobles: no se probó un recorrido cloud real completo, IAM, retención
ni las credenciales del entorno del usuario. No se ejecutaron migraciones en bases reales.

## Alcance de la consulta de seguridad — 2026-10-15

No se modificaron el POM ni las versiones de dependencias en esta implementación.
Se resolvió el árbol completo de ambos repositorios mediante Maven Wrapper y se
consultó OSV por 392 combinaciones de nombre/versión públicas, incluidos tests y
los procesadores MapStruct y Lombok binding. No se enviaron datos de aplicación.

En las 271 coordenadas del árbol de BIS no se obtuvieron avisos en esa consulta.
En users-service (256 coordenadas) se señalaron las siguientes 12 coordenadas
preexistentes. Esto no evalúa explotabilidad ni reemplaza una auditoría NVD,
del contenedor o del despliegue. Un resultado vacío tampoco garantiza seguridad.

| Dependencia y versión señaladas | Avisos OSV |
|---|---|
| `com.fasterxml.jackson.core:jackson-core` · `2.21.4` | [GHSA-7hhh-6rmp-j9qf](https://osv.dev/vulnerability/GHSA-7hhh-6rmp-j9qf), [GHSA-p6pp-m3f8-5c89](https://osv.dev/vulnerability/GHSA-p6pp-m3f8-5c89) |
| `com.fasterxml.jackson.core:jackson-databind` · `2.21.4` | [GHSA-5gvw-p9qm-jgwh](https://osv.dev/vulnerability/GHSA-5gvw-p9qm-jgwh), [GHSA-5jmj-h7xm-6q6v](https://osv.dev/vulnerability/GHSA-5jmj-h7xm-6q6v), [GHSA-cxp5-3px4-pw24](https://osv.dev/vulnerability/GHSA-cxp5-3px4-pw24), [GHSA-gx83-3vf8-gh7j](https://osv.dev/vulnerability/GHSA-gx83-3vf8-gh7j), [GHSA-mhm7-754m-9p8w](https://osv.dev/vulnerability/GHSA-mhm7-754m-9p8w), [GHSA-q4xh-88c3-wmh7](https://osv.dev/vulnerability/GHSA-q4xh-88c3-wmh7), [GHSA-vvgp-rfg2-7rr6](https://osv.dev/vulnerability/GHSA-vvgp-rfg2-7rr6), [GHSA-wjgm-6hv5-3cvf](https://osv.dev/vulnerability/GHSA-wjgm-6hv5-3cvf), [GHSA-wv8q-qhhj-9h54](https://osv.dev/vulnerability/GHSA-wv8q-qhhj-9h54) |
| `com.rabbitmq:amqp-client` · `5.27.1` | [GHSA-5m9f-rphj-c435](https://osv.dev/vulnerability/GHSA-5m9f-rphj-c435), [GHSA-5xwg-cfvj-gff5](https://osv.dev/vulnerability/GHSA-5xwg-cfvj-gff5), [GHSA-68mj-5wr7-6fgg](https://osv.dev/vulnerability/GHSA-68mj-5wr7-6fgg), [GHSA-6g32-pxv4-2wfj](https://osv.dev/vulnerability/GHSA-6g32-pxv4-2wfj), [GHSA-7822-rcf6-97fx](https://osv.dev/vulnerability/GHSA-7822-rcf6-97fx), [GHSA-93j5-89vc-pph4](https://osv.dev/vulnerability/GHSA-93j5-89vc-pph4), [GHSA-cqgh-8p3p-mx4m](https://osv.dev/vulnerability/GHSA-cqgh-8p3p-mx4m), [GHSA-h6w7-qmcm-q6xr](https://osv.dev/vulnerability/GHSA-h6w7-qmcm-q6xr), [GHSA-jh4v-gfqj-7rhx](https://osv.dev/vulnerability/GHSA-jh4v-gfqj-7rhx), [GHSA-qx7j-jv8m-fppr](https://osv.dev/vulnerability/GHSA-qx7j-jv8m-fppr) |
| `io.netty:netty-codec-compression` · `4.2.15.Final` | [GHSA-558v-64gr-wgg4](https://osv.dev/vulnerability/GHSA-558v-64gr-wgg4) |
| `io.netty:netty-handler` · `4.2.15.Final` | [GHSA-c4c3-7fpv-j4q5](https://osv.dev/vulnerability/GHSA-c4c3-7fpv-j4q5), [GHSA-fccg-mwvh-qqg4](https://osv.dev/vulnerability/GHSA-fccg-mwvh-qqg4) |
| `io.opentelemetry:opentelemetry-api` · `1.55.0` | [GHSA-rcgg-9c38-7xpx](https://osv.dev/vulnerability/GHSA-rcgg-9c38-7xpx) |
| `org.apache.logging.log4j:log4j-api` · `2.25.4` | [GHSA-qv9r-c865-cp47](https://osv.dev/vulnerability/GHSA-qv9r-c865-cp47) |
| `org.postgresql:postgresql` · `42.7.11` | [GHSA-j92g-9f8w-j867](https://osv.dev/vulnerability/GHSA-j92g-9f8w-j867) |
| `org.springframework:spring-webmvc` · `7.0.8` | [GHSA-j9f9-w8pj-32f8](https://osv.dev/vulnerability/GHSA-j9f9-w8pj-32f8), [GHSA-pc63-qcmh-9cmg](https://osv.dev/vulnerability/GHSA-pc63-qcmh-9cmg) |
| `org.springframework.security:spring-security-web` · `7.0.5` | [GHSA-x2r2-rvhq-2mqv](https://osv.dev/vulnerability/GHSA-x2r2-rvhq-2mqv) |
| `tools.jackson.core:jackson-core` · `3.1.4` | [GHSA-7hhh-6rmp-j9qf](https://osv.dev/vulnerability/GHSA-7hhh-6rmp-j9qf), [GHSA-p6pp-m3f8-5c89](https://osv.dev/vulnerability/GHSA-p6pp-m3f8-5c89) |
| `tools.jackson.core:jackson-databind` · `3.1.4` | [GHSA-5gvw-p9qm-jgwh](https://osv.dev/vulnerability/GHSA-5gvw-p9qm-jgwh), [GHSA-cxp5-3px4-pw24](https://osv.dev/vulnerability/GHSA-cxp5-3px4-pw24), [GHSA-gx83-3vf8-gh7j](https://osv.dev/vulnerability/GHSA-gx83-3vf8-gh7j), [GHSA-q4xh-88c3-wmh7](https://osv.dev/vulnerability/GHSA-q4xh-88c3-wmh7), [GHSA-vvgp-rfg2-7rr6](https://osv.dev/vulnerability/GHSA-vvgp-rfg2-7rr6), [GHSA-wjgm-6hv5-3cvf](https://osv.dev/vulnerability/GHSA-wjgm-6hv5-3cvf), [GHSA-wv8q-qhhj-9h54](https://osv.dev/vulnerability/GHSA-wv8q-qhhj-9h54) |

Se conserva el resultado local de la consulta en
`target/avatar-dependencies-osv.json` (generado, no versionado).
No se agregaron suppressions ni se redujeron controles para ocultar los hallazgos.
Su corrección requiere una revisión de dependencias aparte; esta entrega no
incluye una afirmación de ausencia de vulnerabilidades en users-service.
