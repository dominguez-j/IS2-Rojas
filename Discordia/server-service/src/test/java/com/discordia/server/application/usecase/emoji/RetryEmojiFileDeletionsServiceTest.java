package com.discordia.server.application.usecase.emoji;

import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.CLOCK;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.NOW;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.pendingEmoji;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.port.out.EmojiFileDeletionRepositoryPort;
import com.discordia.server.application.port.out.EmojiFileDeletionRequestPort;
import com.discordia.server.domain.model.EmojiFileDeletion;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RetryEmojiFileDeletionsServiceTest {

  @Test
  void requestsAgainWithTheNextNumberTheDeletionsThatWereNotConfirmedInTime() {
    var deletions = mock(EmojiFileDeletionRepositoryPort.class);
    var requests = mock(EmojiFileDeletionRequestPort.class);
    var unconfirmed =
        EmojiFileDeletion.requested(pendingEmoji("party"), "EXPIRED", NOW.minusSeconds(3600));
    when(deletions.findUnconfirmedRequestedBefore(
            NOW.minus(RetryEmojiFileDeletionsService.CONFIRMATION_WAIT),
            RetryEmojiFileDeletionsService.BATCH_SIZE))
        .thenReturn(List.of(unconfirmed));
    when(deletions.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    int retried = new RetryEmojiFileDeletionsService(deletions, requests, CLOCK).execute();

    assertThat(retried).isEqualTo(1);
    ArgumentCaptor<EmojiFileDeletion> requested = ArgumentCaptor.forClass(EmojiFileDeletion.class);
    verify(requests).request(requested.capture());
    assertThat(requested.getValue().deletionId()).isEqualTo(unconfirmed.deletionId());
    assertThat(requested.getValue().requestNo()).isEqualTo(2);
    assertThat(requested.getValue().requestedAt()).isEqualTo(NOW);
    verify(deletions).save(requested.getValue());
  }
}
