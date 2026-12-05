package com.discordia.server.application.result.category;

import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;

/**
 * Canal del layout con los permisos efectivos del viewer sobre él, incluido el efecto del silencio
 * temporal. La UI los consume para bloquear el composer sin una consulta por canal.
 */
public record ChannelWithPermissions(Channel channel, EffectivePermissions viewerPermissions) {}
