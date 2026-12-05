package com.discordia.bis.application.result;

/** JSON cuyo envío ya quedó registrado en outbox dentro de la transacción exterior. */
public record ValidationPublicationResult(String payload) {}
