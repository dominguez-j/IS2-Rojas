package com.discordia.bis.application.command.validation.recordPromotion;

import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.util.UUID;

public record RecordPromotion(UUID promotionId, ObjectVersion destination) {}
