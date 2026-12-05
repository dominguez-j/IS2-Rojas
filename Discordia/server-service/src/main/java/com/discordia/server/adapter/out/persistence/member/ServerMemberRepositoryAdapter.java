package com.discordia.server.adapter.out.persistence.member;

import com.discordia.server.adapter.out.persistence.role.MemberRoleRepository;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.domain.model.ServerMember;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ServerMemberRepositoryAdapter implements ServerMemberRepositoryPort {

  private final ServerMemberRepository repository;
  private final ServerMemberMapper mapper;
  private final MemberRoleRepository memberRoleRepository;

  public ServerMemberRepositoryAdapter(
      ServerMemberRepository repository,
      ServerMemberMapper mapper,
      MemberRoleRepository memberRoleRepository) {
    this.repository = repository;
    this.mapper = mapper;
    this.memberRoleRepository = memberRoleRepository;
  }

  @Override
  public ServerMember save(ServerMember member) {
    ServerMemberEntity entity = mapper.toEntity(member);
    return mapper.toDomain(repository.save(entity));
  }

  @Override
  public List<ServerMember> findByServerId(UUID serverId) {
    return repository.findByIdServerId(serverId).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<String> findUsernamesAfter(UUID serverId, String cursor, int limit) {
    return repository.findUsernamesAfter(
        serverId, cursor, org.springframework.data.domain.PageRequest.of(0, limit));
  }

  @Override
  public List<ServerMember> findByUsername(String username) {
    return repository.findByIdUsername(username).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<UUID> findActiveServerIdsByUsername(String username) {
    return repository.findActiveServerIdsByUsername(username);
  }

  @Override
  public boolean existsByServerIdAndUsername(UUID serverId, String username) {
    return repository.existsById(new ServerMemberId(serverId, username));
  }

  @Override
  public void delete(UUID serverId, String username) {
    // members_roles tiene FK a server_members: las asignaciones del miembro se borran primero,
    // o la membresía no podría eliminarse y quedarían filas apuntando a un miembro inexistente.
    memberRoleRepository.deleteAllByServerIdAndMemberUsername(serverId, username);
    repository.deleteById(new ServerMemberId(serverId, username));
  }

  @Override
  public Optional<ServerMember> findByServerIdAndUsername(UUID serverId, String username) {
    return repository.findById(new ServerMemberId(serverId, username)).map(mapper::toDomain);
  }
}
