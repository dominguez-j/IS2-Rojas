package com.discordia.server.adapter.in.web.controller.ownership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.out.persistence.ownership.OwnershipTransferRepository;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.model.OwnershipTransfer;
import com.discordia.server.domain.model.Server;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Recorre los criterios de aceptación con el flujo real (seguridad, controller, casos de uso y
 * persistencia JPA de transferencias). Servidores y membresías se simulan por el mismo motivo que
 * en el flujo de invitaciones: su esquema depende de defaults de PostgreSQL que H2 no reproduce.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OwnershipTransferFlowIntegrationTest {
  @Autowired private MockMvc mvc;
  @Autowired private SecretKey jwtSecretKey;
  @Autowired private OwnershipTransferRepository transferRepository;
  @MockitoBean private ServerRepositoryPort servers;
  @MockitoBean private ServerMemberRepositoryPort members;
  @MockitoBean private StringRedisTemplate redis;

  private final UUID serverId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    Instant now = Instant.now();
    Server server =
        new Server(
            serverId, "Devs Club", null, "owner", null, now, "owner", now, "owner", null, null);
    when(servers.findById(serverId)).thenReturn(Optional.of(server));
    when(servers.findAllActiveByIdIn(List.of(serverId))).thenReturn(List.of(server));
    when(members.existsByServerIdAndUsername(serverId, "owner")).thenReturn(true);
    when(members.existsByServerIdAndUsername(serverId, "juan")).thenReturn(true);
  }

  @AfterEach
  void tearDown() {
    transferRepository.deleteAll();
  }

  @Test
  void recipientAcceptsAndBecomesTheOwner() throws Exception {
    String transferId = requestTransferTo("juan");

    mvc.perform(
            get("/api/v1/servers/users/me/ownership-transfers")
                .header("Authorization", bearer("juan")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].transferId").value(transferId))
        .andExpect(jsonPath("$[0].serverName").value("Devs Club"));

    mvc.perform(
            post("/api/v1/servers/ownership-transfers/" + transferId + "/accept")
                .header("Authorization", bearer("juan")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ACCEPTED"));

    ArgumentCaptor<Server> saved = ArgumentCaptor.forClass(Server.class);
    verify(servers).save(saved.capture());
    assertThat(saved.getValue().ownerUsername()).isEqualTo("juan");
    verify(members, never()).delete(any(), any());
    assertThat(transferRepository.findAll().getFirst().getStatus())
        .isEqualTo(OwnershipTransfer.Status.ACCEPTED);

    mvc.perform(
            get("/api/v1/servers/users/me/ownership-transfers")
                .header("Authorization", bearer("juan")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void transferToNonMemberIsNotAllowed() throws Exception {
    mvc.perform(
            post("/api/v1/servers/" + serverId + "/ownership-transfers")
                .header("Authorization", bearer("owner"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetUsername\":\"extrano\"}"))
        .andExpect(status().isUnprocessableContent());

    assertThat(transferRepository.count()).isZero();
  }

  @Test
  void rejectedTransferKeepsTheOriginalOwner() throws Exception {
    String transferId = requestTransferTo("juan");

    mvc.perform(
            post("/api/v1/servers/ownership-transfers/" + transferId + "/reject")
                .header("Authorization", bearer("juan")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REJECTED"));

    verify(servers, never()).save(any());
    mvc.perform(
            post("/api/v1/servers/ownership-transfers/" + transferId + "/accept")
                .header("Authorization", bearer("juan")))
        .andExpect(status().isConflict());
  }

  @Test
  void ownerSeesThePendingTransferAndCannotStartAnother() throws Exception {
    String transferId = requestTransferTo("juan");

    mvc.perform(
            get("/api/v1/servers/" + serverId + "/ownership-transfers")
                .header("Authorization", bearer("owner")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].transferId").value(transferId))
        .andExpect(jsonPath("$[0].toUsername").value("juan"));

    mvc.perform(
            post("/api/v1/servers/" + serverId + "/ownership-transfers")
                .header("Authorization", bearer("owner"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetUsername\":\"juan\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void anonymousUserCannotRequestTransfer() throws Exception {
    mvc.perform(
            post("/api/v1/servers/" + serverId + "/ownership-transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetUsername\":\"juan\"}"))
        .andExpect(status().isUnauthorized());
  }

  private String requestTransferTo(String target) throws Exception {
    String body =
        mvc.perform(
                post("/api/v1/servers/" + serverId + "/ownership-transfers")
                    .header("Authorization", bearer("owner"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"targetUsername\":\"" + target + "\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(body, "$.transferId");
  }

  private String bearer(String subject) {
    Instant now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("https://gateway.discordia.local")
            .subject(subject)
            .issuedAt(now)
            .expiresAt(now.plusSeconds(60))
            .claim("sid", UUID.randomUUID().toString())
            .build();
    var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    return "Bearer "
        + encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
  }
}
