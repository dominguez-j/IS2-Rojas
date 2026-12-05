package com.discordia.user.application.query.getprofile;

import com.discordia.user.application.result.UserProfileDetails;
import com.discordia.user.domain.model.UserProfile;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface GetUserProfileMapper {
  @Mapping(target = "profileId", expression = "java(profile.profileId())")
  @Mapping(target = "username", expression = "java(profile.username().value())")
  @Mapping(target = "alias", expression = "java(profile.alias().value())")
  @Mapping(target = "description", expression = "java(profile.description().value())")
  @Mapping(target = "state", expression = "java(profile.state())")
  @Mapping(target = "statusText", expression = "java(profile.statusText())")
  @Mapping(target = "createdAt", expression = "java(profile.metadata().createdAt().value())")
  @Mapping(target = "updatedAt", expression = "java(profile.metadata().updatedAt())")
  @Mapping(target = "deletedAt", expression = "java(profile.metadata().deletedAt())")
  @Mapping(target = "email", source = "email")
  // El origen del estado, como el email, solo lo ve el propietario: el email llega no nulo solo
  // cuando quien consulta es el dueño del perfil.
  @Mapping(
      target = "stateSource",
      expression = "java(email != null ? profile.stateSource() : null)")
  UserProfileDetails toDetails(UserProfile profile, String email);
}
