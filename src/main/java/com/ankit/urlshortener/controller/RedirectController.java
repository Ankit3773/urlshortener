package com.ankit.urlshortener.controller;

import com.ankit.urlshortener.service.ClickService;
import com.ankit.urlshortener.service.UrlService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * Public redirect endpoint: GET /{shortCode} -> 302 to the original URL.
 *
 * Why 302 (FOUND) and not 301 (MOVED_PERMANENTLY): a 301 is cached by browsers,
 * so after the first visit the browser jumps straight to the target and we never
 * see the request again — which would silently break click analytics (Stage 7).
 * 302 keeps every click flowing through us.
 */
@RestController
public class RedirectController {

    private final UrlService urlService;
    private final ClickService clickService;

    public RedirectController(UrlService urlService, ClickService clickService) {
        this.urlService = urlService;
        this.clickService = clickService;
    }

    @GetMapping("/{shortCode}")
    public ResponseEntity<Void> redirect(@PathVariable String shortCode,
                                         @RequestHeader(value = "User-Agent", required = false) String userAgent) {
        // Resolve first (throws 404 if unknown) so we only count real redirects.
        String originalUrl = urlService.resolveOriginalUrl(shortCode);
        // Fire-and-forget: counting must not delay or break the redirect.
        clickService.recordClick(shortCode, userAgent);
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(originalUrl))
                .build();
    }
}
