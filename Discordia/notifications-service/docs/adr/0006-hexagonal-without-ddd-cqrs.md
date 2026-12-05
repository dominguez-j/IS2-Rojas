# ADR 0006: Arquitectura hexagonal

- Estado: aceptada
- Fecha: 2026-10-02

## Contexto

Se propone una arquitectura para el desarollo del repositorio, considerando el alcance acotado del mismo.

## Decisión

- Mantener la arquitectura hexagonal: adaptadores de entrada y salida, puertos en aplicación implementaciones de entrada en aplicación y de salida en infraestructura.
- Usar un servicio de aplicación por operación cuando coordine la entrega y sus efectos. Su puerto de entrada es la colaboración del consumer con aplicación; no se exige una cadena adicional de handlers o use cases.
- Mantener la traducción de contratos Pydantic dentro del adaptador de entrada. Extraerla a una clase solo si su complejidad lo justifica.
- Usar modelos de dominio solo para invariantes reales.
- Construir dependencias en `main.py` o `configuration`. `Depends` de FastStream es opcional y solo puede aparecer en adaptadores o en el composition root.
- Los puertos de salida se implementan en adaptadores, no en aplicación. Una dependencia excepcional de aplicación hacia infraestructura requiere una decisión explícita y acotada.

## Consecuencias

El diseño evita clases de paso sin función y mantiene reemplazables el broker y los
proveedores externos. La introducción de interfaces de entrada puede hacerse de forma
incremental: el handler concreto vigente todavía es utilizado directamente por el consumer.
Este ADR no modifica contratos, topología ni política de ack/retry/descarte.
