package com.discordia.server.application.result.channel;

import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.Permission;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Estado de autorización de un usuario sobre un canal: existencia del canal, servidor y tipo, y
 * permisos efectivos según sus roles activos. La lista vacía significa que el usuario no es miembro
 * ni propietario; {@link Permission#ADMINISTRATOR} concede el catálogo completo.
 */
public record ChannelAuthorization(
    UUID channelId,
    UUID serverId,
    ChannelType type,
    Set<Permission> permissions,
    List<String> blockedWords) {}
