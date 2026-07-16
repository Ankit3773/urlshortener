package com.ankit.urlshortener.dto;

import java.time.Instant;

/**
 * Response after creating a short URL. We return the full shortUrl (base + code)
 * so the client gets a ready-to-use link, plus the raw code and original.
 */
public record UrlResponse(
        String shortCode,
        String shortUrl,
        String originalUrl,
        Instant createdAt) {
}
