package com.discordia.voice.application.port.in;

import com.discordia.voice.domain.model.VoiceAccess;
import java.util.UUID;

public interface JoinVoiceChannelUseCase {

  VoiceAccess join(UUID serverId, UUID channelId, String username, String accessToken);
}
