package com.discordia.server.adapter.out.persistence.role;

import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.domain.model.Role;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class RoleRepositoryAdapter implements RoleRepositoryPort {

  private final RoleRepository repository;
  private final RoleMapper mapper;

  public RoleRepositoryAdapter(RoleRepository repository, RoleMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public Role save(Role role) {
    RoleEntity saved = repository.save(mapper.toEntity(role));
    return mapper.toDomain(saved);
  }

  @Override
  public Optional<Role> findById(Long roleId) {
    return repository.findByRoleIdAndDeletedAtIsNull(roleId).map(mapper::toDomain);
  }

  @Override
  public List<Role> findByServerId(UUID serverId) {
    return repository.findByServerIdAndDeletedAtIsNullOrderByPositionAsc(serverId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public boolean existsByServerIdAndNameIgnoreCase(UUID serverId, String name) {
    return repository.existsByServerIdAndNameIgnoreCaseAndDeletedAtIsNull(serverId, name);
  }

  @Override
  public int findMaxPositionByServerId(UUID serverId) {
    return repository.findMaxPositionByServerId(serverId);
  }

  @Override
  public void softDeleteAssignmentsByRoleId(Long roleId, String updatedBy) {
    repository.softDeleteAssignmentsByRoleId(roleId, updatedBy, Instant.now());
  }
}
