package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(name = "AdminUserPageResponse", description = "Página de cuentas para backoffice.")
public record AdminUserPageResponse(
    @Schema(description = "Cuentas de la página") List<AdminUserResponse> content,
    @Schema(description = "Número de página (base 0)", example = "0") int page,
    @Schema(description = "Tamaño de página", example = "20") int size,
    @Schema(description = "Total de cuentas", example = "42") long totalElements,
    @Schema(description = "Cantidad total de páginas", example = "3") int totalPages) {}
