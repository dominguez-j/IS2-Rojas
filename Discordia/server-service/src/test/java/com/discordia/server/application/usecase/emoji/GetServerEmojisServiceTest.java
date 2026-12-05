package com.discordia.server.application.usecase.emoji;

import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.MEMBER;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.MODERATOR;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.NOW;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.OWNER;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.SERVER_ID;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.emoji;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.pendingEmoji;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.server;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.emoji.GetServerEmojisCommand;
import com.discordia.server.application.port.out.EmojiImageStoragePort;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.application.result.emoji.ServerEmojiCatalog;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.ServerEmoji;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GetServerEmojisServiceTest {

  private EmojiTestFixtures fixtures;
  private ServerEmojiRepositoryPort emojis;
  private final EmojiImageStoragePort storage = mock(EmojiImageStoragePort.class);
  private GetServerEmojisService service;

  @BeforeEach
  void setUp() {
    fixtures = new EmojiTestFixtures();
    emojis = mock(ServerEmojiRepositoryPort.class);
    service =
        new GetServerEmojisService(
            fixtures.servers,
            fixtures.members,
            emojis,
            fixtures.verifier,
            new ServerEmojiCapacity(),
            storage);
    when(storage.readUrl(anyString()))
        .thenAnswer(invocation -> "https://signed/" + invocation.getArgument(0));
    when(fixtures.servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  @Test
  void membersSeeEveryEmojiWithAnImageSignedForReadingIncludingTheDeletedOnes() {
    ServerEmoji deleted = emoji("old").delete(OWNER, NOW);
    ServerEmoji pending = pendingEmoji("loading");
    when(emojis.findAllByServerId(SERVER_ID))
        .thenReturn(List.of(emoji("party"), deleted, pending, pendingEmoji("gone").expire()));

    ServerEmojiCatalog catalog = service.execute(new GetServerEmojisCommand(SERVER_ID, MEMBER));

    assertThat(catalog.emojis())
        .extracting(view -> view.emoji().name())
        .containsExactly("party", "old");
    assertThat(catalog.emojis().get(1).imageUrl())
        .isEqualTo("https://signed/" + deleted.imageObject());
    assertThat(catalog.used()).isEqualTo(2);
    assertThat(catalog.capacity()).isEqualTo(ServerEmojiCapacity.BASE_SLOTS);
  }

  @Test
  void managersAlsoSeePendingAndRejectedButNeverExpired() {
    when(emojis.findAllByServerId(SERVER_ID))
        .thenReturn(
            List.of(
                pendingEmoji("loading"),
                pendingEmoji("bad").reject("INVALID_IMAGE_FORMAT"),
                pendingEmoji("gone").expire()));

    ServerEmojiCatalog catalog = service.execute(new GetServerEmojisCommand(SERVER_ID, MODERATOR));

    assertThat(catalog.emojis())
        .extracting(view -> view.emoji().name())
        .containsExactly("loading", "bad");
    assertThat(catalog.emojis()).allSatisfy(view -> assertThat(view.imageUrl()).isNull());
  }

  @Test
  void shouldTellWhetherTheViewerCanManage() {
    assertThat(service.execute(new GetServerEmojisCommand(SERVER_ID, MEMBER)).canManage())
        .isFalse();
    assertThat(service.execute(new GetServerEmojisCommand(SERVER_ID, MODERATOR)).canManage())
        .isTrue();
    assertThat(service.execute(new GetServerEmojisCommand(SERVER_ID, OWNER)).canManage()).isTrue();
  }

  @Test
  void shouldRejectANonMember() {
    assertThatThrownBy(() -> service.execute(new GetServerEmojisCommand(SERVER_ID, "extrano")))
        .isInstanceOf(ServerAccessDeniedException.class);
  }
}
