package com.discordia.user.adapter.in.web.mapper;

import com.discordia.user.adapter.in.web.dto.CreateUserRequest;
import com.discordia.user.adapter.in.web.dto.PublicUserResponse;
import com.discordia.user.adapter.in.web.dto.UserResponse;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Username;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;

/**
 * Traduce entre el modelo de dominio y los DTO de la API. Vive en el adaptador web porque conoce
 * los contratos HTTP; el mapper de persistencia no debe depender de ellos.
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface UserResponseMapper {

  @Mapping(target = "createdAt", expression = "java(java.time.Instant.now())")
  @Mapping(target = "accountStatus", constant = "ACTIVE")
  @Mapping(target = "platformRole", constant = "USER")
  @Mapping(target = "updatedAt", ignore = true)
  @Mapping(target = "updatedBy", ignore = true)
  @Mapping(target = "deletedAt", ignore = true)
  @Mapping(target = "deletedBy", ignore = true)
  User toDomain(CreateUserRequest request);

  UserResponse toResponse(User domain);

  PublicUserResponse toPublicResponse(User domain);

  default Username toUsername(String value) {
    return value == null ? null : new Username(value);
  }

  default String toString(Username username) {
    return username == null ? null : username.value();
  }
}
