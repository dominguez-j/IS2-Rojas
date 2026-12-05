package com.discordia.user.application.query.getavatarattempt;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.util.*;
import org.junit.jupiter.api.Test;

class GetAvatarAttemptQueryHandlerTest {
  @Test
  void projectsStatusAndDoesNotExposeAnotherOwnersAttempt() {
    var uploads = mock(AvatarUploadRepositoryPort.class);
    var access = mock(AvatarProfileAccess.class);
    var handler = new GetAvatarAttemptQueryHandlerImpl(access, uploads);
    var attempt = upload(1);
    when(uploads.findById(attempt.uploadId())).thenReturn(Optional.of(attempt));
    var query = new GetAvatarAttemptQuery("testuser", attempt.owner(), attempt.uploadId());
    assertThat(handler.handle(query).status()).isEqualTo("UNCONFIRMED");
    var other = new Username("otheruser");
    assertThatThrownBy(
            () -> handler.handle(new GetAvatarAttemptQuery("otheruser", other, attempt.uploadId())))
        .isInstanceOf(ProfileNotFoundException.class);
  }
}
