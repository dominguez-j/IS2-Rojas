package com.discordia.server.application.usecase.emoji;

import static org.mockito.Mockito.mock;

import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.EmojiUpload;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerEmoji;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.mockito.Mockito;

/** Servidor, roles y emojis de ejemplo compartidos por los tests de emojis. */
final class EmojiTestFixtures {

  static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  static final UUID EMOJI_ID = UUID.fromString("00000000-0000-0000-0000-000000000200");
  static final String OWNER = "mateo";
  static final String MODERATOR = "lucia";
  static final String MEMBER = "pedro";
  static final Long MODERATOR_ROLE = 7L;
  static final Instant NOW = Instant.parse("2026-11-03T12:00:00Z");
  static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  final ServerRepositoryPort servers = mock(ServerRepositoryPort.class);
  final ServerMemberRepositoryPort members = mock(ServerMemberRepositoryPort.class);
  final MemberRoleRepositoryPort memberRoles = mock(MemberRoleRepositoryPort.class);
  final RolePermissionRepositoryPort rolePermissions = mock(RolePermissionRepositoryPort.class);

  final ServerPermissionVerifier verifier =
      new ServerPermissionVerifier(
          members,
          memberRoles,
          rolePermissions,
          mock(ServerMuteRepositoryPort.class),
          servers,
          CLOCK);

  /** {@code lucia} es miembro con un rol que trae manage_emojis; {@code pedro}, miembro sin él. */
  EmojiTestFixtures() {
    Mockito.when(members.existsByServerIdAndUsername(SERVER_ID, MODERATOR)).thenReturn(true);
    Mockito.when(members.existsByServerIdAndUsername(SERVER_ID, MEMBER)).thenReturn(true);
    Mockito.when(
            memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, MODERATOR))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, MODERATOR, MODERATOR_ROLE, OWNER)));
    Mockito.when(rolePermissions.findByRoleIdIn(List.of(MODERATOR_ROLE)))
        .thenReturn(List.of(RolePermission.grant(MODERATOR_ROLE, Permission.MANAGE_EMOJIS, OWNER)));
  }

  static Server server() {
    return new Server(SERVER_ID, "server", null, OWNER, null, NOW, OWNER, NOW, OWNER, null, null);
  }

  static ServerEmoji pendingEmoji(String name) {
    return ServerEmoji.pending(
        UUID.randomUUID(),
        SERVER_ID,
        name,
        new EmojiUpload("image/png", 10),
        OWNER,
        NOW,
        NOW.plusSeconds(600));
  }

  static ServerEmoji emoji(String name) {
    var pending = pendingEmoji(name);
    return pending.approve("emojis/" + pending.emojiId(), "image/png", 10);
  }
}
