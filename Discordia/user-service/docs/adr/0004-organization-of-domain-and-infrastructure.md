# ADR 0004: organización del dominio y la infraestructura

## Estado

Aceptada. Define la estructura general para código nuevo y refactors autorizados.
No exige migrar funcionalidades existentes como parte de otra historia.

## Decisión

Conservar arquitectura hexagonal y organizar las responsabilidades con esta estructura:

```text
com.discordia.user/
  domain/
    model/                         # entidades y objetos de valor
    policy/                        # reglas entre modelos y validaciones iniciales
      <módulo>/                    # políticas pequeñas con run(parámetros)
    port/out/                      # contratos de repositorio, sin Spring ni JPA
    exception/
  application/
    command/<operación>/           # command, interfaz y handler
    query/<operación>/             # query, interfaz y handler
    port/out/                      # capacidades externas: firma, mensajes, etc.
    result/
  adapter/out/persistence/
    entity/<módulo>/               # representación JPA del almacenamiento
    repository/<módulo>/           # Spring Data e implementaciones de puertos
    mapper/<módulo>/               # traducción entre JPA y dominio
  configuration/
    <módulo>/                      # beans y propiedades
    secrets/                       # contratos de vault y binding de configuración
    transactionalWrappers/         # límite transaccional compartido
      <módulo>/                    # wrappers que conservan las interfaces específicas
```

Los puertos de repositorio pertenecen a `domain/port/out`, expresan operaciones
necesarias para el núcleo y no extienden interfaces de Spring Data. Aplicación y
adaptadores dependen de estos contratos. Los puertos de otras capacidades externas
permanecen en aplicación cuando representan necesidades de sus casos de uso.
No mover todos los puertos al dominio por el solo hecho de ser interfaces.

Las entidades JPA van en `persistence/entity`, separadas de los modelos del dominio.
Las interfaces Spring Data y los adaptadores que implementan los puertos van en
`persistence/repository`. Los mappers van en `persistence/mapper`. Cada carpeta
puede agrupar por módulo para no mezclar funcionalidades.

La configuración se agrupa por módulo. Los wrappers se separan en
`configuration/transactionalWrappers/<módulo>`, uno por archivo. Pueden heredar un
límite transaccional común para comandos sin retorno; cada uno implementa la
interfaz específica del handler, que sigue siendo la dependencia del consumidor.
El bean expuesto es el wrapper y delega en la implementación de aplicación.
`@Transactional` queda en el método público compartido, fuera del núcleo. Los
wrappers y ese método deben permitir el proxy de Spring; probar tanto commit como
rollback invocando la interfaz concreta a través del contexto de Spring.
Las llamadas remotas lentas se realizan fuera de la transacción de base cuando no
necesitan participar en ella. No asumir que invocar una implementación directamente
o llamar un método desde el propio objeto activa el proxy transaccional.

### Migración gradual a anotaciones de Spring

El código nuevo puede declarar sus handlers directamente como beans y aplicar el
límite transaccional con anotaciones, sin crear un wrapper adicional. En el flujo
nuevo de miniaturas se usa `@Service` para el handler de comando y `@Transactional`
en su método público; la consulta usa `@Service` sin transacción. Los adaptadores de
persistencia del flujo usan `@Repository` y los componentes de invalidación o
mensajería usan `@Component`. Las clases que Spring debe proxificar no se declaran
`final`: `@Repository` participa en la traducción de excepciones de persistencia y
`@Transactional` requiere una subclase CGLIB cuando no hay interfaz de proxy.

Los wrappers existentes en `configuration/transactionalWrappers` se conservan sin
cambios. No se migran historias anteriores como efecto colateral de una tarea: la
adopción es incremental y cada flujo nuevo puede elegir el mecanismo anotado. La
coexistencia de ambos estilos es deliberada; la [guía de migración](../SPRING_ANNOTATION_MIGRATION.md)
resume las reglas y los límites.

## Configuración y secretos

Los adaptadores reciben configuración mediante interfaces agrupadas por capacidad,
como `AvatarSecretVault` o `RabbitSecretVault`, definidas en `configuration/secrets`.
El binding de Spring y los defaults operativos quedan en infraestructura; las clases
consumidoras pueden usar campos finales e inyección por constructor con Lombok.
Listeners y jobs consultan esos mismos beans para evitar repetir defaults en
anotaciones. Una configuración compartida debe mantener los destinos de las
funcionalidades existentes al incorporar nuevas capacidades.

El término vault no obliga a introducir un gestor externo de secretos: la
implementación actual recibe propiedades de entorno mediante Spring. Los nombres
de colas, exchanges e intervalos son configuración operativa y admiten defaults;
credenciales reales no reciben valores de desarrollo como fallback. Los vaults no
entran en dominio ni aplicación: configuración transforma sus valores a parámetros
propios del núcleo cuando un caso de uso los necesita. No generar `toString` sobre
proveedores que puedan almacenar credenciales.

Ver [CONFIGURATION_VAULTS.md](../CONFIGURATION_VAULTS.md) para el alcance implementado.

## Invariantes, políticas y unicidad

Una entidad u objeto de valor protege reglas sobre sus propios datos y transiciones.
Para hacer declarativa la construcción, las validaciones iniciales se extraen a
`domain/policy/<módulo>`, con operaciones como `AvatarBucketNamePolicy.run(bucket)`.
Reciben los valores o combinaciones de parámetros necesarios, no el modelo completo.
Son funciones sin estado, ejecutadas inmediatamente: `run` no implica ejecución en
otro hilo ni exige implementar `java.lang.Runnable`, cuyo método no recibe argumentos.
El constructor debe invocarlas siempre; no se permite construir un modelo inválido
por omitir una validación en un controller o handler. Las transiciones de negocio
continúan siendo operaciones del modelo; esta extracción no las traslada a aplicación.

Una regla que necesita comparar entidades, consultar disponibilidad o decidir sobre
relaciones pertenece a una política en `domain/policy`. El handler coordina la
consulta y persistencia; la política expresa la decisión de negocio. No introducir
Spring, JPA o acceso a SQL en los modelos ni convertir entidades en clientes de
repositorios para comprobar unicidad global.

Por ejemplo, un modelo puede validar que un username tenga formato correcto; una
regla que exige que no exista otro registro con ese username necesita conocimiento
de otros registros. Una consulta previa o política mejora la explicación del error,
pero no garantiza unicidad ante dos solicitudes simultáneas. Esa garantía requiere
restricciones en la base y una estrategia transaccional o de concurrencia acorde.
La persistencia refuerza la invariante; no reemplaza su definición en el dominio.

No crear una política vacía para cada modelo ni una clase por cada comprobación
trivial si pueden agruparse con significado. Extraer las validaciones iniciales
mantiene al modelo responsable de ejecutarlas. Los objetos que ya representan una
política también se ubican en `domain/policy`.

## Motivos y consecuencias

Separar contratos, almacenamiento, mapeo y transacciones permite seguir una operación
sin abrir archivos que mezclan responsabilidades. El núcleo conserva independencia
de infraestructura y las reglas reutilizables tienen un lugar explícito.

La adopción es incremental: al trabajar sobre un módulo, actualizar sus paquetes,
imports y tests sin refactorizar historias ajenas. La existencia temporal de paquetes
anteriores no habilita copiar su estructura para código nuevo. Esta decisión no
cambia por sí misma contratos HTTP, eventos ni esquema de base de datos.
