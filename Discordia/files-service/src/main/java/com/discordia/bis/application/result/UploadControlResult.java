package com.discordia.bis.application.result;

import com.discordia.bis.application.model.valueObject.UploadControl;

/** Control leído bajo exclusión; el lock dura hasta el commit exterior. */
public record UploadControlResult(UploadControl control) {}
