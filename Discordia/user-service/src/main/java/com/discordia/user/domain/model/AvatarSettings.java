package com.discordia.user.domain.model;

import com.discordia.user.domain.model.valueObject.*;
import com.discordia.user.domain.policy.avatar.AvatarRemovalSequencePolicy;
import com.discordia.user.domain.policy.avatar.AvatarRequiredParametersPolicy;

/**
 * Avatar-specific preferences and a deletion watermark; independent from general profile editing.
 */
public record AvatarSettings(
    Username owner, AvatarColor fallbackColor, long removedThroughSequence) {
  public AvatarSettings {
    AvatarRequiredParametersPolicy.run(owner);
    AvatarRemovalSequencePolicy.run(removedThroughSequence);
  }

  public boolean excludes(long sequence) {
    return sequence <= removedThroughSequence;
  }

  public AvatarSettings removeThrough(long sequence) {
    AvatarRemovalSequencePolicy.run(sequence);
    return new AvatarSettings(owner, fallbackColor, Math.max(removedThroughSequence, sequence));
  }

  public AvatarSettings changeColor(AvatarColor color) {
    AvatarRequiredParametersPolicy.run(color);
    return new AvatarSettings(owner, color, removedThroughSequence);
  }
}
