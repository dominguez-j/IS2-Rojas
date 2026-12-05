package com.discordia.bis.application.command.deletion.renewDeletionLease;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import java.time.Duration;

public record RenewDeletionLease(TaskClaim claim, Duration lease) {}
