package com.discordia.server.application.service;

import com.discordia.server.application.command.channel.AssignChannelToCategoryCommand;
import com.discordia.server.application.command.channel.CreateChannelCommand;
import com.discordia.server.application.command.channel.DeleteChannelCommand;
import com.discordia.server.application.command.channel.GetChannelsByServerCommand;
import com.discordia.server.application.command.channel.UpdateChannelCommand;
import com.discordia.server.application.port.in.channel.AssignChannelToCategoryUseCase;
import com.discordia.server.application.port.in.channel.CreateChannelUseCase;
import com.discordia.server.application.port.in.channel.DeleteChannelUseCase;
import com.discordia.server.application.port.in.channel.GetChannelsByServerUseCase;
import com.discordia.server.application.port.in.channel.UpdateChannelUseCase;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChannelApplicationService {

  private final CreateChannelUseCase createChannelUseCase;
  private final UpdateChannelUseCase updateChannelUseCase;
  private final DeleteChannelUseCase deleteChannelUseCase;
  private final GetChannelsByServerUseCase getChannelsByServerUseCase;
  private final AssignChannelToCategoryUseCase assignChannelToCategoryUseCase;

  public ChannelApplicationService(
      CreateChannelUseCase createChannelUseCase,
      UpdateChannelUseCase updateChannelUseCase,
      DeleteChannelUseCase deleteChannelUseCase,
      GetChannelsByServerUseCase getChannelsByServerUseCase,
      AssignChannelToCategoryUseCase assignChannelToCategoryUseCase) {
    this.createChannelUseCase = createChannelUseCase;
    this.updateChannelUseCase = updateChannelUseCase;
    this.deleteChannelUseCase = deleteChannelUseCase;
    this.getChannelsByServerUseCase = getChannelsByServerUseCase;
    this.assignChannelToCategoryUseCase = assignChannelToCategoryUseCase;
  }

  @Transactional
  public Channel createChannel(
      UUID serverId, UUID categoryId, String name, ChannelType type, String requesterUsername) {
    CreateChannelCommand command = new CreateChannelCommand(serverId, categoryId, name, type);
    return createChannelUseCase.execute(command, requesterUsername);
  }

  @Transactional
  public Channel updateChannel(
      UUID channelId, String name, String topic, Integer position, String requesterUsername) {
    UpdateChannelCommand command = new UpdateChannelCommand(channelId, name, topic, position);
    return updateChannelUseCase.execute(command, requesterUsername);
  }

  @Transactional
  public Channel assignChannelToCategory(
      UUID channelId, UUID categoryId, Integer position, String requesterUsername) {
    return assignChannelToCategoryUseCase.execute(
        new AssignChannelToCategoryCommand(channelId, categoryId, position), requesterUsername);
  }

  @Transactional
  public void deleteChannel(UUID channelId, String requesterUsername) {
    deleteChannelUseCase.execute(new DeleteChannelCommand(channelId, requesterUsername));
  }

  @Transactional(readOnly = true)
  public List<Channel> getChannelsByServer(UUID serverId, String requesterUsername) {
    return getChannelsByServerUseCase.execute(
        new GetChannelsByServerCommand(serverId, requesterUsername));
  }
}
