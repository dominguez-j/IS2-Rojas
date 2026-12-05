package com.discordia.server.adapter.out.persistence.ban;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
class ServerBanRepositoryAdapterTest {

  @Mock private ServerBanRepository repository;

  @Mock private ServerBanMapper mapper;

  @InjectMocks private ServerBanRepositoryAdapter adapter;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "lucia";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @Test
  void shouldSaveABan() {
    ServerBan domain = ServerBan.of(SERVER_ID, USERNAME, "mateo", NOW);
    ServerBanEntity entity = entity();

    when(mapper.toEntity(domain)).thenReturn(entity);
    when(repository.save(entity)).thenReturn(entity);
    when(mapper.toDomain(entity)).thenReturn(domain);

    ServerBan result = adapter.save(domain);

    assertThat(result).isEqualTo(domain);
    verify(repository).save(entity);
  }

  @Test
  void shouldCheckTheBanByCompositeId() {
    when(repository.existsByIdServerIdAndIdUsername(SERVER_ID, USERNAME)).thenReturn(true);

    assertThat(adapter.existsByServerIdAndUsername(SERVER_ID, USERNAME)).isTrue();
  }

  @Test
  void shouldListTheBansOfAServer() {
    ServerBan domain = ServerBan.of(SERVER_ID, USERNAME, "mateo", NOW);
    ServerBanEntity entity = entity();
    when(repository.findByIdServerIdOrderByBannedAtDesc(SERVER_ID)).thenReturn(List.of(entity));
    when(mapper.toDomain(entity)).thenReturn(domain);

    assertThat(adapter.findByServerId(SERVER_ID)).containsExactly(domain);
  }

  @Test
  void shouldDeleteTheBanByCompositeId() {
    adapter.delete(SERVER_ID, USERNAME);

    verify(repository).deleteById(new ServerBanId(SERVER_ID, USERNAME));
  }

  private ServerBanEntity entity() {
    return new ServerBanEntity(new ServerBanId(SERVER_ID, USERNAME), "mateo", NOW);
  }
}
