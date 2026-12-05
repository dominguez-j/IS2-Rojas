type Listener = (serverId: string) => void;

const listeners = new Set<Listener>();

/**
 * Aviso en memoria de que cambió el ícono de un servidor. Los ajustes viven en otra ruta que
 * Home, que sigue montada debajo: así la barra de servidores vuelve a pedir los íconos sin
 * esperar al próximo refresco.
 */
export function notifyServerIconChanged(serverId: string): void {
  for (const listener of [...listeners]) listener(serverId);
}

export function subscribeToServerIconChanges(listener: Listener): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
