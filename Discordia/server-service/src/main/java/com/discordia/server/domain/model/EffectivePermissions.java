package com.discordia.server.domain.model;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Permisos vigentes de un miembro en un servidor: la unión de los permisos de sus roles activos.
 *
 * <p>{@link Permission#ADMINISTRATOR} concede el catálogo completo, así que un miembro con ese
 * permiso supera cualquier comprobación sin necesidad de tener uno por uno.
 */
public record EffectivePermissions(Set<Permission> granted) {

  public EffectivePermissions {
    // EnumSet inmutable: itera siempre en el orden del catálogo, igual que RoleWithPermissions.
    Set<Permission> ordered = EnumSet.noneOf(Permission.class);
    if (granted != null) {
      ordered.addAll(granted);
    }
    granted = Collections.unmodifiableSet(ordered);
  }

  public static EffectivePermissions of(Collection<Permission> granted) {
    return new EffectivePermissions(granted == null ? Set.of() : Set.copyOf(granted));
  }

  public static EffectivePermissions none() {
    return new EffectivePermissions(Set.of());
  }

  /** Indica si los permisos vigentes autorizan la operación requerida. */
  public boolean grants(Permission required) {
    return granted.contains(Permission.ADMINISTRATOR) || granted.contains(required);
  }

  /** Devuelve los permisos sin {@code permission}; sin cambios si no estaba presente. */
  public EffectivePermissions without(Permission permission) {
    if (!granted.contains(permission)) {
      return this;
    }
    EnumSet<Permission> filtered = EnumSet.copyOf(granted);
    filtered.remove(permission);
    return new EffectivePermissions(filtered);
  }

  /** Devuelve los permisos sin ninguno de {@code revoked}; sin cambios si ninguno estaba. */
  public EffectivePermissions withoutAll(Collection<Permission> revoked) {
    EnumSet<Permission> filtered = EnumSet.copyOf(granted);
    if (!filtered.removeAll(revoked)) {
      return this;
    }
    return new EffectivePermissions(filtered);
  }
}
