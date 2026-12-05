package com.discordia.bis.application.result;

/** Admisión confirmada: permite ACK, sin afirmar que la imagen haya sido procesada. */
public record ValidationAdmissionResult(boolean taskCreated) {}
