package com.discordia.server.application.usecase.server;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.port.out.ServerDeletionCleanupPort;
import com.discordia.server.application.port.out.ServerDeletionJobPort;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.application.result.server.ServerDeletionJob;
import com.discordia.server.application.usecase.emoji.EmojiFileCleanup;
import com.discordia.server.application.usecase.icon.ServerIconFileCleanup;
import com.discordia.server.domain.model.EmojiUpload;
import com.discordia.server.domain.model.IconCrop;
import com.discordia.server.domain.model.ServerEmoji;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import com.discordia.server.domain.model.ServerIconUpload;
import com.discordia.server.domain.model.ServerIconUploadRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ServerDeletionProcessorTest {

  private static final Instant NOW = Instant.parse("2026-10-19T12:00:00Z");

  private ServerDeletionJobPort jobs;
  private ServerDeletionCleanupPort cleanup;
  private ServerEmojiRepositoryPort emojis;
  private EmojiFileCleanup emojiFiles;
  private ServerIconUploadRepositoryPort icons;
  private ServerIconFileCleanup iconFiles;
  private ServerDeletionProcessor processor;
  private ServerDeletionJob job;

  @BeforeEach
  void setUp() {
    jobs = Mockito.mock(ServerDeletionJobPort.class);
    cleanup = Mockito.mock(ServerDeletionCleanupPort.class);
    emojis = Mockito.mock(ServerEmojiRepositoryPort.class);
    emojiFiles = Mockito.mock(EmojiFileCleanup.class);
    icons = Mockito.mock(ServerIconUploadRepositoryPort.class);
    iconFiles = Mockito.mock(ServerIconFileCleanup.class);
    processor =
        new ServerDeletionProcessor(
            jobs, cleanup, emojis, emojiFiles, icons, iconFiles, Clock.fixed(NOW, ZoneOffset.UTC));
    job =
        new ServerDeletionJob(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "mateo",
            NOW.minusSeconds(5),
            UUID.randomUUID(),
            1);
  }

  @Test
  void hardDeletesAndCompletesTheJob() {
    when(jobs.markCompleted(job.jobId(), job.claimToken(), NOW)).thenReturn(true);

    processor.process(job);

    verify(cleanup).hardDeleteServer(job.serverId());
    verify(jobs).markCompleted(job.jobId(), job.claimToken(), NOW);
  }

  @Test
  void doesNotCompleteTheJobWhenTheCleanupFails() {
    Mockito.doThrow(new IllegalStateException("database down"))
        .when(cleanup)
        .hardDeleteServer(job.serverId());

    assertThatThrownBy(() -> processor.process(job)).isInstanceOf(IllegalStateException.class);

    verify(jobs, never()).markCompleted(job.jobId(), job.claimToken(), NOW);
  }

  @Test
  void requestsTheEmojiFileDeletionsBeforeTheCascadeRemovesTheEmojis() {
    var available =
        ServerEmoji.pending(
                UUID.randomUUID(),
                job.serverId(),
                "party",
                new EmojiUpload("image/png", 10),
                "mateo",
                NOW,
                NOW.plusSeconds(600))
            .approve("emojis/x", "image/png", 10);
    var removed = available.delete("mateo", NOW);
    when(emojis.findAllByServerId(job.serverId())).thenReturn(List.of(available, removed));
    when(jobs.markCompleted(job.jobId(), job.claimToken(), NOW)).thenReturn(true);

    processor.process(job);

    var order = inOrder(emojiFiles, cleanup);
    order.verify(emojiFiles).request(available, EmojiFileCleanup.SERVER_DELETED);
    order.verify(emojiFiles).request(removed, EmojiFileCleanup.SERVER_DELETED);
    order.verify(cleanup).hardDeleteServer(job.serverId());
  }

  @Test
  void doesNotDeleteTheServerWhenTheEmojiFileDeletionsCannotBeRecorded() {
    var emoji =
        ServerEmoji.pending(
            UUID.randomUUID(),
            job.serverId(),
            "party",
            new EmojiUpload("image/png", 10),
            "mateo",
            NOW,
            NOW.plusSeconds(600));
    when(emojis.findAllByServerId(job.serverId())).thenReturn(List.of(emoji));
    Mockito.doThrow(new IllegalStateException("database down"))
        .when(emojiFiles)
        .request(emoji, EmojiFileCleanup.SERVER_DELETED);

    assertThatThrownBy(() -> processor.process(job)).isInstanceOf(IllegalStateException.class);

    verify(cleanup, never()).hardDeleteServer(job.serverId());
    verify(jobs, never()).markCompleted(job.jobId(), job.claimToken(), NOW);
  }

  @Test
  void requestsTheServerIconFileDeletionsBeforeTheCascadeRemovesTheUploads() {
    var icon =
        ServerIconUpload.pending(
            UUID.randomUUID(),
            job.serverId(),
            new ServerIconUploadRequest("image/png", 10),
            new IconCrop(100, 100, null, null, null),
            "mateo",
            NOW,
            NOW.plusSeconds(600));
    when(icons.findAllByServerId(job.serverId())).thenReturn(List.of(icon));
    when(jobs.markCompleted(job.jobId(), job.claimToken(), NOW)).thenReturn(true);

    processor.process(job);

    var order = inOrder(iconFiles, cleanup);
    order.verify(iconFiles).request(icon, ServerIconFileDeletion.SERVER_DELETED);
    order.verify(cleanup).hardDeleteServer(job.serverId());
  }
}
