package com.discordia.server.application.usecase.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.moderation.GetBlockedWordsCommand;
import com.discordia.server.application.port.out.BlockedWordRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GetBlockedWordsServiceTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000500");
  private static final String REQUESTER = "mateo";

  private BlockedWordRepositoryPort blockedWords;
  private ServerPermissionVerifier permissionVerifier;
  private GetBlockedWordsService service;

  @BeforeEach
  void setUp() {
    blockedWords = mock(BlockedWordRepositoryPort.class);
    permissionVerifier = mock(ServerPermissionVerifier.class);
    service = new GetBlockedWordsService(blockedWords, permissionVerifier);
  }

  @Test
  void shouldRequireTheManageMessagesPermissionAndReturnTheList() {
    List<ServerBlockedWord> expected = List.of(ServerBlockedWord.of(SERVER_ID, "spam"));
    when(blockedWords.findByServerId(SERVER_ID)).thenReturn(expected);

    List<ServerBlockedWord> result =
        service.execute(new GetBlockedWordsCommand(SERVER_ID), REQUESTER);

    verify(permissionVerifier).require(SERVER_ID, REQUESTER, Permission.MANAGE_MESSAGES);
    assertThat(result).isEqualTo(expected);
  }
}
