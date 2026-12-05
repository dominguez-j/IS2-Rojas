package com.discordia.server.application.usecase.channel;

import com.discordia.server.application.command.channel.GetChannelAuthorizationCommand;
import com.discordia.server.application.command.channel.ListChannelMentionTargetsCommand;
import com.discordia.server.application.port.in.channel.GetChannelAuthorizationUseCase;
import com.discordia.server.application.port.in.channel.ListChannelMentionTargetsUseCase;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.channel.ChannelAuthorization;
import com.discordia.server.application.result.channel.ChannelMentionTargets;
import com.discordia.server.application.result.channel.MentionTarget;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMember;
import com.discordia.server.domain.model.Username;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Directorio de menciones de un canal para Messaging: miembros visibles, roles mencionables y si el
 * autor puede usar {@code @everyone}.
 *
 * <p>La visibilidad se calcula con el mismo resolver que la autorización del canal, así una mención
 * solo puede alcanzar a quien efectivamente puede ver el canal. Los roles con espacios se devuelven
 * con su nombre completo para que Messaging los resuelva por coincidencia más larga.
 */
@Service
public class ListChannelMentionTargetsService implements ListChannelMentionTargetsUseCase {

  private final ChannelRepositoryPort channels;
  private final ServerRepositoryPort servers;
  private final ServerMemberRepositoryPort members;
  private final RoleRepositoryPort roles;
  private final MemberRoleRepositoryPort memberRoles;
  private final ServerPermissionVerifier permissionVerifier;
  private final ChannelPermissionResolver channelPermissions;
  private final GetChannelAuthorizationUseCase channelAuthorization;

  public ListChannelMentionTargetsService(
      ChannelRepositoryPort channels,
      ServerRepositoryPort servers,
      ServerMemberRepositoryPort members,
      RoleRepositoryPort roles,
      MemberRoleRepositoryPort memberRoles,
      ServerPermissionVerifier permissionVerifier,
      ChannelPermissionResolver channelPermissions,
      GetChannelAuthorizationUseCase channelAuthorization) {
    this.channels = channels;
    this.servers = servers;
    this.members = members;
    this.roles = roles;
    this.memberRoles = memberRoles;
    this.permissionVerifier = permissionVerifier;
    this.channelPermissions = channelPermissions;
    this.channelAuthorization = channelAuthorization;
  }

  @Override
  public ChannelMentionTargets execute(ListChannelMentionTargetsCommand command) {
    String actor = new Username(command.username()).value();

    Channel channel =
        channels
            .findById(command.channelId())
            .orElseThrow(
                () ->
                    new ChannelNotFoundException(
                        "Channel not found with id " + command.channelId()));

    ChannelAuthorization authorization =
        channelAuthorization.execute(
            new GetChannelAuthorizationCommand(channel.channelId(), actor));
    if (!grants(authorization.permissions(), Permission.VIEW_CHANNELS)) {
      throw new ServerAccessDeniedException(
          "User " + actor + " cannot view channel " + channel.channelId());
    }

    boolean canMentionEveryone = grants(authorization.permissions(), Permission.MENTION_EVERYONE);

    Server server =
        servers
            .findById(channel.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + channel.serverId()));

    LinkedHashSet<String> candidates = new LinkedHashSet<>();
    members.findByServerId(server.serverId()).stream()
        .map(ServerMember::username)
        .forEach(candidates::add);
    // El propietario siempre puede ver el canal, aunque una membresía inconsistente lo omita.
    candidates.add(server.ownerUsername());

    Map<String, EffectivePermissions> serverPermissions =
        permissionVerifier.permissionsOfMembers(server, candidates);
    Map<String, EffectivePermissions> channelPermissionsByMember =
        channelPermissions.resolveForMembers(channel, serverPermissions);

    List<String> visibleMembers =
        candidates.stream()
            .filter(
                username ->
                    channelPermissionsByMember
                        .getOrDefault(username, EffectivePermissions.none())
                        .grants(Permission.VIEW_CHANNELS))
            .sorted()
            .toList();

    Map<Long, Role> rolesById =
        roles.findByServerId(server.serverId()).stream()
            .collect(Collectors.toMap(Role::roleId, Function.identity()));
    Map<String, List<Long>> roleIdsByMember =
        memberRoles.findByServerIdAndDeletedAtIsNull(server.serverId()).stream()
            .collect(
                Collectors.groupingBy(
                    MemberRole::memberUsername,
                    Collectors.mapping(MemberRole::roleId, Collectors.toList())));

    List<MentionTarget> targets =
        visibleMembers.stream()
            .map(
                username ->
                    new MentionTarget(username, roleNamesOf(username, roleIdsByMember, rolesById)))
            .toList();

    Set<Long> visibleRoleIds =
        visibleMembers.stream()
            .flatMap(username -> roleIdsByMember.getOrDefault(username, List.of()).stream())
            .filter(rolesById::containsKey)
            .collect(Collectors.toSet());

    List<String> mentionableRoles =
        visibleRoleIds.stream()
            .map(rolesById::get)
            .filter(Objects::nonNull)
            .filter(role -> !role.isEveryoneRole())
            .map(Role::name)
            .distinct()
            .sorted(String.CASE_INSENSITIVE_ORDER)
            .toList();

    return new ChannelMentionTargets(
        channel.channelId(), server.serverId(), canMentionEveryone, mentionableRoles, targets);
  }

  private boolean grants(Set<Permission> permissions, Permission required) {
    return permissions.contains(Permission.ADMINISTRATOR) || permissions.contains(required);
  }

  private List<String> roleNamesOf(
      String username, Map<String, List<Long>> roleIdsByMember, Map<Long, Role> rolesById) {
    return roleIdsByMember.getOrDefault(username, List.of()).stream()
        .map(rolesById::get)
        .filter(Objects::nonNull)
        .filter(role -> !role.isEveryoneRole())
        .map(Role::name)
        .distinct()
        .sorted(String.CASE_INSENSITIVE_ORDER)
        .toList();
  }
}
