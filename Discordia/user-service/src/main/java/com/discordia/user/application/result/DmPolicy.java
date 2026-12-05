package com.discordia.user.application.result;

/** Política de contacto que Messaging y Voice consultan antes de iniciar un contacto. */
public record DmPolicy(boolean recipientExists, boolean blocked) {}
