# Planes de presentación y navegación de cachés

Este documento contiene alternativas pendientes de decisión. Ninguna de las
soluciones visuales descritas aquí está implementada. Las cachés vigentes y sus
límites están en [Convenciones de caché](cache-conventions.md).

## 1. Destello de Cargando al cambiar de servidor

### Evidencia en el repositorio

- useMessagesViewModel activa loadingHistory en cada apertura/refresco, incluso
  con mensajes residentes. MessageList usa ese estado para insertar o cambiar
  el encabezado del historial.
- DirectoryEntry compara el tamaño presente con el solicitado. En un servidor
  que realmente tiene menos de diez canales, una ventana completa puede marcarse
  como incompleta durante el refresco porque la comparación usa diez en vez del
  total conocido. También hay cargas frías legítimas cuando solo existe disco.
- Agregar o retirar encabezados cambia la altura de la lista. Eso puede contribuir
  al reajuste del scroll; la reproducción visual debe confirmar cada recorrido.

### Alternativas

1. **Separar carga inicial, refresco y paginación (recomendada).** La caché válida,
   incluso una lista vacía confirmada, se muestra sin cartel de carga inicial.
   Un refresco conserva la presentación. Solo la falta de datos locales muestra
   Cargando; una paginación que espera datos usa su indicador de borde.
   En canales, comparar contra el total conocido disponible. No oculta fallos
   ni elimina la consulta remota.
2. **Retrasar el indicador**, por ejemplo 200 ms. Cancelar el temporizador al
   completar, navegar o desmontar. Evita avisos muy breves, pero una respuesta
   lenta sigue mostrando el indicador y no corrige por sí sola la mezcla de
   estados. Puede combinarse con la primera alternativa.
3. **Aviso de refresco en un espacio fijo del encabezado.** Un texto discreto
   Actualizando no desplaza filas; cargar por primera vez mantiene su feedback
   propio. Aporta visibilidad del estado a cambio de otro elemento permanente.
4. **Precargar el último canal del servidor.** Reduce cargas frías, con límites
   de solicitudes y cancelación por cuenta. Consume más red y almacenamiento;
   es un complemento y no garantiza eliminar el destello.

### Plan recomendado

1. Modelar explícitamente primera carga, copia disponible, refresco y paginación,
   sin sustituirlas por el único booleano loadingHistory.
2. Derivar el feedback de disponibilidad de datos, incluyendo cachés vacías
   confirmadas. Acotar el conteo esperado de canales al total conocido.
3. Mantener constante la geometría del encabezado durante un refresco de una
   ventana ya visible; reservar los avisos de borde para paginación real.
4. Probar memoria caliente, disco, caché vacía válida, red rápida/lenta, error,
   403/404 y cambios rápidos entre servidores. Una respuesta de otro recorrido
   no debe encender ni retirar el indicador actual.
5. Verificar en navegador y Android/iOS que no aparece Cargando en aperturas
   calientes y que la carga fría conserva feedback accesible.

## 2. Bienvenida en canales con historial corto

### Evidencia y límite de la revisión

HttpMessageRepository conserva nextBefore tal como lo recibe del backend.
useMessagesViewModel deriva hasOlder de ese cursor. MessageList muestra el botón
mientras hay cursor y la bienvenida cuando ya no lo hay, además del estado de
carga inicial. Una consulta anterior vacía con cursor final puede explicar que
la bienvenida aparezca recién después de pulsar el botón. Esta es una hipótesis
compatible con el código; no se inspeccionó una respuesta del despliegue.

Que todo entre en pantalla no demuestra que no haya mensajes anteriores:
podría haber páginas no consultadas, borrados, huecos de secuencia o un límite
de página diferente del esperado por el cliente.

### Alternativas

1. **Límite exacto informado por backend (solución preferida de contrato).**
   nextBefore debe ser null cuando no existe una página anterior accesible, o
   debe existir un hasMoreOlder explícito. El backend puede consultar limit + 1
   para demostrarlo. No requiere una petición de descubrimiento del cliente.
   Antes de implementarlo hay que verificar el contrato y el backend; no se
   modifica otro servicio como parte de este trabajo.
2. **Sondeo automático de la frontera (alternativa solo frontend).** Cuando el
   historial inicial no llena la vista y el cursor no demuestra la existencia
   de otra página, el ViewModel consulta automáticamente una página anterior
   mínima admitida por el contrato. Si confirma el final, publica la bienvenida;
   si trae mensajes, los incorpora por ID. Evita obligar a pulsar un botón para
   descubrir una página vacía y cuesta una consulta adicional en casos inciertos.
3. **Inferir el final por una página corta.** Solo sirve si el contrato garantiza
   que una respuesta se llena hasta el límite solicitado salvo al llegar al
   principio. Exige enviar un límite explícito y comprobar que el servidor lo
   respeta. No se recomienda aplicar esta heurística sin esa garantía.

### Plan para la primera alternativa

1. Capturar una respuesta sanitizada del caso corto y verificar la semántica real
   de nextBefore, el límite efectivo y el tratamiento de mensajes borrados.
2. Acordar una prueba de existencia exacta con el backend: cursor final nulo o
   hasMoreOlder. Mantener separados el comienzo del historial y el comienzo de
   una ventana recortada de la caché.
3. Modelar el borde como desconocido, hay anteriores o comienzo confirmado,
   en vez de presentar todo cursor como prueba de otra página.
4. Persistir esa evidencia y conservarla al reabrir el canal; solo mostrar la
   bienvenida cuando la ventana visible realmente incluya el comienzo.
5. Probar cero, uno, pocos, exactamente limit y limit + 1 mensajes, borrados,
   secuencias discontinuas y ventanas recortadas por memoria/disco.

### Plan si se elige el sondeo frontend

1. Verificar el tamaño mínimo de página admitido y la condición contractual que
   confirma el final. Una página vacía con otro cursor no se toma como final.
2. La vista informa al ViewModel que el contenido no llena el viewport; no hace
   HTTP ni decide el estado del historial.
3. Deduplicar el sondeo por cuenta/canal/cursor, sin bucles de relleno ilimitados.
   Mientras se confirma, evitar un botón que afirma que hay mensajes anteriores;
   el indicador ocupa un espacio estable y accesible.
4. Incorporar mensajes reales o marcar comienzo confirmado en una actualización
   atómica del estado. Guardar la evidencia en la caché.
5. Probar respuesta vacía/no vacía, error y reintento, cambio de canal en vuelo,
   aumento del viewport y ausencia de consultas repetidas por mediciones de TNs.

## 3. Apertura del canal directamente en los mensajes más recientes

En este plan, inicio significa el extremo reciente del chat, no el primer mensaje
cronológico del historial.

### Evidencia en el repositorio

MessageList reutiliza FlatList entre canales. Resetea varias referencias en
useLayoutEffect, pero conserva lastContentHeight como estimación del canal
anterior y después corrige el offset con onLayout/onContentSizeChange.
El control nativo puede conservar su offset anterior hasta esas correcciones.
Las mediciones progresivas de filas y los cambios del encabezado agregan otras
correcciones. Por tanto, animated: false evita la animación, pero no garantiza
que una posición intermedia no se pinte antes.

Además, una ventana residente puede contener historia antigua si el usuario
paginó hacia arriba y se descartaron mensajes recientes. No debe presentarse
esa ventana como si ya fuera el extremo reciente al volver a abrir.

### Alternativas

1. **Lista invertida con origen en el extremo reciente (recomendada).** Preparar
   la proyección de datos para que offset cero represente los mensajes más
   nuevos y mantener visualmente el orden cronológico. Evita necesitar un salto
   inicial a una altura todavía desconocida. Requiere adaptar agrupación de
   autores, encabezado/bienvenida, paginación, anclajes y scrollbar; verificar
   especialmente accesibilidad, foco, selección de texto y menús en web/native.
2. **Lista normal con preparación y revelado.** No revelar las filas del nuevo
   canal hasta tener viewport y mediciones de ese mismo canal, aplicar el offset
   final sin animación y comprobar que el último mensaje es visible. Puede
   mostrar un placeholder neutro breve, pero nunca la lista en una posición
   equivocada. Tiene menor cambio de orientación y exige más coordinación de
   layout, scroll y virtualización.

Usar únicamente key por canal, initialScrollIndex o un temporizador no resuelve
de forma suficiente las alturas variables ni las mediciones tardías.
useLayoutEffect por sí solo tampoco garantiza sincronizar el render nativo.

### Plan común

1. Reproducir y registrar el primer frame visible en cambios A/B/A, incluyendo
   canales de igual altura y un retorno tras paginar historia antigua.
2. Separar el estado de colocación inicial del seguimiento del final y del
   anclaje de paginación. Cada medición y solicitud lleva identidad de
   cuenta/canal/visita para descartar callbacks viejos.
3. Verificar si la ventana RAM contiene el extremo reciente. Si no lo contiene,
   obtener la página reciente de disco o backend y publicar esa misma ventana
   canónica antes de mostrar mensajes; no aumentar el límite de 100 ni conservar
   otra lista completa para ocultar el problema.
4. Aplicar la alternativa elegida. Para lista invertida, derivar la agrupación
   en orden cronológico antes de proyectar y trasladar los bordes sin alterar
   la semántica anterior/reciente. Para preparación/revelado, reiniciar las
   mediciones al cambiar de canal, esperar layout de ese recorrido y confirmar
   posición mediante visibilidad/offset; los chats cortos no deben esperar un
   evento de scroll que quizá no se emita.
5. Reservar tamaños de avatar y mantener estable el encabezado del historial.
   La política elegida para el destello de Cargando debe ser compatible.
6. Cuando el usuario haga scroll manual, una respuesta de refresco ya no puede
   arrastrarlo al final. Los envíos propios mantienen su comportamiento acordado;
   recuperar páginas anteriores conserva el mensaje anclado.
7. Agregar pruebas de estados y callbacks tardíos, y comprobar el primer frame
   real en navegador y Android/iOS: filas de altura variable, TNs/perfiles tardíos,
   cambios de tamaño de ventana, RAM/disco/red, errores, chat vacío/corto/largo,
   retorno desde historia antigua y carga de 30 mensajes al mover la ventana.
   Las pruebas con scrollToOffset mockeado no bastan para acreditar que no hubo
   un frame intermedio.
