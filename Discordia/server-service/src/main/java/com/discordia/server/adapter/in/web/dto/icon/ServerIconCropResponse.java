package com.discordia.server.adapter.in.web.dto.icon;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ServerIconCrop", description = "Recorte con el que se muestra el ícono.")
public record ServerIconCropResponse(int width, int height, int centerX, int centerY, int radius) {}
