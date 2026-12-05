package com.discordia.bis.application.command.deletion.claimDeletionTasks;

import java.time.Duration;

public record ClaimDeletionTasks(int capacity, String owner, Duration lease) {}
