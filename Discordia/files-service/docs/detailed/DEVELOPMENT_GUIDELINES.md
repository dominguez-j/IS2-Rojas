# Guías de desarrollo

Leer [arquitectura](../../ARCHITECTURE.md), [ADR](../adr/0001-avatar-lifecycle.md)
y [contratos](../../contracts/README.md) antes de implementar.

## Entorno y archivos

Usar el entorno donde funciona el agente. Cambiar a WSL u otra herramienta solo
por indicación del usuario o con autorización previa. Si el nativo falla, explicar
el problema y solicitar permiso antes de cambiar; un ejemplo Bash en la documentación
no autoriza el cambio. Mantener Maven Wrapper (`mvnw.cmd` en Windows nativo).

No leer `.env` ni `.env.*` excepto `.env.example`, tampoco mediante búsquedas,
diffs o logs. No pedir permiso para leerlos ni solicitar sus valores. Las operaciones
con variables sensibles las ejecuta el usuario con instrucciones del agente;
ver [CONFIGURATION.md](CONFIGURATION.md). Descartar cualquier valor recibido al
terminar la labor, sin reproducirlo ni guardarlo en archivos, resúmenes o memoria.

Cuando se agregue contenido a una carpeta con `.gitkeep`, eliminar el placeholder
en el mismo cambio, incluso si se pobló mediante subcarpetas. No quitar los de
carpetas que siguen vacías.

## Comunicación

**Async-first** entre servicios: eventos/comandos internos vía LavinMQ. Toda llamada
HTTP a otro microservicio debe justificarse en un ADR con necesidad, alternativas
y consecuencias; sin justificación válida, modelar asincronismo. Google→FS utiliza
entrega directa administrada por Google; no requiere pasar por LavinMQ. Ver
[ADR 0002](../adr/0002-service-boundaries.md).

## Construcción y separación de responsabilidades

- Java 21 declarativo y handlers pequeños. Dominio modela el problema; aplicación
  modela la coordinación, incluidas tareas. En ambas capas se admite `model/`,
  `model/valueObject/`, `policy/` y `modelService/` según necesidad; sus modelos
  protegen invariantes y transiciones, sin depender de infraestructura.
- Los value objects validan su construcción. Extraer validaciones complejas a
  clases de `policy/` puras y sin estado; usar métodos estáticos para reglas
  sin variantes y strategy/factory para políticas de formatos; invocarlas desde
  modelos/value objects. Mantener validaciones simples legibles en el propio tipo.
  No crear una clase por cada comprobación trivial ni saltar reglas con builders.
- Admitir `modelService/` en dominio y aplicación para reglas entre modelos que
  no pertenecen a uno solo. No vaciar los modelos de comportamiento ni ejecutar
  integraciones desde estos servicios; los usecases coordinan los puertos externos.
  No replicar todavía esta estructura de modelos en adaptadores.
- Lombok obligatorio: campos finales, inyección por constructor
  (`@RequiredArgsConstructor`) y builders cuando aporten claridad, sin saltar
  validaciones. Evitar `@Data` indiscriminado en JPA y `toString` de secretos.
- Usar `builder/` y `factory/` opcionales en `domain`, `application` y `adapter`
  cuando una construcción extensa, reutilizada o separable del invocador mejore
  legibilidad. Builder organiza pasos/parametrización; factory encapsula una
  creación o selección de implementación. Ambos requieren interfaz + `Impl`.
  La implementación permanece en la capa cuya responsabilidad representa;
  no introducir dependencias de adaptadores en dominio/aplicación ni permitir
  saltar invariantes. No crear patrones para construcciones triviales.
  Esta regla aplica a builders/factories extraídos como componentes; `@Builder`
  generado por Lombok para un DTO simple no requiere una interfaz artificial.
- MapStruct obligatorio para mappings repetitivos. API/procesador en la misma
  versión y `lombok-mapstruct-binding` en annotation processors. Configurar errores
  de campos sin mapear cuando corresponda; los mappings no deciden negocio.
- Listeners/controllers de negocio traducen, validan y delegan en AdapterService,
  que solo llama al ApplicationService del flujo. Probes técnicas no exigen
  una fachada de negocio. La fachada solo delega a usecases del flujo completo.
  Queries leen sin escribir; commands modifican la base. Ninguno invoca otros
  commands/queries ni logging o integraciones. Organizar ambos y los usecases por
  `<flujo>/<operacion>/`. Resultados en `application/result/`; usecases combinan responsabilidades.
  Dominio/aplicación no dependen de DTOs de transporte, Spring, JPA, Rabbit o GCS.
  Spring Data y entidades viven en adaptadores.
- Wrappers transaccionales por usecase/módulo en configuración con
  `TransactionTemplate`; probar commit/rollback por su interfaz. No sostener
  transacciones durante GCS, broker o decodificación; el usecase de flujo orquesta esas
  llamadas afuera. Los logs de éxito se emiten después del commit.
- Configuración por capacidad y defaults centralizados, sin credenciales fallback.
  Vaults son interfaces de configuración, no implican un gestor externo. Convertir
  configuración a parámetros del núcleo.
- Distinguir rechazo de contenido y fallos transitorios de infraestructura.
  Acotar reintentos, conservar identidad y registrar fallos permanentes para revisión.
- Antes de decodificar, definir límites de bytes, dimensiones, píxeles, memoria y
  tiempo: 5.000.000 bytes no evitan dimensiones excesivas. No incorporar codecs
  nativos ni comandos externos sin decisión documentada.
- Tests de reglas, formatos, inválidos, duplicados/conflictos, caída entre copia y
  publicación, generaciones cambiadas, borrado parcial y `not_before`. Agregar
  integraciones con infraestructura cuando se necesiten, no anticipadamente.
- `./mvnw verify`, Spotless y JaCoCo mínimo 70% deben pasar; no reducir cobertura
  ni excluir clases para disfrazarla. Auditar cambios según
  [DEPENDENCIES.md](DEPENDENCIES.md).

Los [contratos locales de avatar](../../contracts/README.md) definen la integración con el servicio de perfiles;
no modificar el otro servicio sin autorización. Consultar
[política de documentación](../DOCUMENTATION_GUIDELINES.md) y
[coordinación de operaciones](OPERATION_COORDINATION.md) antes de
resolver una elección abierta: revisar acuerdos previos, comparar alternativas
y preguntar al usuario cómo continuar.

[Convenciones de implementación](IMPLEMENTATION_CONVENTIONS.md): Optional, enums
como value objects, excepciones descriptivas, estilo funcional, construcción de
strings, SOLID y patrones. [Logging](LOGGING.md): JSON, niveles y correlación sin OTel.
