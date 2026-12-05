package com.discordia.server.adapter.out.persistence.role;

import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.domain.model.MemberRole;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class MemberRoleRepositoryAdapter implements MemberRoleRepositoryPort {

  private final MemberRoleRepository repository;
  private final MemberRoleMapper mapper;

  public MemberRoleRepositoryAdapter(MemberRoleRepository repository, MemberRoleMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public MemberRole save(MemberRole memberRole) {
    MemberRoleEntity entity = mapper.toEntity(memberRole);
    return mapper.toDomain(repository.save(entity));
  }

  @Override
  public Optional<MemberRole> findByServerIdAndUsernameAndRoleId(
      UUID serverId, String username, Long roleId) {
    return repository
        .findByIdServerIdAndIdMemberUsernameAndIdRoleIdAndDeletedAtIsNull(
            serverId, username, roleId)
        .map(mapper::toDomain);
  }

  @Override
  public Optional<MemberRole> findAnyByServerIdAndUsernameAndRoleId(
      UUID serverId, String username, Long roleId) {
    return repository
        .findByIdServerIdAndIdMemberUsernameAndIdRoleId(serverId, username, roleId)
        .map(mapper::toDomain);
  }

  @Override
  public List<MemberRole> findByServerIdAndRoleId(UUID serverId, Long roleId) {
    return repository
        .findByIdServerIdAndIdRoleIdAndDeletedAtIsNullOrderByIdMemberUsernameAsc(serverId, roleId)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<MemberRole> findByServerIdAndMemberUsernameAndDeletedAtIsNull(
      UUID serverId, String memberUsername) {
    return repository
        .findByIdServerIdAndIdMemberUsernameAndDeletedAtIsNull(serverId, memberUsername)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<MemberRole> findByServerIdAndDeletedAtIsNull(UUID serverId) {
    return repository.findByIdServerIdAndDeletedAtIsNull(serverId).stream()
        .map(mapper::toDomain)
        .toList();
  }
}
