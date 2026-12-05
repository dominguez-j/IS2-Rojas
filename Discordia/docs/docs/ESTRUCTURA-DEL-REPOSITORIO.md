# Estructura del repositorio
Como vamos a usar un enfoque de multi-repo necesitamos definir ciertas reglas:

1. **Estandarización de Makefile**:
Cada repositorio del backend debe implementar la misma interfaz de comandos locales, abstrayendo el tooling interno. Para esto se usó Makefile para poder correr los distintos tipos de comandos para por ejemplo levantar docker o correr un linter.


2. **Plantilla Base (Template)**:
Se crearon repositorios template para que cada micro-servicio tenga la estructura estandarizada por el equipo.
Dentro de cada template hay un CI/CD donde se correr los jobs correspondientes, junto con la restriccion de pushear directo al main.
Solamente se puede mergear a main a través de Pull Request.


3. **Nomenclatura de Repositorios**:
Establecer un prefijo según la responsabilidad técnica del servicio:
- `<nombre>-service`: Microservicios (ej: user-service, server-service).
- `ui-frontend`: Página en React y versión Mobile en React Native.
- `ui-backoffice`: Panel administrativo en React.
