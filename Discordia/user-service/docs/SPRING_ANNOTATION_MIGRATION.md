# Migración gradual a anotaciones de Spring

El servicio mantiene dos formas de conectar casos de uso y transacciones:

1. **Wrappers existentes:** los handlers de avatar se crean en
   `configuration/transactionalWrappers/avatares` y el wrapper aplica el límite
   transaccional. Las historias anteriores siguen usando este mecanismo.
2. **Flujo nuevo de miniaturas:** los handlers se declaran como beans y aplican
   sus límites con anotaciones, sin un wrapper adicional.

La coexistencia es deliberada. No se migran historias anteriores como efecto
colateral de una tarea; cada flujo nuevo puede adoptar el estilo anotado y los
wrappers existentes se conservan hasta que exista una tarea específica de
migración.

## Reglas del flujo anotado

| Anotación | Uso en el flujo de miniaturas |
|---|---|
| `@Service` | Handler de comando y handler de consulta. |
| `@Transactional` | Solo el método público del handler de comando que escribe resultado e inbox. |
| `@Repository` | Adaptadores de persistencia del flujo. |
| `@Component` | Invalidación compartida y listener de mensajería. |

El handler de consulta no abre transacción: solo lee y firma. El handler de comando
bloquea al propietario, deduplica, persiste el resultado y registra el recibo antes
de que el listener confirme el mensaje.

## Clases proxificadas

Spring crea una subclase CGLIB cuando el bean requiere un proxy de clase. Una clase
`final` no puede proxificarse y el contexto falla. En este flujo:

- el handler anotado con `@Transactional` no es `final`;
- los adaptadores anotados con `@Repository` no son `final`, porque participan en
  la traducción de excepciones de persistencia;
- las clases sin proxy (`@Service` de consulta, `@Component` de invalidación)
  pueden permanecer `final`.

Si se agrega `@Transactional` o `@Repository` a una clase existente, revisar primero
si es `final` y si el proxy por interfaz o por clase es el adecuado.

## Límites

- No mover lógica de negocio a los adaptadores ni a los wrappers.
- No reemplazar todos los wrappers de una vez.
- No duplicar el límite transaccional: un flujo usa wrapper o anotación, no ambos
  para la misma operación.
- Mantener las llamadas remotas lentas fuera de la transacción.
- La decisión de arquitectura está en el
  [ADR 0004](adr/0004-organization-of-domain-and-infrastructure.md).
