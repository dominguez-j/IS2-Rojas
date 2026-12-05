# ADR-003 — Seguridad

**Estado:** Propuesto

**Proyecto:** Discordia

## Contexto

Discordia maneja información sensible (credenciales, mensajes privados, tokens de sesión, archivos adjuntos) y está compuesta por múltiples servicios backend. Se requiere definir las herramientas y mecanismos que va a usar el proyecto para cubrir:

- Autenticación y manejo de sesión.
- Protección de contraseñas y datos en tránsito.
- Expiración y uso único de tokens sensibles (recupero, invitaciones, 2FA).
- Autorización por roles y permisos.
- Protección contra fuerza bruta y abuso de endpoints.
- No exposición de información sensible en las respuestas.
- Validación de archivos subidos por usuarios.

## Decisión

### 1. Autenticación y sesión

Se usará **JWT** para el access token, con **refresh tokens** para renovarlo sin reingresar credenciales.

### 2. Encriptación de contraseñas

Se usará **bcrypt** para hashear las contraseñas antes de persistirlas.

### 3. Comunicación cifrada

Se usará **HTTPS** para el tráfico HTTP y **WSS** para las conexiones en tiempo real (websockets), con certificados TLS gestionados vía **Let's Encrypt**.

### 4. Tokens temporales

Se usarán **tokens aleatorios generados con `crypto.randomBytes`**, almacenados temporalmente en **Redis**, para recupero de contraseña, invitaciones y verificación de 2FA.

### 5. Autorización basada en roles y permisos

Se implementará un **middleware de control de acceso (RBAC)** en cada servicio backend, que valida rol/permiso antes de ejecutar cualquier operación sensible.

### 6. Protección contra fuerza bruta y abuso

Se usará **rate limiting** (ej. `express-rate-limit` respaldado por Redis) sobre los endpoints de login, recupero de contraseña y verificación de 2FA/PIN.

### 7. No exposición de información sensible

Se estandarizarán **mensajes de error genéricos** en las respuestas de la API (login, recupero, perfiles) para no revelar existencia de cuentas ni datos privados.

### 8. Validación de archivos adjuntos

Se validará **tipo MIME y tamaño máximo** en el backend antes de persistir cualquier archivo subido (íconos de servidor, adjuntos de mensajes).

## Consecuencias

### Positivas

- Los servicios backend pueden validar el JWT de forma independiente, sin consultar constantemente al servicio de autenticación.
- bcrypt protege a los usuarios ante una eventual filtración de la base de datos.
- HTTPS/WSS evita que credenciales, tokens y mensajes viajen expuestos en la red.
- Los tokens de un solo uso acotan la ventana de ataque en flujos sensibles (recupero, invitaciones).
- El RBAC en el backend evita que se ejecuten acciones no autorizadas manipulando directamente las solicitudes.

### Negativas

- Todos los servicios deben compartir o poder validar de forma consistente el mismo esquema de JWT (clave/secreto, claims, expiración).
- Se agrega complejidad operativa por el manejo de expiración y revocación de tokens (access, refresh, recupero, invitaciones, 2FA).
- Requiere certificados válidos y configuración de HTTPS/WSS en todos los entornos.
- El rate limiting distribuido entre servicios requiere un almacenamiento compartido (ej. Redis) para ser efectivo.

## Alternativas consideradas

- **Sesiones basadas en cookies con estado en servidor** (session store) en lugar de JWT: descartado por no ser apto para la arquitectura distribuida de Discordia, ya que requeriría consultar un store central en cada validación.
- **PBKDF2 / SHA-256 con salt manual** en lugar de bcrypt para hashear contraseñas: descartado por ser más propenso a errores de implementación y menos resistente a ataques de fuerza bruta con hardware moderno (GPU).
- **mTLS entre servicios internos** además de HTTPS/WSS: descartado por el momento por la complejidad de gestión de certificados internos, quedando como posible mejora futura.
- **CAPTCHA** en lugar de (o además de) rate limiting para login/recupero: descartado por afectar la experiencia de usuario; se prioriza el rate limiting como primera barrera.
