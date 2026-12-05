# ADR 0001: Eliminación de servidores

## Estado

Aceptado

## Contexto

Se busca definir un mecanismo para la eliminación de servidores de Discordia.

## Decisión

Se decide implementar un borrado físico de los servidores en dos etapas.

### Etapa sincrónica
La primera etapa es la fase sincrónica, donde ante la petición del usuario de eliminar un servidor se da de alta una marca de borrado, lógica, para prevenir el uso del mismo durante el proceso de borrado. El usuario dueño del servidor solicita la baja por HTTP y todos los usuarios ven inmediatamente el efecto del borrado lógico.

Seguido a la baja lógica del servidor, se da de alta una tarea de limpieza del servidor, que se ejecutará de forma asincrónica.

### Etapa asincrónica
La segunda etapa es la fase asincrónica. Cada instancia de servicio de servidores tiene un proceso que se ejcuta periódicamente y reclama tareas de limpieza de servidores pendientes. Luego de reclamarlas, ejecuta la baja física indicada por cada una.

Se incorpora un mecanismo de *lock* no bloqueante para los procesos, de modo que cada uno puede reclamar tareas sin detenerse a esperar que un registro de tarea se libere. Se define un *batch* de tareas de tamaño fijo, igual para todas las instancias pero no limitante.

Adicionalmente, a cada tarea de baja se le asigna un *token* de propiedad, para administrar exclusividad de las tareas por cada instancia del servicio y, a la vez, permitir reintentos de tareas parcialmente completadas tras caídas de servicios.

Las instancias deberán reclamar tareas con un *token* por un tiempo determinado, que puede ser extendido indefinidamente. Periódicamente cada instancia intentará reclamar tareas sin propietario o cuyo *token* ya haya vencido. Si una instancia cae y deja una tarea sin completar, eventualmente el *token* de la tarea vencerá y podrá ser reclamada por otra instancia.

#### Argumentos de la decisión

Asumimos que la información de los servidores es prescindible una vez eliminados, dado que no hay épica acerca de la reactivación de servidores en el contrato estipulado.

Además, el alcance de la aplicación es limitado, por lo que incluso si perdemos información realizando borrados físicos no proyectamos necesitarla en el futuro, y el coste técnico y monetario de implementar mecanismos de restitución no se justifica frente a esta situación.

### Alternativas consideradas

El sistema descrito previamente, compuesto por esas 2 fases, fue la única consideración para este proceso, debido a que la eliminación de un servidor es costosa y puede demorar mucho si se hiciera netamente de forma bloqueante. Sin embargo, consideramos alternativas para el mecanismo de baja específico.

Todas las siguientes alternativas fueron descartadas por motivos que incluyen el siguiente: no hay historia de usuario que requiera almacenar datos históricos de servidores ni reactivarlos.

#### Borrado lógico

En vez de eliminar físicamente los servidores de la base de datos, se marcarían los registros a eliminar, que comprenden más que los servidores, como 'eliminados lógicamente'.

Fue considerada porque permitiría reactivar cualquier servidor en su estado exacto al momento de la eliminación, y para evitar perder registros históricos potencialmente valiosos.

Se decidió no implementarlo porque sin una medida de limpieza eventual de la base de datos principal, se tendrían potencialmente muchos registros sin uso, ralentizando las consultas a la base de datos.

#### Borrado lógico con limpieza eventual

Es una estrategia derivada de la anterior. La diferencia es que se implementaría un mecanismo para limpiar registros no usados cuando el almacenamiento excediera cierto umbral o haya pasado suficiente tiempo desde su eliminación lógica.

Permite amortiguar el efecto de los registros excesivos sin uso en la base de datos principal.

Se decidió no implementarlo porque la eliminación de registros también reduce la utilidad del almacenamiento de datos históricos. Es un punto medio entre consumo de disco e historización que consideramos que no se adaptaba a nuestras necesidades ni expectativas de la historia de usuario.

#### Borrado físico con movimiento a base de datos histórica

Es una estrategia derivada de la indicada en este ADR. Previo a la eliminación física de la información de un servidor, se realiza una copia exacta de su información a una base de datos histórica, dedicada para este tipo de datos y con baja frecuencia de acceso.

Fue considerada porque permitiría almacenar registros históricos a la vez que se evita dejarlos en la base de datos principal. Podrían incluso almacenarse registros históricos de distintos tipos de elementos, no solo servidores, en la misma base de datos, dependiendo del volumen tratado.

Fue descartada porque requeriría una base de datos dedicada. El costo puede ser ínfimo para un proyecto de pequeña escala, pero con una cantidad razonable de usuarios y servidores podría requerirse almacenamiento más costoso.

#### Borrado físico con almacenamiento de *logs* para reconstrucción eventual

Es una estrategia similar a la previamente descrita. La diferencia es que en lugar de utilizar una base de datos dedicada a almacenamiento histórico, se tendrían tablas en la base de datos principal a donde se copiarían las entradas de servidores eliminados. Estas entradas las denominamos *logs*, y potencialmente se utilizarían además para la reconstrucción del servidor si fuera necesario reactivarlo.

Fue considerada porque soluciona el problema de historización y reconstrucción de registros eliminados físicamente. Además, dado que el volumen de servidores no se proyecta masivo, y que la inserción en esta tabla se haría de manera diferida, el cómputo asociado al proceso de copia es amortizado siempre que la aplicación no crezca demasiado.

La descartamos porque, de todas formas, habría que implementar un mecanismo de limpieza eventual de registros históricos para no saturar la tabla, o asumir el costo de toda la historia de servidores en una única tabla en la base de datos principal, lo que empeora si la aplicación escala mucho. Tendríamos que recaer en la estrategia de una base de datos dedicada.

## Consecuencias

La decisión tomada impacta de forma considerable en los siguientes dos aspectos:
1. No admitimos historización de servidores ni de su configuración ni estado asociado. Una vez eliminado un servidor, es perdido para siempre, y si esa información es necesaria algún día no estará disponible.
2. No admitimos restitución de servidores eliminados. Si la eliminación fue un error y se quiere restaurar el servidor, o si eventualmente se quiere restituir el servidor por cualquier otro motivo, no será posible.

Asimismo, impacta de forma positiva en los siguientes aspectos:
1. El almacenamiento es más barato y enfocado solo en los datos que consideramos necesarios para nuestra aplicación.
2. El mecanismo de eliminación es relativamente sencillo y no involucra más que las instancias del servicio y una base de datos única compartida.
