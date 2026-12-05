package com.discordia.user.application.result;

/**
 * Segundo factor aceptado. Si se usó un código de recuperación, el cliente recomienda regenerar la
 * lista con los códigos que quedan.
 */
public record TwoFactorVerification(
    VerifiedIdentity identity, boolean recoveryCodeUsed, int remainingRecoveryCodes) {}
