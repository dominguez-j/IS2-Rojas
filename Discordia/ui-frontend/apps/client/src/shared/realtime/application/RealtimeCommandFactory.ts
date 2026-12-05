import type {
  RealtimeCommand,
  RealtimeCommandContext,
  RealtimeInput,
} from '../model/RealtimeCommand';
import type {FrameHandlerRegistry} from './FrameHandlerRegistry';

/** Fachada del registro: un input no soportado o inválido no produce comando. */
export class RealtimeCommandFactory<
  Context extends RealtimeCommandContext = RealtimeCommandContext,
> {
  constructor(private readonly registry: FrameHandlerRegistry<Context>) {}

  create(input: RealtimeInput): RealtimeCommand<Context> | null {
    try {
      const payload = input.payload;
      if (!payload || typeof payload !== 'object' || Array.isArray(payload))
        return null;
      const type = (payload as Record<string, unknown>).type;
      if (typeof type !== 'string') return null;
      return (
        this.registry.resolve(input.origin, type)?.createCommand(payload) ??
        null
      );
    } catch {
      // El registro proviene de la composición; el input de red nunca elige su origen.
      return null;
    }
  }
}
