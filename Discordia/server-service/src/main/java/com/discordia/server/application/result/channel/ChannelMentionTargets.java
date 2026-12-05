package com.discordia.server.application.result.channel;

import java.util.List;
import java.util.UUID;

/**
 * Destinos de mención disponibles en un canal.
 *
 * <p>{@code members} contiene solo a los miembros que pueden ver el canal, así una mención nunca
 * notifica a alguien sin acceso. {@code roles} son los roles vigentes con al menos un miembro
 * visible y sin contar {@code @everyone}. {@code canMentionEveryone} refleja el permiso efectivo
 * del autor en ese canal.
 */
public record ChannelMentionTargets(
    UUID channelId,
    UUID serverId,
    boolean canMentionEveryone,
    List<String> roles,
    List<MentionTarget> members) {}
