package com.discordia.bis.application.usecase.deletion.replayOrEnqueueDeletion;

import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionRequest;

public record ReplayOrEnqueueDeletion(
    DeletionObligation obligation, DeletionRequest request, long previous) {}
