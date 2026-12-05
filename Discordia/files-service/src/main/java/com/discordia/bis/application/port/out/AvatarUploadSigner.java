package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.AvatarUploadReservation;
import com.discordia.bis.application.result.AvatarUploadGrant;

/** Emite el permiso PUT para el objeto pendiente de una reserva confirmada. */
public interface AvatarUploadSigner {
  /**
   * @param reservation reserva confirmada cuyo vencimiento acota la firma
   * @return URL, headers y referencia del objeto pendiente
   * @throws com.discordia.bis.application.exception.ExpiredAvatarReservation si la reserva venció
   * @throws com.discordia.bis.application.exception.AvatarSigningFailure si GCS no puede firmar
   */
  AvatarUploadGrant sign(AvatarUploadReservation reservation);
}
