package com.discordia.server.adapter.out.persistence.role;

import com.discordia.server.domain.model.MemberRole;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Traduce entre el modelo de dominio y la entidad JPA de asignaciones de roles. */
@Mapper(componentModel = "spring")
public interface MemberRoleMapper {

  @Mapping(target = "id.serverId", source = "serverId")
  @Mapping(target = "id.memberUsername", source = "memberUsername")
  @Mapping(target = "id.roleId", source = "roleId")
  MemberRoleEntity toEntity(MemberRole domain);

  @Mapping(target = "serverId", source = "id.serverId")
  @Mapping(target = "memberUsername", source = "id.memberUsername")
  @Mapping(target = "roleId", source = "id.roleId")
  MemberRole toDomain(MemberRoleEntity entity);
}
