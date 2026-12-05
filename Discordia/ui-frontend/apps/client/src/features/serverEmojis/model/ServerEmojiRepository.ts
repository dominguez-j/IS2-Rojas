import type {
  EmojiUploadFile,
  ServerEmoji,
  ServerEmojiCatalog,
} from './ServerEmojiModel';

export interface ServerEmojiRepository {
  /** Incluye los eliminados (`available: false`) para resolver mensajes históricos. */
  listEmojis(serverId: string): Promise<ServerEmojiCatalog>;
  uploadEmoji(
    serverId: string,
    name: string,
    file: EmojiUploadFile,
  ): Promise<ServerEmoji>;
  deleteEmoji(serverId: string, emojiId: string): Promise<void>;
}
