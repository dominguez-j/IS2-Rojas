package com.discordia.server.application.usecase.emoji;

import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.CLOCK;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.NOW;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.pendingEmoji;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.domain.model.EmojiStatus;
import com.discordia.server.domain.model.ServerEmoji;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ExpireEmojiUploadsServiceTest {

  @Test
  void expiresPendingUploadsOnlyAfterTheValidationGrace() {
    var emojis = mock(ServerEmojiRepositoryPort.class);
    ServerEmoji pending = pendingEmoji("party");
    var limit = NOW.minus(ExpireEmojiUploadsService.VALIDATION_GRACE);
    when(emojis.findPendingExpiringBefore(limit, ExpireEmojiUploadsService.BATCH_SIZE))
        .thenReturn(List.of(pending));

    when(emojis.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    var fileCleanup = mock(EmojiFileCleanup.class);

    int expired = new ExpireEmojiUploadsService(emojis, fileCleanup, CLOCK).execute();

    assertThat(expired).isEqualTo(1);
    ArgumentCaptor<ServerEmoji> saved = ArgumentCaptor.forClass(ServerEmoji.class);
    verify(emojis).save(saved.capture());
    assertThat(saved.getValue().status()).isEqualTo(EmojiStatus.EXPIRED);
    verify(fileCleanup).request(saved.getValue(), EmojiFileCleanup.EXPIRED);
  }
}
