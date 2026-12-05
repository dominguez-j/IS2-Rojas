package com.discordia.bis.adapter.out.scheduled.validation;

import com.discordia.bis.adapter.out.scheduled.TaskAdmissionEvent;
import java.util.UUID;

/** Local wakeup for a newly inserted durable publication task. */
public record OutboxTaskAdmitted(UUID taskId) implements TaskAdmissionEvent {}
