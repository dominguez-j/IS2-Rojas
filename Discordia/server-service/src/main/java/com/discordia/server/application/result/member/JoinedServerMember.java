package com.discordia.server.application.result.member;

import com.discordia.server.domain.model.ServerMember;
import java.util.List;

/**
 * Membresía resultante de unirse a un servidor con una invitación, junto con los nombres de los
 * roles vigentes que quedaron asignados al miembro.
 */
public record JoinedServerMember(ServerMember member, List<String> roles) {}
