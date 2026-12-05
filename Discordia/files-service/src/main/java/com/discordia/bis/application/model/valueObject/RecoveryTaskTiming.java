package com.discordia.bis.application.model.valueObject;

import java.time.Instant;
import java.util.UUID;

/** Fecha de registro y de elegibilidad antes del reclamo, observadas con el reloj de la base. */
public record RecoveryTaskTiming(
    UUID taskId, Instant createdAt, Instant eligibleAt, Instant observedAt) {}
