package com.discordia.server.application.service;

import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Username;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Normaliza las posiciones de los canales de un scope (categoría o sección general) a 0..n-1,
 * preservando el orden actual. Se usa al desasignar o eliminar una categoría.
 *
 * <p>También traduce la posición que pide el cliente, que se expresa como rango entre los canales
 * que su usuario ve, al slot de inserción de la lista completa (ver {@link
 * #insertionIndexForVisibleRank}).
 */
@Service
public class ChannelOrderingService {

  private final ChannelRepositoryPort channelRepositoryPort;
  private final ChannelPermissionResolver channelPermissions;

  public ChannelOrderingService(
      ChannelRepositoryPort channelRepositoryPort, ChannelPermissionResolver channelPermissions) {
    this.channelRepositoryPort = channelRepositoryPort;
    this.channelPermissions = channelPermissions;
  }

  /**
   * Convierte la posición pedida por el cliente al slot de inserción dentro de {@code siblings}, la
   * lista completa del scope ordenada por posición. El cliente solo ve los canales visibles para su
   * usuario, así que su rango 0 puede no ser el slot global 0 si el primer canal está oculto; el
   * rango pedido se ancla al canal visible que ocupa ese lugar y el hueco queda justo antes de él.
   * Un rango igual o mayor que la cantidad de visibles (o nulo) agrega al final de la lista
   * completa. Quien ve todos los canales (propietario o {@code administrator}) obtiene el mismo
   * slot que su rango pedido.
   */
  public int insertionIndexForVisibleRank(
      EffectivePermissions serverPermissions,
      String username,
      List<Channel> siblings,
      Integer requestedRank) {
    if (requestedRank == null) {
      return siblings.size();
    }

    List<Channel> visible =
        siblings.stream()
            .filter(
                channel ->
                    channelPermissions
                        .resolve(channel, serverPermissions, username)
                        .grants(Permission.VIEW_CHANNELS))
            .toList();

    int rank = Math.max(0, requestedRank);
    if (rank >= visible.size()) {
      return siblings.size();
    }

    return Math.max(0, siblings.indexOf(visible.get(rank)));
  }

  public void reindex(UUID serverId, UUID categoryId, String actorUsername) {
    String actor = new Username(actorUsername).value();
    List<Channel> siblings =
        categoryId == null
            ? channelRepositoryPort.findByServerIdAndCategoryIdIsNull(serverId)
            : channelRepositoryPort.findByServerIdAndCategoryId(serverId, categoryId);

    for (int i = 0; i < siblings.size(); i++) {
      Channel channel = siblings.get(i);
      if (channel.position() != i) {
        channelRepositoryPort.save(withPosition(channel, i, actor));
      }
    }
  }

  private Channel withPosition(Channel channel, int position, String actorUsername) {
    return new Channel(
        channel.channelId(),
        channel.serverId(),
        channel.categoryId(),
        position,
        channel.name(),
        channel.topic(),
        channel.type(),
        channel.createdAt(),
        channel.createdBy(),
        Instant.now(),
        actorUsername,
        channel.deletedAt(),
        channel.deletedBy());
  }
}
