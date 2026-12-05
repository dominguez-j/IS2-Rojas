package com.discordia.user.domain.model;

import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;

/** Relación dirigida de bloqueo; la política de contacto la evalúa en ambas direcciones. */
public record UserBlock(Username blocker, Username blocked, Instant createdAt) {}
