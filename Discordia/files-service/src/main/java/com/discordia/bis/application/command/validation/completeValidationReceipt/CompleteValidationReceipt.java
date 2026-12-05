package com.discordia.bis.application.command.validation.completeValidationReceipt;

import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;

/** Resultado serializado de la validación que se consolida junto a su outbox. */
public record CompleteValidationReceipt(ValidateImage validation, String payload) {}
