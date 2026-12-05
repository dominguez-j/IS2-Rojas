package com.discordia.user.application.service.avatar;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.port.out.ThumbnailRefreshNotifier;
import com.discordia.user.domain.port.out.AvatarThumbnailRepositoryPort;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AvatarThumbnailRefreshTest {
  private final AvatarThumbnailRepositoryPort thumbnails =
      mock(AvatarThumbnailRepositoryPort.class);
  private final ThumbnailRefreshNotifier notifier = mock(ThumbnailRefreshNotifier.class);
  private final AvatarThumbnailRefresh refresh =
      new AvatarThumbnailRefresh(() -> true, thumbnails, notifier);

  @Test
  void notifiesWhenThumbnailArrivesAfterApproval() {
    var pending = upload(1);
    var valid = pending.applyImageValidationResult(approved(pending), true);

    refresh.whenAvailable(valid, availableThumbnail(valid));

    verify(notifier).notifyAfterCommit(valid.owner(), valid.uploadId());
  }

  @Test
  void waitsForApprovalWhenThumbnailArrivesFirst() {
    var pending = upload(1);
    var thumbnail = availableThumbnail(pending);
    refresh.whenAvailable(pending, thumbnail);
    verifyNoInteractions(notifier);

    var valid = pending.applyImageValidationResult(approved(pending), true);
    when(thumbnails.findById(valid.uploadId())).thenReturn(Optional.of(thumbnail));

    refresh.whenApproved(valid);

    verify(notifier).notifyAfterCommit(valid.owner(), valid.uploadId());
  }

  @Test
  void skipsFailedAndInvalidatedThumbnailsAndDisabledFeature() {
    var pending = upload(1);
    var valid = pending.applyImageValidationResult(approved(pending), true);
    refresh.whenAvailable(valid, failedThumbnail(valid));
    refresh.whenAvailable(valid, availableThumbnail(valid).invalidate(NOW));
    refresh.whenApproved(valid);
    var disabled = new AvatarThumbnailRefresh(() -> false, thumbnails, notifier);
    disabled.whenAvailable(valid, availableThumbnail(valid));
    disabled.whenApproved(valid);

    verifyNoInteractions(notifier);
  }
}
