import type {
  FrameCommandHandler,
  FrameHandlerRegistration,
  RealtimeCommandContext,
  RealtimeOrigin,
} from '../model/RealtimeCommand';

/** Catálogo explícito y estable durante la sesión; no registra efectos al importar módulos. */
export class FrameHandlerRegistry<
  Context extends RealtimeCommandContext = RealtimeCommandContext,
> {
  private readonly handlers = new Map<
    RealtimeOrigin,
    Map<string, FrameCommandHandler<Context>>
  >();

  constructor(
    registrations: readonly FrameHandlerRegistration<Context>[] = [],
  ) {
    for (const registration of registrations) {
      const {origin, type, handler} = registration;
      if (
        !['socket', 'timer', 'lifecycle'].includes(origin) ||
        !type.trim() ||
        typeof handler.createCommand !== 'function'
      ) {
        throw new Error('Registro de handler realtime inválido.');
      }
      let group = this.handlers.get(origin);
      if (!group) {
        group = new Map();
        this.handlers.set(origin, group);
      }
      if (group.has(type))
        throw new Error(`Handler realtime duplicado: ${origin}/${type}`);
      group.set(type, handler);
    }
  }

  resolve(
    origin: RealtimeOrigin,
    type: string,
  ): FrameCommandHandler<Context> | undefined {
    return this.handlers.get(origin)?.get(type);
  }
}
