package com.discordia.server.adapter.out.persistence.icon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.server.domain.model.IconCrop;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import com.discordia.server.domain.model.ServerIconStatus;
import com.discordia.server.domain.model.ServerIconUpload;
import com.discordia.server.domain.model.ServerIconUploadRequest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.data.domain.Pageable;

class ServerIconRepositoryAdaptersTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

  private final ServerIconUploadRepository uploads = mock(ServerIconUploadRepository.class);
  private final ServerIconUploadMapper mapper = new ServerIconUploadMapper();
  private final ServerIconUploadRepositoryAdapter adapter =
      new ServerIconUploadRepositoryAdapter(uploads, mapper);

  @Test
  void mapsEveryFieldBothWaysAndWritesImmediately() {
    var upload =
        pending()
            .approveAndSelect("server-icons/x", "image/webp", 20)
            .withThumbnail(true, "thumbnails/x.webp");
    when(uploads.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));

    assertThat(adapter.save(upload)).isEqualTo(upload);
  }

  @Test
  void delegatesTheQueries() {
    var upload = pending();
    var entity = mapper.toEntity(upload);
    when(uploads.findByIdForUpdate(upload.uploadId())).thenReturn(Optional.of(entity));
    when(uploads.findByUploadIdAndServerId(upload.uploadId(), SERVER_ID))
        .thenReturn(Optional.of(entity));
    when(uploads.findSelectedForUpdate(SERVER_ID)).thenReturn(Optional.empty());
    when(uploads.findByServerIdAndSelectedTrue(SERVER_ID)).thenReturn(Optional.of(entity));
    when(uploads.findByServerIdInAndSelectedTrue(List.of(SERVER_ID))).thenReturn(List.of(entity));
    when(uploads.findByServerIdAndStatusForUpdate(SERVER_ID, ServerIconStatus.PENDING))
        .thenReturn(List.of(entity));
    when(uploads.findByServerIdOrderByCreatedAtAsc(SERVER_ID)).thenReturn(List.of(entity));
    when(uploads.findByStatusAndUploadExpiresAtBeforeOrderByUploadExpiresAtAsc(
            eq(ServerIconStatus.PENDING), eq(NOW), any(Pageable.class)))
        .thenReturn(List.of(entity));

    assertThat(adapter.findByIdForUpdate(upload.uploadId())).contains(upload);
    assertThat(adapter.findByIdAndServerId(upload.uploadId(), SERVER_ID)).contains(upload);
    assertThat(adapter.findCurrentByServerIdForUpdate(SERVER_ID)).isEmpty();
    assertThat(adapter.findCurrentByServerId(SERVER_ID)).contains(upload);
    assertThat(adapter.findCurrentByServerIds(List.of(SERVER_ID))).containsExactly(upload);
    assertThat(adapter.findPendingByServerIdForUpdate(SERVER_ID)).containsExactly(upload);
    assertThat(adapter.findAllByServerId(SERVER_ID)).containsExactly(upload);
    assertThat(adapter.findPendingExpiringBefore(NOW, 10)).containsExactly(upload);
  }

  @Test
  void storesAndReadsFileDeletions() {
    var repository = mock(ServerIconFileDeletionRepository.class);
    var deletionMapper = Mappers.getMapper(ServerIconFileDeletionMapper.class);
    var deletions = new ServerIconFileDeletionRepositoryAdapter(repository, deletionMapper);
    var deletion = ServerIconFileDeletion.requested(pending(), ServerIconFileDeletion.REMOVED, NOW);
    var entity = deletionMapper.toEntity(deletion);
    when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(repository.existsByUploadId(deletion.uploadId())).thenReturn(true);
    when(repository.findByIdForUpdate(deletion.deletionId())).thenReturn(Optional.of(entity));
    when(repository.findUnconfirmedRequestedBefore(NOW, 5)).thenReturn(List.of(entity));

    assertThat(deletions.save(deletion)).isEqualTo(deletion);
    assertThat(deletions.existsByUploadId(deletion.uploadId())).isTrue();
    assertThat(deletions.findByIdForUpdate(deletion.deletionId())).contains(deletion);
    assertThat(deletions.findUnconfirmedRequestedBefore(NOW, 5)).containsExactly(deletion);
  }

  private static ServerIconUpload pending() {
    return ServerIconUpload.pending(
        UUID.randomUUID(),
        SERVER_ID,
        new ServerIconUploadRequest("image/png", 10),
        new IconCrop(300, 200, 5000, 5000, 9000),
        "mateo",
        NOW,
        NOW.plusSeconds(600));
  }
}
