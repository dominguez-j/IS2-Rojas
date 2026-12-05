package com.discordia.server.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.discordia.server.application.command.member.JoinServerByInvitationCommand;
import com.discordia.server.application.port.in.member.JoinServerByInvitationUseCase;
import com.discordia.server.application.result.member.JoinedServerMember;
import com.discordia.server.application.service.ServerApplicationService;
import com.discordia.server.application.service.ServerMemberApplicationService;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMember;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class UsernameAuthenticationIntegrationTest {
  @Autowired private MockMvc mvc;
  @Autowired private SecretKey jwtSecretKey;
  @MockitoBean private ServerApplicationService servers;
  @MockitoBean private ServerMemberApplicationService members;
  @MockitoBean private JoinServerByInvitationUseCase join;
  @MockitoBean private StringRedisTemplate redis;
  private final UUID serverId = UUID.randomUUID();

  @Test
  void createsServerWithAuthenticatedUsernameNotBodyOrRedundantClaim() throws Exception {
    Instant now = Instant.now();
    var server =
        new Server(
            serverId, "Community", null, "mateo", null, now, "mateo", now, "mateo", null, null);
    when(servers.createServer("Community", null, "mateo")).thenReturn(server);

    mvc.perform(
            post("/api/v1/servers/")
                .header("Authorization", bearer("mateo"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Community\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.ownerUsername").value("mateo"))
        .andExpect(jsonPath("$.ownerId").doesNotExist());
    verify(servers).createServer("Community", null, "mateo");
  }

  @Test
  void listsMembershipsUsingSubject() throws Exception {
    when(servers.listServersByUser("mateo")).thenReturn(List.of());
    mvc.perform(get("/api/v1/servers/").header("Authorization", bearer("mateo")))
        .andExpect(status().isOk())
        .andExpect(content().json("[]"));
    verify(servers).listServersByUser("mateo");
  }

  @Test
  void invitationUsesUsernameFromSubject() throws Exception {
    when(join.execute(any()))
        .thenReturn(
            new JoinedServerMember(new ServerMember(serverId, "mateo", Instant.now()), List.of()));
    mvc.perform(
            post("/api/v1/servers/invitations/token/join").header("Authorization", bearer("mateo")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("mateo"))
        .andExpect(jsonPath("$.roles").isArray())
        .andExpect(jsonPath("$.userId").doesNotExist());
    verify(join).execute(new JoinServerByInvitationCommand("token", "mateo"));
  }

  @Test
  void rejectsLegacyUuidSubjectEvenWithUsernameClaim() throws Exception {
    mvc.perform(
            get("/api/v1/servers/").header("Authorization", bearer(UUID.randomUUID().toString())))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(servers);
  }

  @Test
  void rejectsMissingAuthenticationInsteadOfInventingOwner() throws Exception {
    mvc.perform(
            post("/api/v1/servers/")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Community\"}"))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(servers);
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
            .claim("username", "someone-else")
            .build();
    var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    return "Bearer "
        + encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
  }
}
