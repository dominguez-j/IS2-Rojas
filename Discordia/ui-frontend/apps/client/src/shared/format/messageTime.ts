/**
 * Hora visible de un mensaje: "Hoy a las 10:23", "Ayer a las 19:00" o
 * "12/10 09:15" para fechas más viejas. El backend envía ISO 8601 en UTC y la
 * hora se muestra en la zona local del dispositivo.
 */
export function formatMessageTime(iso: string, now: Date = new Date()): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return '';
  }

  const time = `${pad(date.getHours())}:${pad(date.getMinutes())}`;

  if (isSameDay(date, now)) {
    return `Hoy a las ${time}`;
  }

  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  if (isSameDay(date, yesterday)) {
    return `Ayer a las ${time}`;
  }

  return `${pad(date.getDate())}/${pad(date.getMonth() + 1)} ${time}`;
}

function isSameDay(a: Date, b: Date): boolean {
  return (
    a.getFullYear() === b.getFullYear() &&
    a.getMonth() === b.getMonth() &&
    a.getDate() === b.getDate()
  );
}

function pad(value: number): string {
  return String(value).padStart(2, '0');
}
