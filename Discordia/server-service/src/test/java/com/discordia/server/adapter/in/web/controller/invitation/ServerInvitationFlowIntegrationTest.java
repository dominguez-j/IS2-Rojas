package com.discordia.server.adapter.in.web.controller.invitation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.out.persistence.invitation.ServerInvitationEntity;
import com.discordia.server.adapter.out.persistence.invitation.ServerInvitationRepository;
import com.discordia.server.application.port.out.InvitationTokenHasher;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMember;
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
 * Recorre el flujo real de invitaciones (controller, casos de uso, hash y persistencia JPA): se
 * crea una invitación y otro usuario se une con el token. Servidores y membresías se simulan porque
 * su esquema depende de defaults de PostgreSQL que H2 no reproduce; los roles se simulan porque el
 * servidor de prueba no existe en la base y el join debe resolver el rol por defecto (@everyone).
 */
@SpringBootTest
@AutoConfigureMockMvc
class ServerInvitationFlowIntegrationTest {
  @Autowired private MockMvc mvc;
  @Autowired private SecretKey jwtSecretKey;
  @Autowired private ServerInvitationRepository invitationRepository;
  @Autowired private InvitationTokenHasher tokenHasher;
  @MockitoBean private ServerRepositoryPort servers;
  @MockitoBean private ServerMemberRepositoryPort members;
  @MockitoBean private RoleRepositoryPort roles;
  @MockitoBean private MemberRoleRepositoryPort memberRoles;
  @MockitoBean private StringRedisTemplate redis;

  private final UUID serverId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    Instant now = Instant.now();
    when(servers.findById(serverId))
        .thenReturn(
            Optional.of(
                new Server(
                    serverId,
                    "Comunidad",
                    null,
                    "owner",
                    null,
                    now,
                    "owner",
                    now,
                    "owner",
                    null,
                    null)));
    when(members.save(any())).thenAnswer(call -> call.getArgument(0));
    when(roles.findByServerId(serverId))
        .thenReturn(
            List.of(
                new Role(
                    1L,
                    serverId,
                    Role.EVERYONE_NAME,
                    "#99AAB5",
                    Role.EVERYONE_POSITION,
                    now,
                    "owner",
                    now,
                    "owner",
                    null,
                    null)));
    when(memberRoles.save(any())).thenAnswer(call -> call.getArgument(0));
  }

  @AfterEach
  void tearDown() {
    invitationRepository.deleteAll();
  }

  @Test
  void createdInvitationStoresOnlyTheHashAndLetsAnotherUserJoin() throws Exception {
    String body =
        mvc.perform(
                post("/api/v1/servers/" + serverId + "/invitations")
                    .header("Authorization", bearer("owner"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"maxUses\":1}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.maxUses").value(1))
            .andExpect(jsonPath("$.expiresAt").exists())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String token = JsonPath.read(body, "$.token");

    ServerInvitationEntity stored = invitationRepository.findAll().getFirst();
    assertThat(stored.getTokenHash()).isEqualTo(tokenHasher.hash(token)).isNotEqualTo(token);
    assertThat(stored.getCreatedBy()).isEqualTo("owner");

    mvc.perform(
            post("/api/v1/servers/invitations/" + token + "/join")
                .header("Authorization", bearer("mateo")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.serverId").value(serverId.toString()))
        .andExpect(jsonPath("$.username").value("mateo"))
        .andExpect(jsonPath("$.roles[0]").value(Role.EVERYONE_NAME));
    verify(members).save(any(ServerMember.class));

    mvc.perform(
            post("/api/v1/servers/invitations/" + token + "/join")
                .header("Authorization", bearer("lucia")))
        .andExpect(status().isNotFound());
  }

  @Test
  void nonMemberCannotCreateInvitation() throws Exception {
    mvc.perform(
            post("/api/v1/servers/" + serverId + "/invitations")
                .header("Authorization", bearer("intruso")))
        .andExpect(status().isForbidden());
    assertThat(invitationRepository.count()).isZero();
  }

  @Test
  void anonymousUserCannotCreateInvitation() throws Exception {
    mvc.perform(post("/api/v1/servers/" + serverId + "/invitations"))
        .andExpect(status().isUnauthorized());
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
