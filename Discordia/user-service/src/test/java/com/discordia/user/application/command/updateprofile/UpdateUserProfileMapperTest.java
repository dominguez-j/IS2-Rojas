package com.discordia.user.application.command.updateprofile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.discordia.user.domain.exception.EmptyProfileUpdateException;
import com.discordia.user.domain.model.valueObject.UserProfileState;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class UpdateUserProfileMapperTest {
  private final UpdateUserProfileMapper mapper = Mappers.getMapper(UpdateUserProfileMapper.class);

  @Test
  void shouldMapAndSanitizeOnlyProvidedFields() {
    UpdateUserProfileCommand command =
        UpdateUserProfileCommand.builder()
            .alias(" New Alias ")
            .description(null)
            .state(UserProfileState.IDLE)
            .build();

    var changes = mapper.toChanges(command);

    assertEquals("New Alias", changes.alias().value());
    assertNull(changes.description());
    assertEquals(UserProfileState.IDLE, changes.state());
  }

  @Test
  void shouldRejectEmptyChanges() {
    UpdateUserProfileCommand command = UpdateUserProfileCommand.builder().build();
    assertThrows(EmptyProfileUpdateException.class, () -> mapper.toChanges(command));
  }
}
