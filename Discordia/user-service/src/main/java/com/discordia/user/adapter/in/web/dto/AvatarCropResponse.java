package com.discordia.user.adapter.in.web.dto;

/** La misma convención de unidades que la solicitud; no representa dimensiones verificadas. */
@io.swagger.v3.oas.annotations.media.Schema(types = {"object", "null"})
public record AvatarCropResponse(int width, int height, int centerX, int centerY, int radius) {}
