package com.ankit.urlshortener.controller;

import com.ankit.urlshortener.dto.CreateUrlRequest;
import com.ankit.urlshortener.dto.UrlResponse;
import com.ankit.urlshortener.dto.UrlStatsResponse;
import com.ankit.urlshortener.service.StatsService;
import com.ankit.urlshortener.service.UrlService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated URL management. The owner is taken from the JWT principal, never
 * from the request body, so a user can only create links under their own account.
 */
@RestController
@RequestMapping("/api/urls")
public class UrlController {

    private final UrlService urlService;
    private final StatsService statsService;

    public UrlController(UrlService urlService, StatsService statsService) {
        this.urlService = urlService;
        this.statsService = statsService;
    }

    @PostMapping
    public ResponseEntity<UrlResponse> create(@Valid @RequestBody CreateUrlRequest request,
                                              @AuthenticationPrincipal UserDetails principal) {
        UrlResponse response = urlService.createShortUrl(request.originalUrl(), principal.getUsername());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** Deletes a short URL the caller owns; also evicts it from the Redis cache. */
    @DeleteMapping("/{shortCode}")
    public ResponseEntity<Void> delete(@PathVariable String shortCode,
                                       @AuthenticationPrincipal UserDetails principal) {
        urlService.deleteUrl(shortCode, principal.getUsername());
        return ResponseEntity.noContent().build();
    }

    /** Per-URL analytics for the owner: live total click count + recent clicks. */
    @GetMapping("/{shortCode}/stats")
    public UrlStatsResponse stats(@PathVariable String shortCode,
                                  @AuthenticationPrincipal UserDetails principal) {
        return statsService.getStats(shortCode, principal.getUsername());
    }
}
