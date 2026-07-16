package com.ankit.urlshortener.dto;

import java.util.List;

/**
 * Per-URL analytics. totalClicks = the Postgres-persisted count plus the
 * not-yet-flushed delta still sitting in Redis, so it is always up to date.
 */
public record UrlStatsResponse(
        String shortCode,
        String originalUrl,
        long totalClicks,
        List<ClickEventResponse> recentClicks) {
}
