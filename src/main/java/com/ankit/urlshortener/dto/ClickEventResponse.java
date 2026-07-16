package com.ankit.urlshortener.dto;

import java.time.Instant;

/** One entry in the "recent clicks" feed. */
public record ClickEventResponse(
        Instant clickedAt,
        String userAgent) {
}
