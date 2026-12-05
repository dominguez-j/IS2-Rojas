package com.discordia.server.application.result.icon;

import com.discordia.server.domain.model.ServerIconUpload;

/** Intento pendiente recién reservado y el permiso para subir su archivo. */
public record ServerIconUploadTicket(ServerIconUpload upload, SignedServerIconUpload signed) {}
