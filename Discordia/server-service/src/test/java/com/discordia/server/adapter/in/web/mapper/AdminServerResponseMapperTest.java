package com.discordia.server.adapter.in.web.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.in.web.dto.server.AdminServerPageResponse;
import com.discordia.server.application.result.AdminServerPage;
import com.discordia.server.application.result.AdminServerSummary;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class AdminServerResponseMapperTest {

  @Autowired private AdminServerResponseMapper mapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant CREATED_AT = Instant.parse("2026-09-01T12:00:00Z");

  @Test
  void shouldMapSummaryToResponse() {
    AdminServerPageResponse response =
        mapper.toPageResponse(
            new AdminServerPage(
                List.of(new AdminServerSummary(SERVER_ID, "Facultad IS2", "owner", 42, CREATED_AT)),
                0,
                20,
                1,
                1));

    assertThat(response).isNotNull();
    assertThat(response.page()).isZero();
    assertThat(response.size()).isEqualTo(20);
    assertThat(response.totalElements()).isEqualTo(1);
    assertThat(response.totalPages()).isEqualTo(1);
    assertThat(response.content()).hasSize(1);
    assertThat(response.content().getFirst().serverId()).isEqualTo(SERVER_ID);
    assertThat(response.content().getFirst().name()).isEqualTo("Facultad IS2");
    assertThat(response.content().getFirst().ownerUsername()).isEqualTo("owner");
    assertThat(response.content().getFirst().memberCount()).isEqualTo(42);
    assertThat(response.content().getFirst().createdAt()).isEqualTo(CREATED_AT);
  }

  @Test
  void shouldMapPageWithoutContent() {
    AdminServerPageResponse response =
        mapper.toPageResponse(new AdminServerPage(List.of(), 2, 10, 0, 0));

    assertThat(response.content()).isEmpty();
    assertThat(response.page()).isEqualTo(2);
    assertThat(response.size()).isEqualTo(10);
  }
}
