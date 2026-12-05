package com.discordia.bis.application.command.validation.beginPromotion;

import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;

public record BeginPromotion(ValidateImage validation, String destinationBucket) {}
