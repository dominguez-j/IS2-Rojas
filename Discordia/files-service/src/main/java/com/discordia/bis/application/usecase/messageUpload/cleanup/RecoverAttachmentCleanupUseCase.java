package com.discordia.bis.application.usecase.messageUpload.cleanup;

/** Recupera señales elegibles durante la ventana que reserva la instancia. */
public interface RecoverAttachmentCleanupUseCase {
  /** Solicita la ventana y despacha lotes elegibles con I/O fuera de transacción. */
  void handle();
}
