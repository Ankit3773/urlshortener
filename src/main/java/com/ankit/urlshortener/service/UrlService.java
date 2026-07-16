package com.ankit.urlshortener.service;

import com.ankit.urlshortener.config.CacheConfig;
import com.ankit.urlshortener.dto.UrlResponse;
import com.ankit.urlshortener.entity.Url;
import com.ankit.urlshortener.entity.User;
import com.ankit.urlshortener.exception.ShortCodeNotFoundException;
import com.ankit.urlshortener.repository.ClickEventRepository;
import com.ankit.urlshortener.repository.UrlRepository;
import com.ankit.urlshortener.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UrlService {

    private static final Logger log = LoggerFactory.getLogger(UrlService.class);

    /** Safety cap on retries; in practice a collision almost never happens even once. */
    private static final int MAX_GENERATION_ATTEMPTS = 5;

    private final UrlRepository urlRepository;
    private final UserRepository userRepository;
    private final ClickEventRepository clickEventRepository;
    private final ShortCodeGenerator shortCodeGenerator;
    private final RateLimiterService rateLimiterService;
    private final String baseUrl;

    public UrlService(UrlRepository urlRepository,
                      UserRepository userRepository,
                      ClickEventRepository clickEventRepository,
                      ShortCodeGenerator shortCodeGenerator,
                      RateLimiterService rateLimiterService,
                      @Value("${app.base-url}") String baseUrl) {
        this.urlRepository = urlRepository;
        this.userRepository = userRepository;
        this.clickEventRepository = clickEventRepository;
        this.shortCodeGenerator = shortCodeGenerator;
        this.rateLimiterService = rateLimiterService;
        this.baseUrl = baseUrl;
    }

    /**
     * Creates a new short URL owned by the given user.
     *
     * Note: NO method-level @Transactional. Each urlRepository.save() runs in its
     * own transaction, so if a (rare) duplicate code trips the unique constraint,
     * that transaction rolls back cleanly and we retry with a fresh code. The
     * unique index — not a pre-check — is the single source of truth for uniqueness,
     * which makes this safe even under concurrent requests (no TOCTOU race).
     */
    public UrlResponse createShortUrl(String originalUrl, String username) {
        // Enforce the per-user creation quota before doing any work.
        rateLimiterService.checkAndConsume(username);

        User owner = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));

        for (int attempt = 1; attempt <= MAX_GENERATION_ATTEMPTS; attempt++) {
            String code = shortCodeGenerator.generate();
            try {
                Url saved = urlRepository.save(new Url(code, originalUrl, owner));
                return toResponse(saved);
            } catch (DataIntegrityViolationException collision) {
                // Short code already taken — extremely unlikely; regenerate and retry.
            }
        }
        throw new IllegalStateException(
                "Could not generate a unique short code after " + MAX_GENERATION_ATTEMPTS + " attempts");
    }

    /**
     * Cache-aside read for the redirect hot path.
     *
     * @Cacheable means: look up "urlCache::<shortCode>" in Redis FIRST. On a hit,
     * Spring returns the cached value and this method body NEVER runs (so the log
     * line below only appears on a miss — that's our proof of cache hits). On a
     * miss, the body runs, queries Postgres, and Spring stores the returned String
     * back into Redis with the configured TTL.
     *
     * Misses that don't exist throw (404) instead of returning null, so a
     * non-existent code is never cached.
     */
    @Cacheable(value = CacheConfig.URL_CACHE, key = "#shortCode")
    public String resolveOriginalUrl(String shortCode) {
        log.info("Cache MISS for shortCode={} -> querying Postgres", shortCode);
        return urlRepository.findByShortCode(shortCode)
                .map(Url::getOriginalUrl)
                .orElseThrow(() -> new ShortCodeNotFoundException(shortCode));
    }

    /**
     * Deletes a URL the caller owns, and evicts its cached mapping.
     *
     * @CacheEvict removes "urlCache::<shortCode>" after the method returns
     * successfully — this is our cache-invalidation-on-delete. If the ownership
     * check throws, the method exits early and nothing is evicted (or deleted).
     *
     * @Transactional is required here precisely because we disabled Open-Session-In-View
     * in Stage 1: navigating url.getUser() is a LAZY load, so it needs an open
     * Hibernate session — the transaction provides one for the whole method.
     */
    @Transactional
    @CacheEvict(value = CacheConfig.URL_CACHE, key = "#shortCode")
    public void deleteUrl(String shortCode, String username) {
        Url url = urlRepository.findByShortCode(shortCode)
                .orElseThrow(() -> new ShortCodeNotFoundException(shortCode));

        if (!url.getUser().getUsername().equals(username)) {
            throw new AccessDeniedException("You do not own this short URL");
        }

        // Remove the child click_events first: there is no JPA cascade (we kept the
        // Url -> ClickEvent relationship unidirectional), and the NOT NULL FK would
        // otherwise reject the parent delete. Both deletes run in this one @Transactional
        // method, so it is all-or-nothing.
        clickEventRepository.deleteByUrlId(url.getId());
        urlRepository.delete(url);
    }

    private UrlResponse toResponse(Url url) {
        String shortUrl = baseUrl + "/" + url.getShortCode();
        return new UrlResponse(url.getShortCode(), shortUrl, url.getOriginalUrl(), url.getCreatedAt());
    }
}
