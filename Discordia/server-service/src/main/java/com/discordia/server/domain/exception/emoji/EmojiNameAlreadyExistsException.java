package com.discordia.server.domain.exception.emoji;

/** Ya hay un emoji vigente con ese nombre en el servidor; los dados de baja no cuentan. */
public class EmojiNameAlreadyExistsException extends RuntimeException {

  /** El 409 lo comparte con la capacidad agotada, así que el cliente los separa por el type. */
  public static final String PROBLEM_TYPE = "urn:discordia:problem:emoji-name-taken";

  public EmojiNameAlreadyExistsException(String message) {
    super(message);
  }
}
