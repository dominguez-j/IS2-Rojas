package com.discordia.user.adapter.out.persistence;

import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Username;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;

/**
 * Traduce entre la entidad JPA y el modelo de dominio. Los DTO HTTP son responsabilidad del
 * adaptador web, por eso este mapper no los importa.
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface UserMapper {

  User toDomain(UserEntity entity);

  UserEntity toEntity(User domain);

  default Username toUsername(String value) {
    return value == null ? null : new Username(value);
  }

  default String toString(Username username) {
    return username == null ? null : username.value();
  }
}
