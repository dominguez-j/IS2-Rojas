# Dependencias de autenticación

El gateway usa Java 21, Spring Boot 4.0.8 y las versiones administradas por su BOM. No incorpora un
proveedor de identidad federado ni un servidor OAuth: el soporte *Resource Server* se usa para validar
JWT Bearer emitidos por el propio gateway.

| Dependencia | Propósito |
| --- | --- |
| `spring-boot-starter-security` | Autorización de rutas WebFlux y filtros de seguridad. Ya existía. |
| `spring-boot-starter-security-oauth2-resource-server` | Validación estándar de JWT Bearer, firma, vencimiento y respuesta 401. Incluye `spring-security-oauth2-jose` y Nimbus JOSE+JWT. |
| `spring-boot-starter-validation` | Validación declarativa del body del login; requests inválidas responden 400. |
| `spring-boot-starter-webclient` | Cliente HTTP reactivo autoconfigurado para consultar por HTTPS la verificación de identidad de users-service. |
| `spring-boot-starter-data-redis-reactive` | Limita solicitudes por IP también en el endpoint de login; ya existía. |

Se retiró `jjwt-api` 0.12.5: no se necesita mantener dos implementaciones JWT. Spring Security
incluye las interfaces `JwtEncoder` y `ReactiveJwtDecoder` para la emisión y validación local.

## Revisión de seguridad

- Spring Boot 4.0.7 administraba Spring Security 7.0.6, afectada por [avisos publicados en agosto de
  2026](https://spring.io/security/cve-2026-41707/). Se actualizó a Boot 4.0.8, cuyo árbol resuelve
  Spring Security 7.0.7, Reactor Netty 1.3.7 y Reactor Core 3.8.7, las versiones corregidas indicadas
  por los [avisos de Spring](https://spring.io/security/).
- El árbol también resuelve Nimbus JOSE+JWT 10.4 y Hibernate Validator 9.0.1.Final. No se encontró un
  aviso oficial vigente que afecte estas versiones en la revisión del 18 de septiembre de 2026.
- Ninguna revisión puntual garantiza ausencia de vulnerabilidades futuras. Hay que mantener alertas
  de dependencias activas y volver a auditar el árbol completo en CI y antes de cada release; una
  dependencia con aviso aplicable debe actualizarse o retirarse antes de publicar.

Comprobación local de versiones: `./mvnw dependency:tree`.
