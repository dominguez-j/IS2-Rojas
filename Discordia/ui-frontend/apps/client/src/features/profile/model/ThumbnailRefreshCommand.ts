import {z} from 'zod';

import type {
  CommandOutcome,
  FrameHandlerRegistration,
  RealtimeCommand,
  RealtimeCommandContext,
  RealtimeCommandSession,
} from '../../../shared/realtime/model/RealtimeCommand';

const usernameSchema = z.string().regex(/^[a-z0-9._-]{3,22}$/);
export const thumbnailReconcileType = 'thumbnail-reconcile';
export const thumbnailKeyPrefix = 'thumbnail:';

const frameSchema = z.object({
  type: z.literal('thumbnail-refresh'),
  username: usernameSchema,
  uploadId: z.guid().optional(),
});

export type ThumbnailRefreshNotice = Readonly<{
  username: string;
  uploadId?: string;
}>;

export interface ThumbnailRefreshPort {
  /** Consulta la TN vigente y publica su resultado mediante el guard de sesión. */
  refreshThumbnail(
    notice: ThumbnailRefreshNotice,
    session: RealtimeCommandSession,
  ): Promise<CommandOutcome>;
}

export interface ThumbnailRefreshContext extends RealtimeCommandContext {
  readonly thumbnails?: ThumbnailRefreshPort;
  readonly reconcileThumbnail?: (
    username: string,
    session: RealtimeCommandSession,
    initial: boolean,
  ) => Promise<CommandOutcome>;
}

class RefreshThumbnailCommand implements RealtimeCommand<ThumbnailRefreshContext> {
  readonly key: string;
  readonly scheduling = 'coalesce';

  constructor(
    private readonly username: string,
    private readonly notice?: ThumbnailRefreshNotice,
    private readonly initial = false,
  ) {
    this.key = thumbnailKeyPrefix + username;
  }

  async execute({
    session,
    thumbnails,
    reconcileThumbnail,
  }: ThumbnailRefreshContext): Promise<CommandOutcome> {
    if (!session.isActive()) return {status: 'cancelled'};

    const outcome = this.notice
      ? await thumbnails?.refreshThumbnail(this.notice, session)
      : await reconcileThumbnail?.(this.username, session, this.initial);
    return session.isActive() && outcome ? outcome : {status: 'cancelled'};
  }
}

export function thumbnailRefreshRegistration(
  ownUsername?: string | null,
): FrameHandlerRegistration<ThumbnailRefreshContext> {
  const owner = ownUsername?.toLowerCase();
  return {
    origin: 'socket',
    type: frameSchema.shape.type.value,
    handler: {
      createCommand(input) {
        const frame = frameSchema.safeParse(input);
        if (!frame.success || frame.data.username !== owner) return null;

        const {username, uploadId} = frame.data;
        return new RefreshThumbnailCommand(username, {username, uploadId});
      },
    },
  };
}

const reconcileSchema = z.object({
  type: z.literal(thumbnailReconcileType),
  username: usernameSchema,
  initial: z.boolean(),
});

export const thumbnailReconcileRegistration: FrameHandlerRegistration<ThumbnailRefreshContext> =
  {
    origin: 'timer',
    type: thumbnailReconcileType,
    handler: {
      createCommand(input) {
        const parsed = reconcileSchema.safeParse(input);
        return parsed.success
          ? new RefreshThumbnailCommand(
              parsed.data.username,
              undefined,
              parsed.data.initial,
            )
          : null;
      },
    },
  };
