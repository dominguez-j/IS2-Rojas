package com.discordia.gateway.ratelimit;

public class RateLimitUnavailableException extends RuntimeException {

  private final String code;

  public RateLimitUnavailableException(String code) {
    super(code);
    this.code = code;
  }

  public String getCode() {
    return code;
  }
}
