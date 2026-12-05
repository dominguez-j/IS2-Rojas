package com.discordia.user.adapter.in.web.mapper;

import com.discordia.user.adapter.in.web.dto.AdminUserPageResponse;
import com.discordia.user.adapter.in.web.dto.AdminUserResponse;
import com.discordia.user.application.result.AdminUserPage;
import com.discordia.user.domain.model.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;

/** Traduce los resultados de administración de cuentas a los DTO de la API. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface AdminUserResponseMapper {

  @Mapping(target = "username", expression = "java(domain.username().value())")
  @Mapping(target = "status", expression = "java(domain.accountStatus().name())")
  @Mapping(target = "role", expression = "java(domain.platformRole().name())")
  AdminUserResponse toResponse(User domain);

  AdminUserPageResponse toPageResponse(AdminUserPage page);
}
