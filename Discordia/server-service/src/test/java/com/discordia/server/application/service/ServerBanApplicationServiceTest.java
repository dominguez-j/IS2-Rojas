package com.discordia.server.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.BanMemberCommand;
import com.discordia.server.application.command.member.ListServerBansCommand;
import com.discordia.server.application.command.member.UnbanMemberCommand;
import com.discordia.server.application.port.in.member.BanMemberUseCase;
import com.discordia.server.application.port.in.member.ListServerBansUseCase;
import com.discordia.server.application.port.in.member.UnbanMemberUseCase;
import com.discordia.server.domain.model.ServerBan;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServerBanApplicationServiceTest {

  @Mock private BanMemberUseCase banMemberUseCase;

  @Mock private UnbanMemberUseCase unbanMemberUseCase;

  @Mock private ListServerBansUseCase listServerBansUseCase;

  @InjectMocks private ServerBanApplicationService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "lucia";
  private static final String REQUESTER = "mateo";

  @Test
  void shouldDelegateBanMemberToUseCase() {
    service.banMember(SERVER_ID, USERNAME, REQUESTER);

    verify(banMemberUseCase).execute(new BanMemberCommand(SERVER_ID, USERNAME), REQUESTER);
  }

  @Test
  void shouldDelegateUnbanMemberToUseCase() {
    service.unbanMember(SERVER_ID, USERNAME, REQUESTER);

    verify(unbanMemberUseCase).execute(new UnbanMemberCommand(SERVER_ID, USERNAME), REQUESTER);
  }

  @Test
  void shouldDelegateListBansToUseCase() {
    ServerBan ban = ServerBan.of(SERVER_ID, USERNAME, REQUESTER, Instant.now());
    when(listServerBansUseCase.execute(new ListServerBansCommand(SERVER_ID), REQUESTER))
        .thenReturn(List.of(ban));

    assertThat(service.listBans(SERVER_ID, REQUESTER)).containsExactly(ban);
  }
}
