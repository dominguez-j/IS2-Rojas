package com.discordia.bis.application.query.outbox.findPendingEvent;

import com.discordia.bis.application.model.valueObject.TaskClaim;

public record FindPendingEvent(TaskClaim claim) {}
