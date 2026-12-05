package com.discordia.server.adapter.out.persistence.role;

import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.domain.model.RolePermission;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class RolePermissionRepositoryAdapter implements RolePermissionRepositoryPort {

  private final PermissionRoleRepository repository;
  private final RolePermissionMapper mapper;

  public RolePermissionRepositoryAdapter(
      PermissionRoleRepository repository, RolePermissionMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public RolePermission save(RolePermission permission) {
    return mapper.toDomain(repository.save(mapper.toEntity(permission)));
  }

  @Override
  public List<RolePermission> findByRoleIdIn(Collection<Long> roleIds) {
    if (roleIds.isEmpty()) {
      return List.of();
    }
    return repository.findByIdRoleIdInAndDeletedAtIsNull(roleIds).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<RolePermission> findAnyByRoleId(Long roleId) {
    return repository.findByIdRoleId(roleId).stream().map(mapper::toDomain).toList();
  }
}
