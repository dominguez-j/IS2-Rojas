package com.discordia.server.application.port.out;

import com.discordia.server.application.result.emoji.SignedEmojiUpload;
import com.discordia.server.domain.model.EmojiUpload;
import java.util.UUID;

/**
 * Acceso a los buckets de imágenes de emojis. El binario no pasa por este servicio: el cliente lo
 * sube al bucket pendiente con una URL firmada y el servicio de imágenes lo copia al validado.
 */
public interface EmojiImageStoragePort {

  /**
   * Firma la carga de un archivo a {@code pending/emojis/<emojiId>}, exigiendo el tipo declarado,
   * el rango de tamaño y que el objeto no exista.
   */
  SignedEmojiUpload uploadUrl(UUID emojiId, EmojiUpload upload);

  /** Firma la lectura de una imagen ya validada; la URL vence, por eso se firma en cada lectura. */
  String readUrl(String imageObject);
}
