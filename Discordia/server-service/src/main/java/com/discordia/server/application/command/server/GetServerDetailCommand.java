package com.discordia.server.application.command.server;

import java.util.UUID;

/** Pide el detalle de un servidor para un usuario concreto: incluye sus permisos efectivos. */
public record GetServerDetailCommand(UUID serverId, String username) {}
