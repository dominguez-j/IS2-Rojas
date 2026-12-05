package com.discordia.server.application.result.ownership;

import com.discordia.server.domain.model.OwnershipTransfer;

/** Transferencia junto con el nombre del servidor, para que el destinatario sepa qué recibe. */
public record OwnershipTransferDetail(OwnershipTransfer transfer, String serverName) {}
