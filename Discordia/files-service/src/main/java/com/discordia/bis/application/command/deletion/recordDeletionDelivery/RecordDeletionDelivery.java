package com.discordia.bis.application.command.deletion.recordDeletionDelivery;

import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionRequest;

public record RecordDeletionDelivery(DeletionRequest request, DeletionObligation obligation) {}
