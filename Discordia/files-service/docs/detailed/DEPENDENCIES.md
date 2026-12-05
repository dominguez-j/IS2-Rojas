# Dependencias y verificación de seguridad

## Base del repositorio

Java 21, Spring Boot **4.0.8** y Maven Wrapper 3.3.4 con Maven 3.9.9.
El POM y su árbol resuelto determinan las versiones del servicio.

| Capacidad | Dependencia / versión | Motivo |
|---|---|---|
| Framework | Boot 4.0.8, Framework 7.0.9, Security 7.0.7 | BOM Boot, gestión de familias Spring por el BOM |
| Mensajería interna | starter AMQP 4.0.8, cliente Rabbit 5.37.0 | Contratos AMQP sobre LavinMQ y correcciones de seguridad |
| GCS | libraries-bom 26.90.0, Storage 2.75.0 | SDK oficial y familia Google alineada |
| Pub/Sub | SDK 1.157.0, gRPC OkHttp 1.83.0 y Protobuf 4.33.6 | StreamingPull acotado; transporte sombreado excluido |
| Imágenes | TwelveMonkeys imageio-webp 3.15.2 | Leer WebP; PNG/JPEG disponibles en ImageIO JDK |
| Transformación externa de TN | ImageKit image-kit-java-core 3.7.1 | Helper oficial de URL/firma, sin cliente REST OkHttp adicional; transformación opt-in |
| Mappings | MapStruct API/procesador 1.6.3 | Mappings declarativos repetitivos |
| Boilerplate | Lombok 1.18.46, binding 0.2.0 | Builders/constructores y orden correcto de procesadores |
| JSON Boot | Jackson BOM 3.1.7 | Correcciones en core/databind de la línea 3.1 |
| JSON SDK/compatibilidad | Jackson 2 BOM 2.21.7 | GCS y bibliotecas que aún necesitan Jackson 2 |
| Telemetría transitiva | OpenTelemetry BOM 1.67.0 | Acotar parsing de tracestate/baggage y alinear API/context/SDK |
| Colecciones transitivas | Guava 33.7.2-jre | Acotar asignaciones durante deserialización nativa |
| HTTP servidor | Tomcat 11.0.26 | Corregir los avisos reportados por Mend y alinear core/el/websocket |
| Logging | Logback 1.6.5 | Corregir CVE-2026-19880 y su corrección posterior CVE-2026-104721, core/classic alineados |
| Persistencia propia | JPA/Hibernate, PostgreSQL, starter Flyway, módulo PostgreSQL | Migraciones V1–V23 y repositorios de coordinación; activación opt-in |
| HTTP técnico | MVC, Actuator, Validation, OAuth2 Resource Server, springdoc 3.1.1 | Mantener esqueleto de health/seguridad y compilación |
| Tests | Boot Test/MVC Test, Security Test, H2, AssertJ y Docker CLI + PostgreSQL real | Salud y concurrencia real sin infraestructura cloud |


## Transporte y pruebas

GCS utiliza HTTP/JSON con `StorageOptions.http()`. Pub/Sub utiliza StreamingPull
con el SDK oficial y gRPC OkHttp. Ambos excluyen `grpc-netty-shaded`: el transporte
sombreado incorpora clases Netty que no se corrigen cambiando el BOM Netty normal.
No agregar `grpc-netty` ni reintroducir el transporte sombreado sin revisar
necesidad, bytecode empaquetado y avisos de seguridad.

La fixture de persistencia usa Docker CLI con PostgreSQL descartable, puerto
loopback efímero y limpieza de su propio contenedor. No usa SDK Docker, no lee
Compose ni archivos de entorno y no conecta a Neon. H2 solo cubre pruebas de salud;
no acredita locks ni `SKIP LOCKED`. Las pruebas de GCS usan dobles. `-Dbis.test.lavinmq=true` activa las pruebas con el broker aislado.

TwelveMonkeys está disponible para WebP. La validación de imágenes usa políticas
propias de firma y estructura, no decodifica todos los píxeles ni escribe WebP.
Logging usa SLF4J/Logback y ECS; no hay instrumentación ni exportación OpenTelemetry.

## Gestión de seguridad

Jackson 3, Rabbit, Tomcat y Logback se gestionan mediante propiedades del parent.
Jackson 2 y OpenTelemetry se importan antes del BOM Google para que sus versiones
prevalezcan sobre imports solapados. Mantener alineadas las familias completas:
core/databind, API/context/SDK, core/EL/WebSocket y core/classic, respectivamente.
Guava tiene una entrada explícita en dependencyManagement para aplicar la corrección
de deserialización con los SDK Google. Spring y AssertJ siguen el BOM Boot. No suprimir avisos para aprobar la verificación.

Las razones de los overrides incluyen deserialización y DoS en Jackson, TLS y
procesamiento de entradas en Rabbit, parsing de tracestate/baggage en OpenTelemetry,
asignaciones durante deserialización en Guava y
correcciones de Tomcat/Logback. Fuentes para revisarlos:
[Jackson](https://github.com/FasterXML/jackson-core/security/advisories),
[Rabbit](https://github.com/rabbitmq/rabbitmq-java-client/security/advisories),
[OpenTelemetry](https://github.com/open-telemetry/opentelemetry-java/security/advisories/GHSA-rcgg-9c38-7xpx),
[tracestate OpenTelemetry](https://github.com/open-telemetry/opentelemetry-java/security/advisories/GHSA-ccrj-gw8r-854m),
[Guava](https://github.com/google/guava/security/advisories/GHSA-xxph-c9ww-hj94),
[Logback](https://logback.qos.ch/news.html) y
[Tomcat](https://tomcat.apache.org/security-11.html).

Una consulta OSV sin avisos no certifica ausencia de vulnerabilidades. Combinar
el árbol completo con avisos de proveedores y análisis de bibliotecas sombreadas.
Reauditar al cambiar dependencias y antes de publicar. La revisión de coordenadas
no cubre por sí sola contenedores, JDK, Maven/plugins ni sus árboles internos.
Los informes son temporales y quedan en `target/`, sin versionarlos.
El árbol de miniaturas se registra en `target/thumbnail-dependencies.json`; la
consulta OSV incluye sus 275 coordenadas y dos procesadores adicionales, sin
hallazgos reportados. No acredita auditoría NVD completa. El helper usa la URL
absoluta del Web Proxy y no modifica el resultado firmado. La integración real
de animaciones, permisos y vencimientos se verifica durante el despliegue manual.
No presentar resultados de otra ejecución como una auditoría del estado actual.

## Repetir la consulta OSV

Resolver siempre el árbol nuevo en el entorno donde funciona el agente. Cambiar
de entorno solo por indicación/autorización del usuario; si falla el nativo,
solicitar permiso antes de cambiar cuando no exista autorización previa.
No auditar el POM sin sus transitivas. Ejemplos para shell compatible con Bash
(en Windows nativo usar `mvnw.cmd` y adaptar la sintaxis):

```bash
./mvnw -B -ntp dependency:tree -DoutputType=json -DoutputFile=target/dependency-tree.json
./mvnw -B -ntp help:effective-pom -Doutput=target/effective-pom.xml
```

Con Python 3 estándar, ejecutar este bloque en la raíz. Envía solo coordenadas
públicas; falla ante advisories, errores de red o paginación no procesada. Al
actualizar procesadores, ajustar sus versiones consultadas al POM efectivo.

```bash
python3 - <<'PY'
import json, urllib.request
from pathlib import Path
from datetime import datetime, timezone
root = json.loads(Path('target/dependency-tree.json').read_text())
packages = set()
def walk(node):
    for child in node.get('children', []):
        packages.add((child['groupId'] + ':' + child['artifactId'], child['version']))
        walk(child)
walk(root)
packages.update({('org.mapstruct:mapstruct-processor', '1.6.3'),
                 ('org.projectlombok:lombok-mapstruct-binding', '0.2.0')})
ordered, results = sorted(packages), []
for offset in range(0, len(ordered), 100):
    chunk = ordered[offset:offset + 100]
    body = {'queries': [{'package': {'ecosystem': 'Maven', 'name': name},
                         'version': version} for name, version in chunk]}
    request = urllib.request.Request('https://api.osv.dev/v1/querybatch',
        data=json.dumps(body).encode(), headers={'Content-Type': 'application/json'})
    with urllib.request.urlopen(request, timeout=90) as response:
        data = json.load(response)
    assert len(data['results']) == len(chunk)
    for (name, version), result in zip(chunk, data['results']):
        assert not result.get('next_page_token'), 'Unprocessed OSV page'
        results.append({'package': name, 'version': version, **result})
report = {'at': datetime.now(timezone.utc).isoformat(),
          'count': len(ordered), 'results': results}
Path('target/osv-report.json').write_text(json.dumps(report, indent=2) + '\n')
findings = [r for r in results if r.get('vulns')]
print(json.dumps({'count': len(ordered), 'findings': findings}, indent=2))
raise SystemExit(bool(findings))
PY
```

## Auditoría adicional NVD/Dependency-Check

Perfil Maven `security-audit` con Dependency-Check **13.0.0**, `failBuildOnCVSS=0`,
`failOnError=true`, scopes test/provided incluidos, sin suppressions locales.
No está enlazado al build normal ni al CI. Requiere una clave NVD y una
base de avisos actualizada; un fallo de actualización o una caché incompleta
no acreditan una auditoría exitosa. No hay una auditoría NVD completa acreditada.

### Resolución del plugin en el IDE

`org.owasp:dependency-check-maven:13.0.0` se configura en el perfil Maven `security-audit`.

Si el IDE indica «plugin not found», recargar el proyecto Maven y verificar que
su Maven use el Wrapper, JDK 21 y acceso a Central sin modo offline. En el entorno
del IDE ejecutar una resolución forzada (usar `mvnw.cmd` en Windows nativo):

```bash
./mvnw -U org.owasp:dependency-check-maven:13.0.0:help
```

Si falla, revisar el diagnóstico de repositorio/conectividad o caché local en ese
entorno; la resolución en otro entorno no acredita la configuración Maven del IDE. No borrar
toda la caché por defecto ni leer archivos de entorno o imprimir credenciales.
El goal `help` prueba resolución, no realiza un análisis de vulnerabilidades.
Artefacto: [POM publicado en Central](https://repo.maven.apache.org/maven2/org/owasp/dependency-check-maven/13.0.0/dependency-check-maven-13.0.0.pom).

```bash
./mvnw -Psecurity-audit verify
```

Este perfil requiere `NVD_API_KEY` no vacía en entorno, conectividad y caché
actualizada. No ejecutar con una clave ausente.
El usuario configura las variables y ejecuta la auditoría según
[CONFIGURATION.md](CONFIGURATION.md); el agente no lee `.env`/`.env.*` (excepto
`.env.example`), no pide permiso para leerlos ni solicita los valores.
OSS Index requiere credenciales externas en Maven
settings/configuración del plugin según su documentación. No guardar secretos
en el POM, scripts, línea de comando o reportes versionados; no convertir fallos
de actualización en resultados exitosos. Reportes HTML/JSON en `target/`.

Fuentes de metodología:
[Google BOM](https://docs.cloud.google.com/java/docs/bom),
[TwelveMonkeys](https://github.com/haraldk/TwelveMonkeys),
[API OSV](https://google.github.io/osv.dev/api/),
[Dependency-Check](https://dependency-check.github.io/DependencyCheck/dependency-check-maven/configuration.html).
