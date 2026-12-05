package com.discordia.bis.application.command.deletion.updateDeletionRequestNo;

import com.discordia.bis.application.model.valueObject.DeletionRequest;

public record CancelPastDeletionRequest(DeletionRequest request, long previous) {}
