package com.discordia.user.application.result;

public record FederatedUserInfo(
    String provider, String subject, String email, boolean emailVerified) {}
