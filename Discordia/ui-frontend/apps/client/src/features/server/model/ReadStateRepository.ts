/** Posición de lectura del usuario en un canal de texto que ve. */
export type ChannelReadState = {
  channelId: string;
  serverId: string;
  hasUnread: boolean;
  /** Tiene una mención vigente posterior a la posición de lectura. */
  hasMention?: boolean;
  /** Cantidad de mensajes con mención sin leer. */
  mentionCount?: number;
};

/** Mensaje nuevo en un canal que el usuario ve pero no tiene abierto. */
export type ChannelActivity = {
  channelId: string;
  serverId: string;
};

/** Mención sin leer en un canal. */
export type ChannelMention = {
  channelId: string;
  serverId: string;
  messageId: string;
};

/**
 * Indicadores de no leídos: estado inicial por REST, avisos en vivo por
 * WebSocket y marcado de lectura al ver un canal.
 */
export interface ReadStateRepository {
  listReadStates(): Promise<ChannelReadState[]>;
  /** Marca como leído todo lo que el canal tiene hasta ahora. */
  markChannelRead(channelId: string): Promise<void>;
  /** Marca como leídos todos los canales que el usuario ve en el servidor. */
  markServerRead(serverId: string): Promise<void>;
  /** Devuelve la función para dejar de escuchar. */
  subscribeToActivity(
    onActivity: (activity: ChannelActivity) => void,
  ): () => void;
  /** Menciones dirigidas al usuario, aunque no tenga el canal abierto. */
  subscribeToMentions(onMention: (mention: ChannelMention) => void): () => void;
  /** Recarga los canales vigilados tras entrar a un servidor o ver canales nuevos. */
  refreshWatchedChannels(): void;
}
