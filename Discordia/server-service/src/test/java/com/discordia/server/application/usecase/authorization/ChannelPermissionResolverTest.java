package com.discordia.server.application.usecase.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ChannelPermissionResolverTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000300");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String MEMBER = "lucia";
  private static final Long ROLE_ID = 7L;
  private static final Long OTHER_ROLE_ID = 8L;

  private MemberRoleRepositoryPort memberRoles;
  private RolePermissionRepositoryPort rolePermissions;
  private ChannelRolePermissionRepositoryPort channelRolePermissions;
  private ChannelPermissionResolver resolver;

  @BeforeEach
  void setUp() {
    memberRoles = mock(MemberRoleRepositoryPort.class);
    rolePermissions = mock(RolePermissionRepositoryPort.class);
    channelRolePermissions = mock(ChannelRolePermissionRepositoryPort.class);
    resolver = new ChannelPermissionResolver(memberRoles, rolePermissions, channelRolePermissions);
  }

  @Test
  void shouldKeepGlobalPermissionsWhenTheRoleHasNoOverride() {
    MemberRole assignment = assignment(MEMBER, ROLE_ID);
    RolePermission view = permission(ROLE_ID, Permission.VIEW_CHANNELS);
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, MEMBER))
        .thenReturn(List.of(assignment));
    when(channelRolePermissions.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of());
    when(rolePermissions.findByRoleIdIn(List.of(ROLE_ID))).thenReturn(List.of(view));

    EffectivePermissions permissions =
        resolver.resolve(
            channel(), EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)), MEMBER);

    assertThat(permissions.granted()).containsExactly(Permission.VIEW_CHANNELS);
  }

  @Test
  void shouldReplaceGlobalPermissionsWithTheActiveOverrides() {
    MemberRole assignment = assignment(MEMBER, ROLE_ID);
    ChannelRolePermission send = override(ROLE_ID, Permission.SEND_MESSAGES, true);
    ChannelRolePermission view = override(ROLE_ID, Permission.VIEW_CHANNELS, false);
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, MEMBER))
        .thenReturn(List.of(assignment));
    when(channelRolePermissions.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of(send, view));

    EffectivePermissions permissions =
        resolver.resolve(
            channel(),
            EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES)),
            MEMBER);

    assertThat(permissions.grants(Permission.SEND_MESSAGES)).isTrue();
    assertThat(permissions.grants(Permission.VIEW_CHANNELS)).isFalse();
  }

  @Test
  void shouldBypassOverridesForAdministrators() {
    EffectivePermissions administrator = EffectivePermissions.of(List.of(Permission.ADMINISTRATOR));

    EffectivePermissions permissions = resolver.resolve(channel(), administrator, MEMBER);

    assertThat(permissions).isSameAs(administrator);
    verifyNoInteractions(memberRoles, rolePermissions, channelRolePermissions);
  }

  @Test
  void shouldResolveSeveralMembersInBulkWithTheSameRules() {
    MemberRole memberAssignment = assignment(MEMBER, ROLE_ID);
    MemberRole otherAssignment = assignment("bruno", OTHER_ROLE_ID);
    RolePermission memberView = permission(ROLE_ID, Permission.VIEW_CHANNELS);
    RolePermission otherView = permission(OTHER_ROLE_ID, Permission.VIEW_CHANNELS);
    RolePermission otherSend = permission(OTHER_ROLE_ID, Permission.SEND_MESSAGES);
    ChannelRolePermission otherOverride = override(OTHER_ROLE_ID, Permission.SEND_MESSAGES, true);
    when(memberRoles.findByServerIdAndDeletedAtIsNull(SERVER_ID))
        .thenReturn(List.of(memberAssignment, otherAssignment));
    when(rolePermissions.findByRoleIdIn(any()))
        .thenReturn(List.of(memberView, otherView, otherSend));
    when(channelRolePermissions.findAnyByChannelId(CHANNEL_ID)).thenReturn(List.of(otherOverride));

    Map<String, EffectivePermissions> resolved =
        resolver.resolveForMembers(
            channel(),
            Map.of(
                MEMBER,
                EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)),
                "bruno",
                EffectivePermissions.of(
                    List.of(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES)),
                "owner",
                EffectivePermissions.of(List.of(Permission.ADMINISTRATOR))));

    assertThat(resolved.get(MEMBER).granted()).containsExactly(Permission.VIEW_CHANNELS);
    assertThat(resolved.get("bruno").granted()).containsExactly(Permission.SEND_MESSAGES);
    assertThat(resolved.get("owner").granted()).containsExactly(Permission.ADMINISTRATOR);
  }

  private Channel channel() {
    Instant now = Instant.now();
    return new Channel(
        CHANNEL_ID,
        SERVER_ID,
        null,
        0,
        "general",
        null,
        ChannelType.TEXT,
        now,
        "owner",
        now,
        "owner",
        null,
        null);
  }

  private MemberRole assignment(String username, Long roleId) {
    MemberRole assignment = mock(MemberRole.class);
    when(assignment.memberUsername()).thenReturn(username);
    when(assignment.roleId()).thenReturn(roleId);
    return assignment;
  }

  private RolePermission permission(Long roleId, Permission permission) {
    RolePermission row = mock(RolePermission.class);
    when(row.roleId()).thenReturn(roleId);
    when(row.permission()).thenReturn(permission);
    return row;
  }

  private ChannelRolePermission override(Long roleId, Permission permission, boolean active) {
    ChannelRolePermission row = mock(ChannelRolePermission.class);
    when(row.roleId()).thenReturn(roleId);
    when(row.permission()).thenReturn(permission);
    when(row.isActive()).thenReturn(active);
    return row;
  }
}
