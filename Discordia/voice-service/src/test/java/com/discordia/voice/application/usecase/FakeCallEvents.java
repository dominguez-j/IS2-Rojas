package com.discordia.voice.application.usecase;

import com.discordia.voice.application.port.out.PrivateCallEventsPort;
import com.discordia.voice.domain.model.CallStatus;
import com.discordia.voice.domain.model.PrivateCall;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Registra los avisos publicados, en orden. */
class FakeCallEvents implements PrivateCallEventsPort {

  private final List<PrivateCall> published = new ArrayList<>();

  @Override
  public void callUpdated(PrivateCall call) {
    published.add(call);
  }

  private final List<Ringing> ringing = new ArrayList<>();

  @Override
  public void callRinging(PrivateCall call, Instant expiresAt) {
    ringing.add(new Ringing(call, expiresAt));
  }

  List<Ringing> ringing() {
    return List.copyOf(ringing);
  }

  record Ringing(PrivateCall call, Instant expiresAt) {}

  List<CallStatus> statuses() {
    return published.stream().map(PrivateCall::status).toList();
  }
}
