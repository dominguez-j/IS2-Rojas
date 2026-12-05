package com.discordia.bis.application.command.validation.recordValidationFailure;

import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;

public record RecordValidationFailure(ValidateImage validation) {}
