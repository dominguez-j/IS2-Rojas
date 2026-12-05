package com.discordia.server.application.result.server;

import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Server;

/**
 * Servidor solicitado junto a los permisos efectivos del usuario que lo pidió. El detalle del
 * servidor los expone para que el cliente sepa qué secciones de configuración puede usar, con el
 * mismo cálculo que aplica la autorización del backend.
 */
public record ServerWithPermissions(Server server, EffectivePermissions viewerPermissions) {}
