package com.discordia.voice.application.port.out;

import com.discordia.voice.domain.model.ContactPolicy;

/** Política de contacto entre dos usuarios, propiedad de User Service. */
public interface ContactPolicyPort {

  ContactPolicy check(String sender, String recipient);
}
