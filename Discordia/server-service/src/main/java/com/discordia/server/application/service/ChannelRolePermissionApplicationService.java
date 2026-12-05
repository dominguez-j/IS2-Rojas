package com.discordia.server.application.service;

import com.discordia.server.application.command.channel.OverrideChannelRolePermissionsCommand;
import com.discordia.server.application.port.in.channel.OverrideChannelRolePermissionsUseCase;
import com.discordia.server.application.result.channel.ChannelRolePermissionsOverride;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Frontera transaccional de los casos de uso de sobrescritura de permisos de roles en canales. */
@Service
public class ChannelRolePermissionApplicationService {

  private final OverrideChannelRolePermissionsUseCase overrideChannelRolePermissionsUseCase;

  public ChannelRolePermissionApplicationService(
      OverrideChannelRolePermissionsUseCase overrideChannelRolePermissionsUseCase) {
    this.overrideChannelRolePermissionsUseCase = overrideChannelRolePermissionsUseCase;
  }

  @Transactional
  public ChannelRolePermissionsOverride overrideChannelRolePermissions(
      OverrideChannelRolePermissionsCommand command, String requesterUsername) {
    return overrideChannelRolePermissionsUseCase.execute(command, requesterUsername);
  }
}
