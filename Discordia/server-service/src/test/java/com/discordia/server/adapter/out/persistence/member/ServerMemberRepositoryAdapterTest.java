package com.discordia.server.adapter.out.persistence.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.adapter.out.persistence.role.MemberRoleRepository;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServerMemberRepositoryAdapterTest {

  @Mock private ServerMemberRepository repository;

  @Mock private MemberRoleRepository memberRoleRepository;

  @Mock private ServerMemberMapper mapper;

  @InjectMocks private ServerMemberRepositoryAdapter adapter;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "username";

  @Test
  void shouldSaveMember() {
    Instant now = Instant.now();
    ServerMember domain = new ServerMember(SERVER_ID, USERNAME, now);
    ServerMemberEntity entity =
        new ServerMemberEntity(new ServerMemberId(SERVER_ID, USERNAME), now);

    when(mapper.toEntity(domain)).thenReturn(entity);
    when(repository.save(entity)).thenReturn(entity);
    when(mapper.toDomain(entity)).thenReturn(domain);

    ServerMember result = adapter.save(domain);

    assertThat(result).isEqualTo(domain);
    verify(repository).save(entity);
  }

  @Test
  void shouldFindByUsername() {
    Instant now = Instant.now();
    ServerMemberEntity entity =
        new ServerMemberEntity(new ServerMemberId(SERVER_ID, USERNAME), now);
    ServerMember domain = new ServerMember(SERVER_ID, USERNAME, now);

    when(repository.findByIdUsername(USERNAME)).thenReturn(List.of(entity));
    when(mapper.toDomain(entity)).thenReturn(domain);

    List<ServerMember> result = adapter.findByUsername(USERNAME);

    assertThat(result).containsExactly(domain);
  }

  @Test
  void shouldCheckMembershipByCompositeId() {
    when(repository.existsById(new ServerMemberId(SERVER_ID, USERNAME))).thenReturn(true);

    assertThat(adapter.existsByServerIdAndUsername(SERVER_ID, USERNAME)).isTrue();
  }

  @Test
  void shouldDeleteMemberByCompositeId() {
    adapter.delete(SERVER_ID, USERNAME);

    verify(memberRoleRepository).deleteAllByServerIdAndMemberUsername(SERVER_ID, USERNAME);
    verify(repository).deleteById(new ServerMemberId(SERVER_ID, USERNAME));
  }
}
