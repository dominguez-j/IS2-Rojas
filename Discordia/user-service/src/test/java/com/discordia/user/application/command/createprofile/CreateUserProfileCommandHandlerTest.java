package com.discordia.user.application.command.createprofile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CreateUserProfileCommandHandlerTest {
  @Test
  void shouldSanitizeAndCreateDefaultProfile() {
    UserProfileRepositoryPort repository = mock(UserProfileRepositoryPort.class);
    when(repository.findProfileWithoutLogicalDeletionByOwnerUsername(new Username("testuser")))
        .thenReturn(Optional.empty());
    when(repository.saveProfile(any())).thenAnswer(invocation -> invocation.getArgument(0));
    CreateUserProfileCommandHandler handler = new CreateUserProfileCommandHandlerImpl(repository);

    UserProfile profile =
        handler.handle(
            CreateUserProfileCommand.builder()
                .username(" TestUser ")
                .createdAt(Instant.parse("2026-09-29T12:00:00Z"))
                .build());

    assertEquals("testuser", profile.username().value());
    assertEquals("testuser", profile.alias().value());
    assertEquals("", profile.description().value());
    verify(repository).saveProfile(profile);
  }
}
