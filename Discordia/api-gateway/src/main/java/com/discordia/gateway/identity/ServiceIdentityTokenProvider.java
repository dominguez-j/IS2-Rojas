package com.discordia.gateway.identity;

import reactor.core.publisher.Mono;

/** Issues a short-lived service credential for a configured audience. */
@FunctionalInterface
public interface ServiceIdentityTokenProvider {

  /**
   * Returns the credential for the trusted audience selected by Gateway configuration. The returned
   * publisher propagates issuance failures and performs I/O on subscription.
   */
  Mono<ServiceIdentityToken> issue(String audience);
}
