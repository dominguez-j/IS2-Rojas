package com.discordia.bis.application.command.outbox.confirmPublication;

import com.discordia.bis.application.model.valueObject.TaskClaim;

public record ConfirmPublication(TaskClaim claim) {}
