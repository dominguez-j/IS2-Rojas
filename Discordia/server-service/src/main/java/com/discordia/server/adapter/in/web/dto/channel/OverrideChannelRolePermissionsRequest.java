package com.discordia.server.adapter.in.web.dto.channel;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import java.util.List;

@Schema(
    name = "OverrideChannelRolePermissionsRequest",
    description =
        "Permisos de un rol en un canal específico. Un arreglo vacío hace explícito que el rol no "
            + "tiene permisos en ese canal. Códigos válidos: view_channels, send_messages, add_reactions, "
            + "manage_messages, manage_channels, manage_categories, manage_roles, kick_members, "
            + "ban_members, mention_everyone, administrator")
public record OverrideChannelRolePermissionsRequest(
    @Schema(
            description =
                "Códigos de permisos que tendrá el rol en este canal; si llega, reemplaza a los "
                    + "actuales (un arreglo vacío le quita todos). Códigos válidos: view_channels, "
                    + "send_messages, add_reactions, connect, manage_messages, manage_channels, "
                    + "manage_categories, manage_roles, kick_members, ban_members, mute_members, "
                    + "view_audit_log, manage_reports, mention_everyone, administrator",
            example = "[\"view_channels\", \"send_messages\"]")
        List<
                @Pattern(
                    regexp =
                        "view_channels|send_messages|connect|add_reactions|manage_messages|manage_channels|manage_categories|manage_roles|kick_members|ban_members|mute_members|view_audit_log|manage_reports|mention_everyone|administrator",
                    message = "Unknown permission code")
                String>
            permissions) {}
