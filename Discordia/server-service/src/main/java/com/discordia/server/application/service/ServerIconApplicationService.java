package com.discordia.server.application.service;

import com.discordia.server.application.command.icon.ApplyServerIconThumbnailCommand;
import com.discordia.server.application.command.icon.ApplyServerIconValidationCommand;
import com.discordia.server.application.command.icon.ConfirmServerIconFileDeletionCommand;
import com.discordia.server.application.command.icon.RequestServerIconUploadCommand;
import com.discordia.server.application.command.icon.UpdateServerIconCropCommand;
import com.discordia.server.application.port.in.icon.ApplyServerIconThumbnailUseCase;
import com.discordia.server.application.port.in.icon.ApplyServerIconValidationUseCase;
import com.discordia.server.application.port.in.icon.ConfirmServerIconFileDeletionUseCase;
import com.discordia.server.application.port.in.icon.ExpireServerIconUploadsUseCase;
import com.discordia.server.application.port.in.icon.GetServerIconUploadUseCase;
import com.discordia.server.application.port.in.icon.GetServerIconUseCase;
import com.discordia.server.application.port.in.icon.ListServerIconsUseCase;
import com.discordia.server.application.port.in.icon.RemoveServerIconUseCase;
import com.discordia.server.application.port.in.icon.RequestServerIconUploadUseCase;
import com.discordia.server.application.port.in.icon.RetryServerIconFileDeletionsUseCase;
import com.discordia.server.application.port.in.icon.UpdateServerIconCropUseCase;
import com.discordia.server.application.result.icon.ServerIconUploadTicket;
import com.discordia.server.application.result.icon.ServerIconView;
import com.discordia.server.domain.model.ServerIconUpload;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ServerIconApplicationService {

  private final RequestServerIconUploadUseCase requestUploadUseCase;
  private final ApplyServerIconValidationUseCase applyValidationUseCase;
  private final ApplyServerIconThumbnailUseCase applyThumbnailUseCase;
  private final ExpireServerIconUploadsUseCase expireUploadsUseCase;
  private final RemoveServerIconUseCase removeUseCase;
  private final UpdateServerIconCropUseCase updateCropUseCase;
  private final GetServerIconUseCase getUseCase;
  private final ListServerIconsUseCase listUseCase;
  private final GetServerIconUploadUseCase getUploadUseCase;
  private final ConfirmServerIconFileDeletionUseCase confirmFileDeletionUseCase;
  private final RetryServerIconFileDeletionsUseCase retryFileDeletionsUseCase;

  @Transactional
  public ServerIconUploadTicket requestUpload(RequestServerIconUploadCommand command) {
    return requestUploadUseCase.execute(command);
  }

  @Transactional
  public void applyValidation(ApplyServerIconValidationCommand command) {
    applyValidationUseCase.execute(command);
  }

  @Transactional
  public void applyThumbnail(ApplyServerIconThumbnailCommand command) {
    applyThumbnailUseCase.execute(command);
  }

  @Transactional
  public int expireUploads() {
    return expireUploadsUseCase.execute();
  }

  @Transactional
  public void removeIcon(UUID serverId, String requesterUsername) {
    removeUseCase.execute(serverId, requesterUsername);
  }

  @Transactional
  public ServerIconView updateCrop(UpdateServerIconCropCommand command) {
    return updateCropUseCase.execute(command);
  }

  @Transactional(readOnly = true)
  public Optional<ServerIconView> getIcon(UUID serverId, String requesterUsername) {
    return getUseCase.execute(serverId, requesterUsername);
  }

  @Transactional(readOnly = true)
  public List<ServerIconView> listIcons(String requesterUsername) {
    return listUseCase.execute(requesterUsername);
  }

  @Transactional(readOnly = true)
  public ServerIconUpload getUpload(UUID serverId, UUID uploadId, String requesterUsername) {
    return getUploadUseCase.execute(serverId, uploadId, requesterUsername);
  }

  @Transactional
  public void confirmFileDeletion(ConfirmServerIconFileDeletionCommand command) {
    confirmFileDeletionUseCase.execute(command);
  }

  @Transactional
  public int retryFileDeletions() {
    return retryFileDeletionsUseCase.execute();
  }
}
