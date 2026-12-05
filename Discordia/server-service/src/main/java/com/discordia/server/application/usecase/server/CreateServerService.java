package com.discordia.server.application.usecase.server;

import com.discordia.server.application.command.server.CreateServerCommand;
import com.discordia.server.application.port.in.server.CreateServerUseCase;
import com.discordia.server.application.port.out.BlockedWordRepositoryPort;
import com.discordia.server.application.port.out.BlockedWordSeedPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.PushPermissionChanges;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerBlockedWord;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
public class CreateServerService implements CreateServerUseCase {

  private final ServerRepositoryPort serverRepositoryPort;
  private final ObjectProvider<PushPermissionChanges> pushPermissionChanges;
  private final ChannelRepositoryPort channelRepositoryPort;
  private final ServerMemberRepositoryPort serverMemberRepositoryPort;
  private final RoleRepositoryPort roleRepositoryPort;
  private final MemberRoleRepositoryPort memberRoleRepositoryPort;
  private final RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private final BlockedWordRepositoryPort blockedWordRepositoryPort;
  private final BlockedWordSeedPort blockedWordSeedPort;

  public CreateServerService(
      ServerRepositoryPort serverRepositoryPort,
      ChannelRepositoryPort channelRepositoryPort,
      ServerMemberRepositoryPort serverMemberRepositoryPort,
      RoleRepositoryPort roleRepositoryPort,
      MemberRoleRepositoryPort memberRoleRepositoryPort,
      RolePermissionRepositoryPort rolePermissionRepositoryPort,
      BlockedWordRepositoryPort blockedWordRepositoryPort,
      BlockedWordSeedPort blockedWordSeedPort,
      ObjectProvider<PushPermissionChanges> pushPermissionChanges) {
    this.serverRepositoryPort = serverRepositoryPort;
    this.channelRepositoryPort = channelRepositoryPort;
    this.serverMemberRepositoryPort = serverMemberRepositoryPort;
    this.roleRepositoryPort = roleRepositoryPort;
    this.memberRoleRepositoryPort = memberRoleRepositoryPort;
    this.rolePermissionRepositoryPort = rolePermissionRepositoryPort;
    this.blockedWordRepositoryPort = blockedWordRepositoryPort;
    this.blockedWordSeedPort = blockedWordSeedPort;
    this.pushPermissionChanges = pushPermissionChanges;
  }

  @Override
  public Server execute(CreateServerCommand command) {
    Server newServer =
        Server.create(command.name(), command.description(), command.ownerUsername());
    Server savedServer = serverRepositoryPort.save(newServer);
    Role everyoneRole = createEveryoneRole(savedServer.serverId(), command.ownerUsername());
    // @everyone arranca con el set mínimo fijo: ver y enviar mensajes.
    for (Permission permission : Role.EVERYONE_DEFAULT_PERMISSIONS) {
      rolePermissionRepositoryPort.save(
          RolePermission.grant(everyoneRole.roleId(), permission, command.ownerUsername()));
    }
    // Setear el @everyone como rol por defecto
    Server serverWithDefaultRole =
        new Server(
            savedServer.serverId(),
            savedServer.name(),
            savedServer.description(),
            savedServer.ownerUsername(),
            everyoneRole.roleId(),
            savedServer.createdAt(),
            savedServer.createdBy(),
            savedServer.updatedAt(),
            savedServer.updatedBy(),
            savedServer.deletedAt(),
            savedServer.deletedBy());
    serverRepositoryPort.save(serverWithDefaultRole);
    createInitialMembership(serverWithDefaultRole, command.ownerUsername(), everyoneRole);
    createDefaultChannels(savedServer.serverId(), command.ownerUsername());
    createDefaultBlockedWords(savedServer.serverId());
    pushPermissionChanges.ifAvailable(
        changes ->
            changes.record(
                UUID.randomUUID(),
                savedServer.serverId(),
                List.of(),
                List.of(command.ownerUsername()),
                "server_created",
                serverWithDefaultRole.createdAt()));
    return serverWithDefaultRole;
  }

  private void createDefaultBlockedWords(UUID serverId) {
    List<ServerBlockedWord> words =
        LibraryBlockedWords.WORDS.stream()
            .map(word -> ServerBlockedWord.of(serverId, word))
            .toList();
    blockedWordRepositoryPort.replace(serverId, words);
    blockedWordSeedPort.markApplied(serverId);
  }

  private Role createEveryoneRole(UUID serverId, String actorUsername) {
    Role everyoneRole =
        Role.create(serverId, Role.EVERYONE_NAME, "#99AAB5", Role.EVERYONE_POSITION, actorUsername);
    return roleRepositoryPort.save(everyoneRole);
  }

  private void createInitialMembership(Server server, String ownerUsername, Role everyoneRole) {
    ServerMember membership =
        new ServerMember(server.serverId(), ownerUsername, server.createdAt());
    serverMemberRepositoryPort.save(membership);
    MemberRole everyoneAssignment =
        MemberRole.assign(server.serverId(), ownerUsername, everyoneRole.roleId(), ownerUsername);
    memberRoleRepositoryPort.save(everyoneAssignment);
  }

  private void createDefaultChannels(UUID serverId, String ownerUsername) {
    Instant now = Instant.now();
    Channel textChannel =
        new Channel(
            null,
            serverId,
            null,
            0,
            "general",
            null,
            ChannelType.TEXT,
            now,
            ownerUsername,
            now,
            ownerUsername,
            null,
            null);
    Channel voiceChannel =
        new Channel(
            null,
            serverId,
            null,
            1,
            "General",
            null,
            ChannelType.VOICE,
            now,
            ownerUsername,
            now,
            ownerUsername,
            null,
            null);
    channelRepositoryPort.save(textChannel);
    channelRepositoryPort.save(voiceChannel);
  }
}
