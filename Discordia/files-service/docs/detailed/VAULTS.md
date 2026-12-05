# Configuración, secretos y contratos

Los puertos están en application/port/out. Sus implementaciones en
configuration/vault son componentes Spring; VaultConfiguration solo los importa
para componer contextos aislados, sin construir otra instancia.

| Puerto | Contenido | Ejemplos |
|---|---|---|
| ConfigVault | Valores operativos no sensibles del entorno | Buckets, suscripción Pub/Sub, concurrencia, períodos, reservas, flags, puerto y tamaño del pool de base |
| SecretVault | Valores sensibles o que pueden contener credenciales | URL, usuario y contraseña de PostgreSQL; dirección de LavinMQ |
| ContractVault | Constantes esperadas del protocolo, sin entorno | Tipos de evento, exchanges, routing keys, colas propias y tipo MIME de marcadores |

ConfigVaultImpl y SecretVaultImpl son los únicos componentes propios que usan
@Value. Los consumidores, incluidos configuración y adaptadores, reciben los
puertos. ContractVaultImpl es un componente sin campos configurables.
No usar Environment, System.getenv ni otro binder propio para saltear los vaults.

## Entorno y Spring

application.yml declara las variables bajo vault.config y vault.secret. Las
propiedades existentes bis.*, spring.*, server.* y logging.* son referencias
a ese catálogo. Se conservan nombres de variables y propiedades de despliegue.

Spring mantiene su autoconfiguración de base, broker, servidor y logging; usa los
aliases del catálogo, sin reemplazarla por clientes construidos manualmente.
SecretVault expone el mismo origen de conexiones sensibles. No es un almacén
remoto ni implica incorporar Google Secret Manager.

Las condiciones Spring de activación siguen siendo metadata de composición:
pueden consultar los flags bis.* antes de crear componentes. No deben inyectar
ni consumir valores operativos o credenciales. El listener de bajas obtiene su
concurrencia del componente configVault mediante una expresión de bean.

Los SDK Google conservan su mecanismo de credenciales predeterminadas administrado
por la plataforma. No se leen claves ni archivos de credenciales desde FS.

## Validación y uso

ConfigVault valida los parámetros operativos al inicializarse. Exige buckets y
límites del flujo solo cuando ese flujo está habilitado. Los records
ValidationProperties, DeletionProperties y PubSubProperties son valores internos
para validar; no tienen binding de entorno ni son fuentes de configuración.

Los vaults existen también con integraciones deshabilitadas. Sus defaults permiten
crear contextos aislados, sin arrancar clientes externos ni exigir contraseñas.
No construir implementaciones con new para ejecutar flujos: Spring realiza la
inyección y validación. Los tests unitarios usan el puerto con datos sintéticos.

SecretVaultImpl no usa toString generado con campos: devuelve siempre una etiqueta
redactada. No registrar, serializar ni devolver los valores sensibles al cliente.
No imprimir objetos de configuración como mecanismo de diagnóstico; indicar nombres
de parámetros y errores constantes, sin adjuntar sus valores.

ConfigVault resuelve GCS_PENDING_BUCKET y GCS_VALIDATED_BUCKET como nombres,
sin URL ni prefijo gs://. La ubicación física puede variar por despliegue y por
eso no pertenece a ContractVault. Las constantes del contrato no se sobreescriben
con variables de entorno; cambiarlas exige revisar productores y consumidores.
