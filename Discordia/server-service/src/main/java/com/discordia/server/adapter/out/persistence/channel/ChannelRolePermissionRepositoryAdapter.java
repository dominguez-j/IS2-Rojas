package com.discordia.server.adapter.out.persistence.channel;

import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.domain.model.ChannelRolePermission;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ChannelRolePermissionRepositoryAdapter implements ChannelRolePermissionRepositoryPort {

  private final ChannelRolePermissionRepository repository;
  private final ChannelRolePermissionMapper mapper;

  public ChannelRolePermissionRepositoryAdapter(
      ChannelRolePermissionRepository repository, ChannelRolePermissionMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public ChannelRolePermission save(ChannelRolePermission permission) {
    return mapper.toDomain(repository.save(mapper.toEntity(permission)));
  }

  @Override
  public List<ChannelRolePermission> findByChannelIdAndRoleIdIn(
      UUID channelId, Collection<Long> roleIds) {
    if (roleIds.isEmpty()) {
      return List.of();
    }
    return repository.findByIdChannelIdAndIdRoleIdInAndDeletedAtIsNull(channelId, roleIds).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<ChannelRolePermission> findAnyByChannelIdAndRoleId(UUID channelId, Long roleId) {
    return repository.findByIdChannelIdAndIdRoleId(channelId, roleId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<ChannelRolePermission> findAnyByChannelId(UUID channelId) {
    return repository.findByIdChannelId(channelId).stream().map(mapper::toDomain).toList();
  }
}
