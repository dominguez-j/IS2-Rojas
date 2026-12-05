/**
 * Lee las dos formas de fecha que llegan del backend: ISO con hora
 * (2024-01-15T10:30:00Z) y solo el día (2024-01-15). Devuelve null si no es válida.
 */
function parseDate(dateValue: string): Date | null {
  const date = /^\d{4}-\d{2}-\d{2}$/.test(dateValue)
    ? new Date(`${dateValue}T00:00:00`)
    : new Date(dateValue);
  return Number.isNaN(date.getTime()) ? null : date;
}

/**
 * Formatea una fecha de registro como "Miembro desde {día de mes} de {mes} de {año}" en es-AR.
 * Acepta tanto fechas ISO (2024-01-15T10:30:00Z) como fechas simples (2024-01-15).
 * Devuelve null si la fecha no es válida.
 */
export function formatMemberSince(dateValue: string): string | null {
  const date = parseDate(dateValue);
  if (!date) return null;

  return new Intl.DateTimeFormat('es-AR', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  }).format(date);
}

/**
 * La misma fecha en corto: "dd/mm/aa" (2 de marzo de 2024 → 02/03/24).
 *
 * Conviven los dos formatos porque responden a sitios distintos: la frase larga
 * se lee en los perfiles (propio, público y DM), donde hay lugar, y la tabla de
 * miembros de los ajustes es una grilla apretada donde "2 de marzo de 2024"
 * duplica el ancho de la columna y desarma la fila.
 */
export function formatShortDate(dateValue: string): string | null {
  const date = parseDate(dateValue);
  if (!date) return null;

  return new Intl.DateTimeFormat('es-AR', {
    day: '2-digit',
    month: '2-digit',
    year: '2-digit',
  }).format(date);
}
