/**
 * Rechazo de una operación de emojis con el motivo ya traducido. Server-service separa
 * por el `type` del `ProblemDetail` los casos que comparten estado (nombre repetido y
 * capacidad agotada son ambos 409), así que la vista solo muestra `message`.
 */
export class ServerEmojiError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'ServerEmojiError';
  }
}
