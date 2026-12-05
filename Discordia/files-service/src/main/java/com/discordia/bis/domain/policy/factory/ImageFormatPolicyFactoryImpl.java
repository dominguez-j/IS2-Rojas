package com.discordia.bis.domain.policy.factory;

import com.discordia.bis.domain.policy.image.ImageFormatPolicy;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;

/** New formats extend the registry at composition time, without changing selection logic. */
public final class ImageFormatPolicyFactoryImpl implements ImageFormatPolicyFactory {
  private final List<ImageFormatPolicy> policies;

  public ImageFormatPolicyFactoryImpl(List<ImageFormatPolicy> policies) {
    this.policies = List.copyOf(policies);
  }

  @Override
  public Optional<ImageFormatPolicy> create(ByteBuffer bytes) {
    return policies.stream()
        .filter(policy -> policy.supports(bytes.asReadOnlyBuffer()))
        .findFirst();
  }
}
