package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.policy.profile.ProfileDescriptionPolicy;

public record Description(String value) {
  public Description {
    value = ProfileDescriptionPolicy.normalizeAndValidateProfileDescription(value);
  }
}
