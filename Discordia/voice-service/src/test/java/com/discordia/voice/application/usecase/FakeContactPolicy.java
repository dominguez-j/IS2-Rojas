package com.discordia.voice.application.usecase;

import com.discordia.voice.application.port.out.ContactPolicyPort;
import com.discordia.voice.domain.model.ContactPolicy;
import java.util.ArrayList;
import java.util.List;

class FakeContactPolicy implements ContactPolicyPort {

  boolean recipientExists = true;
  boolean blocked = false;
  final List<String> checkedSenders = new ArrayList<>();

  @Override
  public ContactPolicy check(String sender, String recipient) {
    checkedSenders.add(sender);
    return new ContactPolicy(recipientExists, blocked);
  }
}
