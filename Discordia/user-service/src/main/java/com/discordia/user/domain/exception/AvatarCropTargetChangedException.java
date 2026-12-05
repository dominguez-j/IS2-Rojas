package com.discordia.user.domain.exception;

/** La imagen seleccionada para editar ya no es el avatar vigente del propietario. */
public final class AvatarCropTargetChangedException extends RuntimeException {
  public AvatarCropTargetChangedException() {
    super("The selected upload is not the current avatar");
  }
}
