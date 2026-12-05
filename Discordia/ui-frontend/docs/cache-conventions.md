# Convenciones de caché

El mecanismo compartido para nuevas cachés de listas ordenadas es memoria,
almacenamiento persistente y backend, con un estado canónico observable.
`SlidingWindow` publica ese estado mediante `Store`; la vista lee esa fuente
y no mantiene otra lista independiente. Las filas se reconcilian por ID y los
objetos sin cambios conservan su identidad. Las proyecciones de presentación
(presencia, TNs, no leídos) no duplican el estado de la caché.

| Lista y clave | MAX_CONTENT_STARTING_SIZE (entradas) | MAX_CACHE_SIZE | MAX_CONTENT_SIZE (entradas) | WINDOW_BATCH_SLIDE (entradas) |
|---|---:|---:|---:|---:|
| Canales, por cuenta y servidor | 10 | 100 entradas | 40 | 25 |
| Mensajes, por cuenta y canal | 50 | 200 entradas | 100 | 30 |
| Miembros, por cuenta y servidor | 30 | 31 MB por cuenta | 50 | 20 |
| Servidores, por cuenta | 30 | 100 entradas | 70 | 20 |

Se muestra inmediatamente la ventana que ya existe en memoria. En frío,
disco y backend se consultan en paralelo. Al necesitar más filas se leen lotes
desde disco sin vaciar lo visible; al alcanzar MAX_CONTENT_SIZE se descartan filas del extremo
opuesto y la ventana continúa desplazándose. Al volver sobre ellas se recuperan
desde disco o backend. Si no hay copia disponible, se muestra `Cargando...`
centrado y sin animación. Una respuesta remota actualiza la misma fuente y
reemplaza los datos por ID. El anclaje de una fila compartida conserva la posición
al intercambiar lotes de alto variable en web y native.

Un fallo técnico conserva lo visible. Las respuestas 403/404 invalidan memoria
y disco; los datos cacheados no autorizan operaciones. Los resultados tardíos de
otra cuenta, servidor o visita no reemplazan la ventana actual. La carga completa
de una respuesta puede superar MAX_CONTENT_SIZE transitoriamente al procesarla; el límite
corresponde a las filas retenidas por la caché, sin incluir metadatos ni el
contexto del canal seleccionado.

## Configuración y unidades

Los valores se cambian únicamente en código. Las políticas declaran
MAX_CONTENT_STARTING_SIZE (primer lote), MAX_CACHE_SIZE (persistencia),
MAX_CONTENT_SIZE (ventana retenida en memoria) y WINDOW_BATCH_SLIDE
(desplazamiento por lote). CACHE_SIZE_UNIT distingue entradas de bytes.
No se comparan límites de distintas unidades.

- Canales: [ChannelDirectory.ts](../apps/client/src/features/server/model/ChannelDirectory.ts).
- Mensajes: [channelMessageLimits.ts](../apps/client/src/shared/cache/channelMessageLimits.ts) y
  [MessageWindow.ts](../apps/client/src/features/server/model/MessageWindow.ts).
- Miembros: [memberCacheLimits.ts](../apps/client/src/shared/cache/memberCacheLimits.ts).
- Servidores: [serverListCacheLimits.ts](../apps/client/src/shared/cache/serverListCacheLimits.ts).

## Canales del servidor

`ServerChannelsCache` conserva un recurso canónico por cuenta y servidor:
ventana, metadatos de categorías, selección y carga. El sidebar lo consume a
través de `ChannelDirectory`; el orden usa los índices devueltos por el backend.
El API entrega el layout completo y la paginación es local: al bajar entran
hasta 25 canales y, una vez llena la ventana de 40, salen los anteriores. Al
subir se recupera el lote previo. Las categorías conservan orden y conteo real,
aunque solo se muestre parte de sus canales.

El canal seleccionado se conserva aunque su fila salga de la ventana; desplazar
el sidebar no vacía el chat. Los fetches completos simultáneos del mismo recurso
se comparten, y una lectura de disco tardía no pisa datos remotos ya publicados.
IndexedDB (web) y archivos de documentos por snapshot (Android/iOS) guardan hasta
100 canales. La caché persiste únicamente el layout filtrado para esa cuenta.

Las mutaciones de estructura calculan posiciones contra el layout completo,
no contra la ventana recortada. Los cambios optimistas y su compensación
actualizan el recurso canónico. Las bajas, el abandono y la revocación de acceso
invalidan la copia correspondiente.

## Historial cacheado de canales

`ChannelMessagesCache` guarda hasta 200 mensajes confirmados en IndexedDB o en
documentos de Android/iOS. No persiste fotos, URLs firmadas ni envíos pendientes.
El orden de servidor (`seq`) determina los cursores; las fechas absolutas permiten
reconstruir las horas visibles sin guardar textos de fecha envejecidos.

La ventana canónica compartida con el repository empieza con 50 mensajes y
retiene hasta 100. Al subir se recuperan hasta 30 anteriores; al llegar al límite
se expulsan los más recientes de esa ventana. Al bajar se recuperan los recientes
por caché o cursor `after`. El borde inicial del canal y el borde reciente
determinan cuándo se deja de pedir. La ventana activa también está acotada:
paginar no acumula el historial completo en otra lista React.

Una actualización parcial conserva la historia cacheada fuera del rango confirmado;
los IDs ausentes dentro del rango actualizado se retiran.
Las páginas REST, eventos WebSocket y confirmaciones de envío, edición y baja
actualizan esa fuente. Las altas confirmadas no duplican el envío optimista.
Mientras se lee historial antiguo, una alta ajena no arrastra la vista al final.
La primera carga y las nuevas TNs mantienen el anclaje a los mensajes recientes;
el scroll manual lo libera. El disparador de acciones permanece dentro de su
fila, con un máximo de 32 px y ajuste al alto de una línea en mensajes agrupados.


## Pertenencias de miembros

ServerMembersCache mantiene una ventana compartida por cuenta y servidor.
OrderedListResource lee disco y backend en paralelo, descarta respuestas tardías
e invalida la ventana inmediatamente ante 403/404. Un error técnico conserva
los datos visibles. La persistencia usa expulsión LRU por cuenta: 31 MB
son 31.000.000 bytes lógicos, calculados como dos bytes por unidad UTF-16 del
JSON de pertenencias. No incluye perfiles ni miniaturas, ni promete una cota
de RAM de todo el proceso.

La ventana conserva hasta 50 pertenencias; empieza con 30 y se desplaza de a
20. Los perfiles y TNs son proyecciones del catálogo compartido, con skeleton
solo en las filas que todavía no tienen perfil. El catálogo publica los grupos
de perfiles y conserva los datos cacheados mientras los refresca. La cuenta
propia usa también su resumen local. La agrupación por roles y la búsqueda se
aplican a las filas de la ventana visible. Los controles de paginación permiten
avanzar aunque un filtro deje la ventana sin coincidencias.


## Servidores de la cuenta

ServerListCache publica una ventana compartida con el riel de servidores.
Persiste ID, nombre y propietario, más iniciales y color derivados para dibujar
el botón sin otra consulta. No guarda fotos, permisos ni respuestas completas.
La carga inicial es de 30 entradas; retiene hasta 70 y se desplaza de a 20.
El snapshot persistente conserva las primeras 100 entradas de la lista remota.

Se puede elegir un servidor cacheado mientras la lista se refresca.
ServerListDirectory conserva también los IDs confirmados de la respuesta
completa como metadatos de acceso: salir de la ventana no equivale a perder
pertenencia. Una respuesta que ya no incluye el servidor activo devuelve a Home
y descarta la selección. La caché nunca concede permisos.

ServerCacheInvalidator inicia la limpieza de pertenencias, canales e historial
sin esperar el almacenamiento para navegar. Cada caché borra su estado en
memoria y cancela o bloquea respuestas/escrituras tardías antes de borrar disco.
La limpieza enumera snapshots de la cuenta para alcanzar también servidores
que no estén en la ventana visible. No invalida perfiles ni miniaturas públicas,
porque pueden ser usados en otros servidores, mensajes o conversaciones.

Los historiales incluyen la asociación servidor/canal cuando se conoce el
layout autorizado. Si se detecta una baja y hay historiales anteriores sin
asociación, se descartan conservadoramente esos historiales de la misma cuenta;
los historiales asociados a servidores vigentes y otras cuentas se conservan.
Sin bajas detectadas, una actualización normal no elimina las copias sin
asociación. Los fallos de almacenamiento no bloquean la navegación; la respuesta
remota sigue siendo la autoridad de la sesión.

Las altas optimistas de servidores quedan fuera de este flujo.

Las alternativas visuales pendientes se describen en [Planes de presentación](cache-ui-plans.md).

## Participantes de voz

El sidebar de canales y la sala de voz comparten el catálogo de perfiles públicos
para mostrar TNs y su recorte. Mientras no haya TN, el avatar muestra iniciales
con el color del participante, el de la cuenta activa o el predeterminado de la
aplicación, en ese orden. Ambas listas ordenan por username, con desempate por
la grafía exacta, independientemente del estado del micrófono o del perfil.


### Avatar de la cuenta activa

La caché de perfil propio conserva hasta cinco cuentas con desalojo LRU y un
presupuesto de 50 MB para metadatos y originales. Guarda una sola imagen
original por cuenta. El intento persiste los dos IDs, el recorte del candidato
y el vencimiento de la próxima consulta. Al reabrir, solo se reutilizan los bytes
del candidato si coinciden con su ID. Si US rechaza la carga, se elimina la
imagen provisional y se vuelve a descargar el avatar vigente.

Las listas del dueño pueden mostrar el original provisional mientras llega la
miniatura oficial. Esa vista vive en el perfil de la cuenta activa. El catálogo
público conserva su propia cuota para miniaturas confirmadas.

### Miniaturas públicas en tiempo real

La TN se guarda por usuario dentro de la cuota y el LRU de perfiles públicos.
Una entrada de TN puede existir antes de que se conozca la metadata de perfil.
El refresco consulta la TN vigente y escribe los bytes, la identidad de carga y
el recorte de esa respuesta. Las URLs firmadas solo se usan durante la descarga.
En web se reemplaza la URL de objeto. En nativo cada escritura usa un nombre
nuevo para que la imagen montada observe los bytes actualizados.

El dueño puede recibir un aviso WebSocket para adelantar la consulta de su
miniatura. Los perfiles ajenos visibles se reconcilian cada tres horas y una vez
al recargar explícitamente la página. Los resúmenes reutilizan los bytes de una
miniatura vigente durante la sesión. Las consultas simultáneas del mismo recurso
comparten la lectura HTTP. Un aviso propio puede iniciar una lectura nueva si
ya había otra en vuelo.

Una reconciliación puede volver a descargar los bytes aunque coincida el
`uploadId`. Si falla la consulta o la descarga, conserva la copia anterior y
espera el siguiente plazo.
