package com.discordia.server.application.port.in.icon;

import com.discordia.server.domain.model.ServerIconUpload;
import java.util.UUID;

public interface GetServerIconUploadUseCase {
  ServerIconUpload execute(UUID serverId, UUID uploadId, String requesterUsername);
}
