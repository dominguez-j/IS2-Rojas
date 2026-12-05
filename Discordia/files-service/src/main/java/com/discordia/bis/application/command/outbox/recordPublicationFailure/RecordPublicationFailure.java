package com.discordia.bis.application.command.outbox.recordPublicationFailure;

import com.discordia.bis.application.model.valueObject.TaskClaim;

public record RecordPublicationFailure(TaskClaim claim) {}
