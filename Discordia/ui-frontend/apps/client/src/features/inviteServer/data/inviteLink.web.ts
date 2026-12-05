// En web el link usa el mismo origen desde el que se sirve la app, así funciona
// igual en local (`localhost:8081`) que en Vercel.
export function buildInviteLink(token: string): string {
  return `${window.location.origin}/invite/${encodeURIComponent(token)}`;
}
