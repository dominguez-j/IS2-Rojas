package com.discordia.user.adapter.in.web.dto;

/** Respuesta interna que consumen Messaging y Voice antes de iniciar un contacto. */
public record DmPolicyResponse(boolean recipientExists, boolean blocked) {}
