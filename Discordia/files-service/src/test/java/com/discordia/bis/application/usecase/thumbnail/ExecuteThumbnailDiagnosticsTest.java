package com.discordia.bis.application.usecase.thumbnail;

import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.exception.ThumbnailProviderFailure;
import com.discordia.bis.application.exception.ThumbnailRejected;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.MutationResult;
import com.discordia.bis.application.usecase.thumbnail.completeThumbnail.CompleteThumbnailUseCase;
import com.discordia.bis.application.usecase.thumbnail.executeThumbnail.ExecuteThumbnailUseCaseImpl;
import com.discordia.bis.application.usecase.thumbnail.prepareThumbnail.PrepareThumbnailUseCase;
import com.discordia.bis.application.usecase.thumbnail.recordThumbnailFailure.RecordThumbnailFailureUseCase;
import com.discordia.bis.support.ThumbnailSamples;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class ExecuteThumbnailDiagnosticsTest {
  private final PrepareThumbnailUseCase prepare = mock(PrepareThumbnailUseCase.class);
  private final CompleteThumbnailUseCase complete = mock(CompleteThumbnailUseCase.class);
  private final RecordThumbnailFailureUseCase failures = mock(RecordThumbnailFailureUseCase.class);
  private final ThumbnailStorage storage = mock(ThumbnailStorage.class);
  private final ThumbnailTransformer transformer = mock(ThumbnailTransformer.class);
  private final WorkflowLog log = mock(WorkflowLog.class);
  private final ExecuteThumbnailUseCaseImpl usecase =
      new ExecuteThumbnailUseCaseImpl(prepare, complete, failures, storage, transformer, log);
  private final TaskClaim claim =
      new TaskClaim(
          UUID.randomUUID(),
          TaskKind.GENERATE_THUMBNAIL,
          "{}",
          UUID.randomUUID(),
          Instant.now().plusSeconds(60));

  @Test
  void recordsProviderFailureStageOnlyAfterDurableFailureWasApplied() {
    var job = ThumbnailSamples.job();
    var failure = new ThumbnailProviderFailure("HTTP_STATUS", 503, null);
    when(prepare.handle(claim, ThumbnailStage.PREPARE)).thenReturn(Optional.of(job));
    when(prepare.handle(claim, ThumbnailStage.TRANSFORM)).thenReturn(Optional.of(job));
    when(storage.find(job)).thenReturn(Optional.empty());
    when(transformer.transform(job)).thenThrow(failure);
    when(failures.handle(claim, Optional.empty())).thenReturn(new MutationResult(true));
    usecase.handle(claim);
    var order = inOrder(failures, log);
    order.verify(failures).handle(claim, Optional.empty());
    order.verify(log).thumbnailFailed(claim, failure, "TRANSFORM");
    verifyNoInteractions(complete);
    verify(storage, never()).write(any(), any());
  }

  @Test
  void staleFailureIsNotReportedAsRecordedAndRejectionKeepsItsReason() {
    var rejected = new ThumbnailRejected("INVALID_OUTPUT");
    when(prepare.handle(claim, ThumbnailStage.PREPARE)).thenThrow(rejected);
    when(failures.handle(claim, Optional.of("INVALID_OUTPUT")))
        .thenReturn(new MutationResult(false));
    usecase.handle(claim);
    verify(failures).handle(claim, Optional.of("INVALID_OUTPUT"));
    verifyNoInteractions(log, complete, storage, transformer);
  }
}
