package com.discordia.bis.application.model.valueObject;

import java.util.UUID;
import lombok.Builder;

@Builder
public record DeletionDelivery(
    DeletionDeliveryId id, UUID eventId, String payloadHash, DeletionObligation obligation) {}
