package com.discordia.bis.application.result;

import java.net.URI;
import java.time.Instant;

/** URL temporal para descargar una generación exacta de avatar o miniatura. */
public record AvatarDownloadGrant(URI url, Instant expiresAt) {}
