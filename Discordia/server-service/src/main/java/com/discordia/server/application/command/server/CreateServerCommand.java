package com.discordia.server.application.command.server;

public record CreateServerCommand(String name, String description, String ownerUsername) {}
