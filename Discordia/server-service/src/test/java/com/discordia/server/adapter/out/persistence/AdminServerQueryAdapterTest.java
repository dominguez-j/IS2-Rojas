package com.discordia.server.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.server.adapter.out.persistence.channel.ChannelRepository;
import com.discordia.server.adapter.out.persistence.member.ServerMemberRepository;
import com.discordia.server.adapter.out.persistence.report.ServerReportRepository;
import com.discordia.server.adapter.out.persistence.server.AdminServerProjection;
import com.discordia.server.adapter.out.persistence.server.AdminServerQueryAdapter;
import com.discordia.server.adapter.out.persistence.server.ServerRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class AdminServerQueryAdapterTest {

  @Test
  void mapsPagedServerSummaries() {
    ServerRepository repository = mock(ServerRepository.class);
    AdminServerProjection projection = mock(AdminServerProjection.class);
    UUID serverId = UUID.randomUUID();
    Instant createdAt = Instant.parse("2026-09-01T12:00:00Z");
    when(projection.getServerId()).thenReturn(serverId);
    when(projection.getName()).thenReturn("Facultad IS2");
    when(projection.getOwnerUsername()).thenReturn("owner");
    when(projection.getMemberCount()).thenReturn(42L);
    when(projection.getCreatedAt()).thenReturn(createdAt);
    when(repository.searchForAdministration(
            eq("IS2"), org.mockito.ArgumentMatchers.any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(projection)));

    var result =
        new AdminServerQueryAdapter(
                repository,
                mock(ServerMemberRepository.class),
                mock(ChannelRepository.class),
                mock(ServerReportRepository.class))
            .search("  IS2  ", 0, 20);

    assertThat(result.content()).hasSize(1);
    assertThat(result.content().getFirst().serverId()).isEqualTo(serverId);
    assertThat(result.content().getFirst().memberCount()).isEqualTo(42);
  }
}
