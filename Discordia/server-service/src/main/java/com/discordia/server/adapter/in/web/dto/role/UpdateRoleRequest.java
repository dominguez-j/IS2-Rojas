package com.discordia.server.adapter.in.web.dto.role;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;

@Schema(
    name = "UpdateRoleRequest",
    description = "Campos mutables de un rol. Todos los campos son opcionales.")
public record UpdateRoleRequest(
    @Schema(description = "Nuevo nombre del rol", example = "Moderación")
        @Size(min = 1, max = 30, message = "Role name must be between 1 and 30 characters")
        String name,
    @Schema(description = "Nuevo color del rol en hexadecimal", example = "#5B6EF5")
        @Pattern(
            regexp = "^#[0-9a-fA-F]{6}$",
            message = "Role color must be a hex value such as #5B6EF5")
        String color,
    @Schema(description = "Nueva posición del rol dentro del servidor")
        @PositiveOrZero(message = "Role position must not be negative")
        Integer position,
    @Schema(
            description =
                "Nuevo conjunto completo de permisos del rol: si llega, reemplaza a los actuales "
                    + "(un arreglo vacío le quita todos). Si se omite no se modifican. Códigos "
                    + "válidos: view_channels, send_messages, add_reactions, connect, manage_messages, "
                    + "manage_channels, manage_categories, manage_roles, kick_members, ban_members, "
                    + "mute_members, view_audit_log, manage_reports, manage_emojis, "
                    + "mention_everyone, administrator",
            example = "[\"view_channels\"]")
        List<
                @Pattern(
                    regexp =
                        "view_channels|send_messages|connect|add_reactions|manage_messages|manage_channels|manage_categories|manage_roles|kick_members|ban_members|mute_members|view_audit_log|manage_reports|manage_emojis|mention_everyone|administrator",
                    message = "Unknown permission code")
                String>
            permissions) {}
