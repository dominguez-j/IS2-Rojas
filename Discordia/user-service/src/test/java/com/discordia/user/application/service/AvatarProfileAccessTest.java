package com.discordia.user.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.port.out.*;
import com.discordia.user.domain.exception.*;
import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AvatarProfileAccessTest {
  @Test
  void authenticatesReadersAndHidesInactiveAccountsOrMissingProfiles() {
    var users = mock(UserRepositoryPort.class);
    var profiles = mock(UserProfileRepositoryPort.class);
    var access = new AvatarProfileAccessImpl(users, profiles);
    var owner = new Username("testuser");
    assertThatThrownBy(() -> access.requireReadable(owner, null))
        .isInstanceOf(UserAccessDeniedException.class);
    verifyNoInteractions(users, profiles);
    assertThatThrownBy(() -> access.requireReadable(owner, owner))
        .isInstanceOf(ProfileNotFoundException.class);
    var user = mock(User.class);
    when(users.findByUsername(owner)).thenReturn(Optional.of(user));
    when(user.deletedAt()).thenReturn(Instant.now());
    assertThatThrownBy(() -> access.requireReadable(owner, owner))
        .isInstanceOf(ProfileNotFoundException.class);
    when(user.deletedAt()).thenReturn(null);
    assertThatThrownBy(() -> access.requireReadable(owner, owner))
        .isInstanceOf(ProfileNotFoundException.class);
    when(profiles.findProfileWithoutLogicalDeletionByOwnerUsername(owner))
        .thenReturn(Optional.of(mock(UserProfile.class)));
    access.requireReadable(owner, new Username("otheruser"));
    access.requireOwner(owner, owner);
  }
}
