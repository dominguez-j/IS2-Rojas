package com.discordia.bis.application.usecase.thumbnail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.bis.application.model.valueObject.OutboxEntry;
import com.discordia.bis.application.model.valueObject.ThumbnailJob;
import com.discordia.bis.application.port.out.OutboxRepository;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.ThumbnailEventEncoder;
import com.discordia.bis.application.usecase.thumbnail.publishThumbnailResult.PublishThumbnailResultUseCaseImpl;
import com.discordia.bis.support.ThumbnailSamples;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PublishThumbnailResultUseCaseTest {
  private final OutboxRepository outbox = mock(OutboxRepository.class);
  private final PublishThumbnailResultUseCaseImpl publish =
      new PublishThumbnailResultUseCaseImpl(
          outbox, mock(TaskRepository.class), mock(PayloadService.class), encoder());

  @Test
  void publishesEachThumbnailWithTheContractOfItsKind() {
    assertThat(published(ThumbnailSamples.job()))
        .extracting(OutboxEntry::eventType, OutboxEntry::exchangeName, OutboxEntry::routingKey)
        .containsExactly(
            "AvatarThumbnailCompleted.v1", "avatar.events", "avatar.thumbnail.completed.v1");
    assertThat(published(ThumbnailSamples.serverIconJob()))
        .extracting(OutboxEntry::eventType, OutboxEntry::exchangeName, OutboxEntry::routingKey)
        .containsExactly(
            "ServerIconThumbnailCompleted.v1",
            "server-icon.events",
            "server-icon.thumbnail.completed.v1");
  }

  private OutboxEntry published(ThumbnailJob job) {
    org.mockito.Mockito.clearInvocations(outbox);
    publish.handle(job.available(ThumbnailSamples.output(job), Instant.now()));
    var entry = ArgumentCaptor.forClass(OutboxEntry.class);
    verify(outbox).save(entry.capture());
    return entry.getValue();
  }

  private static ThumbnailEventEncoder encoder() {
    var encoder = mock(ThumbnailEventEncoder.class);
    when(encoder.encode(any())).thenReturn("{}");
    return encoder;
  }
}
