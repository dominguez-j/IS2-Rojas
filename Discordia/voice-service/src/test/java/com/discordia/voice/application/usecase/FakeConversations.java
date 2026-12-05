package com.discordia.voice.application.usecase;

import com.discordia.voice.application.port.out.ConversationDirectoryPort;
import com.discordia.voice.domain.exception.ConversationNotFoundException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Directorio de conversaciones directas. El token es "token-{username}", así que el peer se calcula
 * desde quién pide la conversación, igual que lo haría messaging-service con el token real.
 */
class FakeConversations implements ConversationDirectoryPort {

  private final Map<UUID, List<String>> participants;

  FakeConversations(Map<UUID, List<String>> participants) {
    this.participants = participants;
  }

  @Override
  public String peerOf(UUID conversationId, String accessToken) {
    String me = accessToken.substring("token-".length());
    List<String> members = participants.getOrDefault(conversationId, List.of());
    if (!members.contains(me)) {
      throw new ConversationNotFoundException("Conversation " + conversationId + " not found");
    }
    return members.stream().filter(member -> !member.equals(me)).findFirst().orElseThrow();
  }
}
