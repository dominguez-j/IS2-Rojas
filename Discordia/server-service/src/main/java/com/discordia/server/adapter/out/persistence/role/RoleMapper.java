package com.discordia.server.adapter.out.persistence.role;

import com.discordia.server.domain.model.Role;
import org.mapstruct.Mapper;

/** Traduce entre el modelo de dominio y la entidad JPA de roles. */
@Mapper(componentModel = "spring")
public interface RoleMapper {
  RoleEntity toEntity(Role domain);

  Role toDomain(RoleEntity entity);
}
