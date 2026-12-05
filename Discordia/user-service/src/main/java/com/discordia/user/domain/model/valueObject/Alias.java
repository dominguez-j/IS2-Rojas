package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.policy.profile.ProfileAliasPolicy;

public record Alias(String value) {
  public Alias {
    value = ProfileAliasPolicy.normalizeAndValidateProfileAlias(value);
  }
}
