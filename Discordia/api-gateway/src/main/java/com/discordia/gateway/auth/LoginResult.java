package com.discordia.gateway.auth;

/**
 * Resultado de {@code POST /auth/login}: la sesión, o el desafío de segundo factor cuando la cuenta
 * tiene 2FA activo.
 */
public sealed interface LoginResult permits LoginResponse, TwoFactorChallengeResponse {}
