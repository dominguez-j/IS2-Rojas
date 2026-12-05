package com.discordia.server.application.result.channel;

import java.util.UUID;

/** Canal de texto que un usuario puede ver, con el servidor al que pertenece. */
public record VisibleChannel(UUID channelId, UUID serverId) {}
