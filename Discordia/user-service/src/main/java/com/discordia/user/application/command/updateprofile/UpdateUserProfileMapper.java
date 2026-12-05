package com.discordia.user.application.command.updateprofile;

import com.discordia.user.domain.model.valueObject.Alias;
import com.discordia.user.domain.model.valueObject.Description;
import com.discordia.user.domain.model.valueObject.UserProfileChanges;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface UpdateUserProfileMapper {
  /**
   * Escrito a mano: {@link UserProfileChanges} tiene dos constructores y MapStruct elegía el que no
   * recibe {@code stateSource}.
   */
  default UserProfileChanges toChanges(UpdateUserProfileCommand command) {
    return new UserProfileChanges(
        toAlias(command.alias()),
        toDescription(command.description()),
        command.state(),
        command.statusText(),
        command.stateSource());
  }

  default Alias toAlias(String value) {
    return value == null ? null : new Alias(value);
  }

  default Description toDescription(String value) {
    return value == null ? null : new Description(value);
  }
}
