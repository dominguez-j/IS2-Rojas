package com.discordia.user;

import com.discordia.user.domain.model.valueObject.Username;

public final class TestUsernames {

  public static final Username TEST_USER = new Username("testuser");
  public static final Username OTHER_USER = new Username("otheruser");
  public static final Username MISSING = new Username("missing");
  public static final Username ALICE = new Username("alice");
  public static final Username BOB = new Username("bob");

  private TestUsernames() {}
}
