package com.discordia.server.adapter.in.web.dto.role;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

@Schema(name = "CreateRoleRequest", description = "Datos para crear un rol dentro de un servidor.")
public record CreateRoleRequest(
    @Schema(description = "Nombre del rol", example = "Moderador")
        @NotBlank
        @Size(max = 30, message = "Role name cannot exceed 30 characters")
        String name,
    @Schema(description = "Color del rol en hexadecimal", example = "#5B6EF5")
        @NotBlank
        @Pattern(
            regexp = "^#[0-9a-fA-F]{6}$",
            message = "Role color must be a hex value such as #5B6EF5")
        String color,
    @Schema(
            description =
                "Códigos de permisos que recibe el rol; si se omite o viene vacío, el rol arranca "
                    + "con view_channels, send_messages y connect. "
                    + "Códigos válidos: view_channels, send_messages, add_reactions, connect, manage_messages, "
                    + "manage_channels, manage_categories, manage_roles, kick_members, ban_members, "
                    + "mute_members, view_audit_log, manage_reports, manage_emojis, "
                    + "mention_everyone, administrator",
            example = "[\"view_channels\", \"send_messages\"]")
        List<
                @Pattern(
                    regexp =
                        "view_channels|send_messages|connect|add_reactions|manage_messages|manage_channels|manage_categories|manage_roles|kick_members|ban_members|mute_members|view_audit_log|manage_reports|manage_emojis|mention_everyone|administrator",
                    message = "Unknown permission code")
                String>
            permissions) {}
