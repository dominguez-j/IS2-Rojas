package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EffectivePermissionsTest {

  @Test
  void shouldGrantTheRequestedPermissionWhenItIsAssigned() {
    EffectivePermissions permissions = EffectivePermissions.of(Set.of(Permission.KICK_MEMBERS));

    assertThat(permissions.grants(Permission.KICK_MEMBERS)).isTrue();
    assertThat(permissions.grants(Permission.BAN_MEMBERS)).isFalse();
  }

  @Test
  void shouldGrantEveryPermissionToAdministrators() {
    EffectivePermissions permissions =
        EffectivePermissions.of(Set.of(Permission.VIEW_CHANNELS, Permission.ADMINISTRATOR));

    assertThat(permissions.grants(Permission.KICK_MEMBERS)).isTrue();
    assertThat(permissions.grants(Permission.BAN_MEMBERS)).isTrue();
    assertThat(permissions.grants(Permission.MANAGE_ROLES)).isTrue();
  }

  @Test
  void shouldGrantNothingWhenTheMemberHasNoRoles() {
    EffectivePermissions permissions = EffectivePermissions.none();

    assertThat(permissions.granted()).isEmpty();
    assertThat(permissions.grants(Permission.KICK_MEMBERS)).isFalse();
    assertThat(permissions.grants(Permission.ADMINISTRATOR)).isFalse();
  }

  @Test
  void shouldTreatMissingPermissionsAsEmpty() {
    assertThat(EffectivePermissions.of(null).granted()).isEmpty();
    assertThat(new EffectivePermissions(null).granted()).isEmpty();
  }

  @Test
  void shouldExposeAnImmutableCatalogOrderedSet() {
    EffectivePermissions permissions =
        new EffectivePermissions(EnumSet.of(Permission.BAN_MEMBERS, Permission.VIEW_CHANNELS));

    assertThat(permissions.granted())
        .containsExactly(Permission.VIEW_CHANNELS, Permission.BAN_MEMBERS);
    assertThatThrownBy(() -> permissions.granted().add(Permission.KICK_MEMBERS))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void shouldRevokeASinglePermissionWithoutTouchingTheRest() {
    EffectivePermissions permissions =
        EffectivePermissions.of(Set.of(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES));

    EffectivePermissions muted = permissions.without(Permission.SEND_MESSAGES);

    assertThat(muted.grants(Permission.VIEW_CHANNELS)).isTrue();
    assertThat(muted.grants(Permission.SEND_MESSAGES)).isFalse();
  }

  @Test
  void shouldRevokeASetOfPermissionsWithoutTouchingTheRest() {
    EffectivePermissions permissions =
        EffectivePermissions.of(
            Set.of(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES, Permission.MANAGE_MESSAGES));

    EffectivePermissions muted = permissions.withoutAll(ServerMute.REVOKED_PERMISSIONS);

    assertThat(muted.granted())
        .containsExactly(Permission.VIEW_CHANNELS, Permission.MANAGE_MESSAGES);
    assertThat(permissions.withoutAll(Set.of(Permission.BAN_MEMBERS))).isSameAs(permissions);
  }

  @Test
  void shouldRevokeMessagingReactionsAndVoiceWhileMuted() {
    EffectivePermissions permissions =
        EffectivePermissions.of(
            Set.of(
                Permission.VIEW_CHANNELS,
                Permission.SEND_MESSAGES,
                Permission.ADD_REACTIONS,
                Permission.CONNECT));

    assertThat(permissions.withoutAll(ServerMute.REVOKED_PERMISSIONS).granted())
        .containsExactly(Permission.VIEW_CHANNELS);
  }

  @Test
  void shouldKeepTheSetUnchangedWhenThePermissionIsNotPresent() {
    EffectivePermissions permissions = EffectivePermissions.of(Set.of(Permission.VIEW_CHANNELS));

    assertThat(permissions.without(Permission.SEND_MESSAGES)).isSameAs(permissions);
  }
}
