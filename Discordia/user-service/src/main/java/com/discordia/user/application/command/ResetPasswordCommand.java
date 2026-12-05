package com.discordia.user.application.command;

public record ResetPasswordCommand(String token, String newPassword) {}
