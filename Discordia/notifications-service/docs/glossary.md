# Glosario de Notifications Service

| Término | Significado |
| --- | --- |
| **OR · Oyente Registrado** | Instalación push de una cuenta en un dispositivo o navegador. El [plan de migración](plans/plan-push-sin-redis.md) le asigna una vigencia propia de 15 días. En los contratos vigentes también se usa **ON** para referirse a la instalación push. |
| **Lease del OR** | Plazo durante el cual una instalación puede ser elegible para nuevos push. La sesión autoriza las mutaciones y el token push identifica el destino del proveedor. |
| **Silencio explícito** | Preferencia durable que excluye futuros envíos en el alcance elegido. La respuesta HTTP OK de NS confirma que se guardó. |
| **Membresía** | Relación entre una cuenta y un servidor. NS la usa para calcular bindings y SS es la autoridad. |
| **Audiencia de canal** | Conjunto de lectores efectivos de un canal según permisos de SS. NS lo cruza con instalaciones activas y silencios para decidir el envío. |
| **Binding** | Regla que enlaza una clave de routing de un exchange con una cola de LavinMQ. Determina qué eventos llegan a NS. |
| **Snapshot** | Copia completa de un estado en una revisión de SS. Se puede reemplazar al recibir una versión válida y más reciente. |
| **Generación** | Etiqueta de un estado local de NS. Se compara por igualdad para invalidar consultas que empezaron antes de un cambio. |
| **Revisión** | Versión ordenable del dato que controla SS. Permite distinguir cambios de origen fuera de orden. |
| **Correlación** | ID que vincula un pedido con su respuesta. El ID de correlación no determina la revisión vigente. |
| **Inbox y outbox** | Registros durables de entradas procesadas y salidas pendientes. El commit agrupa el cambio de negocio y la obligación de comunicarlo. |
| **Confirmación de aplicación** | Aviso de NS a SS después de guardar el cambio. Un publisher confirm indica que el broker aceptó la publicación. Un ACK de entrega confirma procesamiento al broker. |
| **Comprobación diferida (ISP)** | Trabajo que SS programa para revisar si recibió la confirmación. Si falta y quedan intentos, vuelve a enviar el mismo cambio. |
| **Poller de respaldo** | Proceso periódico que encuentra pendientes persistidos o vencidos y reactiva trabajo. Coordina réplicas por entorno mediante ventanas, token y lease. |
| **Token y lease de reclamo** | La asignación temporal a un worker y su identificador. Permiten recuperar trabajos vencidos y rechazar confirmaciones de dueños anteriores. |
| **Best-effort** | El sistema intenta entregar y puede recuperar fallas, con posibilidad residual de pérdida o demora. Aplica a avisos de logout, cambios de permisos y push al dispositivo. |
