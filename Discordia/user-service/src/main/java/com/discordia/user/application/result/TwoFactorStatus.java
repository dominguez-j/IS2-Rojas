package com.discordia.user.application.result;

public record TwoFactorStatus(boolean enabled, int remainingRecoveryCodes) {}
