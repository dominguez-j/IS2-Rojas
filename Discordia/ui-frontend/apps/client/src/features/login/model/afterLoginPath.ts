/**
 * Solo se vuelve a un link de invitación: aceptar cualquier `next` permitiría
 * armar links de login que redirigen a rutas arbitrarias.
 */
export function afterLoginPath(next: string | undefined) {
  return typeof next === 'string' && /^\/invite\/[^/?#]+$/.test(next)
    ? (next as `/invite/${string}`)
    : '/home';
}
