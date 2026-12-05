package com.discordia.server.application.service;

import com.discordia.server.application.command.emoji.ApplyEmojiValidationCommand;
import com.discordia.server.application.command.emoji.ConfirmEmojiFileDeletionCommand;
import com.discordia.server.application.command.emoji.DeleteServerEmojiCommand;
import com.discordia.server.application.command.emoji.GetServerEmojisCommand;
import com.discordia.server.application.command.emoji.RequestEmojiUploadCommand;
import com.discordia.server.application.port.in.emoji.ApplyEmojiValidationUseCase;
import com.discordia.server.application.port.in.emoji.ConfirmEmojiFileDeletionUseCase;
import com.discordia.server.application.port.in.emoji.DeleteServerEmojiUseCase;
import com.discordia.server.application.port.in.emoji.ExpireEmojiUploadsUseCase;
import com.discordia.server.application.port.in.emoji.GetServerEmojisUseCase;
import com.discordia.server.application.port.in.emoji.RequestEmojiUploadUseCase;
import com.discordia.server.application.port.in.emoji.RetryEmojiFileDeletionsUseCase;
import com.discordia.server.application.result.emoji.EmojiUploadTicket;
import com.discordia.server.application.result.emoji.ServerEmojiCatalog;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ServerEmojiApplicationService {

  private final RequestEmojiUploadUseCase requestUploadUseCase;
  private final ApplyEmojiValidationUseCase applyValidationUseCase;
  private final ExpireEmojiUploadsUseCase expireUploadsUseCase;
  private final DeleteServerEmojiUseCase deleteUseCase;
  private final GetServerEmojisUseCase getUseCase;
  private final ConfirmEmojiFileDeletionUseCase confirmFileDeletionUseCase;
  private final RetryEmojiFileDeletionsUseCase retryFileDeletionsUseCase;

  public ServerEmojiApplicationService(
      RequestEmojiUploadUseCase requestUploadUseCase,
      ApplyEmojiValidationUseCase applyValidationUseCase,
      ExpireEmojiUploadsUseCase expireUploadsUseCase,
      DeleteServerEmojiUseCase deleteUseCase,
      GetServerEmojisUseCase getUseCase,
      ConfirmEmojiFileDeletionUseCase confirmFileDeletionUseCase,
      RetryEmojiFileDeletionsUseCase retryFileDeletionsUseCase) {
    this.requestUploadUseCase = requestUploadUseCase;
    this.applyValidationUseCase = applyValidationUseCase;
    this.expireUploadsUseCase = expireUploadsUseCase;
    this.deleteUseCase = deleteUseCase;
    this.getUseCase = getUseCase;
    this.confirmFileDeletionUseCase = confirmFileDeletionUseCase;
    this.retryFileDeletionsUseCase = retryFileDeletionsUseCase;
  }

  @Transactional
  public EmojiUploadTicket requestUpload(
      UUID serverId, String name, String contentType, long sizeBytes, String requesterUsername) {
    return requestUploadUseCase.execute(
        new RequestEmojiUploadCommand(serverId, name, contentType, sizeBytes, requesterUsername));
  }

  @Transactional
  public void applyValidation(ApplyEmojiValidationCommand command) {
    applyValidationUseCase.execute(command);
  }

  @Transactional
  public int expireUploads() {
    return expireUploadsUseCase.execute();
  }

  @Transactional
  public void confirmFileDeletion(ConfirmEmojiFileDeletionCommand command) {
    confirmFileDeletionUseCase.execute(command);
  }

  @Transactional
  public int retryFileDeletions() {
    return retryFileDeletionsUseCase.execute();
  }

  @Transactional
  public void deleteEmoji(UUID serverId, UUID emojiId, String requesterUsername) {
    deleteUseCase.execute(new DeleteServerEmojiCommand(serverId, emojiId, requesterUsername));
  }

  @Transactional(readOnly = true)
  public ServerEmojiCatalog getEmojis(UUID serverId, String requesterUsername) {
    return getUseCase.execute(new GetServerEmojisCommand(serverId, requesterUsername));
  }
}
