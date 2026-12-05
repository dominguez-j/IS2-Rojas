export interface CreateServerRepository {
  /** Crea el servidor y devuelve su id. */
  createServer(name: string, description?: string): Promise<string>;
}
