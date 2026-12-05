package com.discordia.user.application.command;

public record FederatedLoginCommand(String provider, String idToken) {}
