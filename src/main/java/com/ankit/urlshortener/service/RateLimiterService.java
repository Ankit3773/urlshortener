package com.ankit.urlshortener.service;

import com.ankit.urlshortener.exception.RateLimitExceededException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Fixed-window rate limiter backed by Redis INCR + EXPIRE.
 *
 * Per user we keep a counter "rate:create:<username>". The first request in a
 * window creates it at 1 and arms a TTL; every later request bumps it. Once the
 * count passes the limit we reject with 429 until the key expires and resets.
 *
 * Why Redis and not an in-memory counter: the limit must hold across ALL app
 * instances behind a load balancer. A HashMap counter would be per-process, so a
 * user could get N creations per server. Redis is the shared source of truth.
 */
@Service
public class RateLimiterService {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterService.class);
    private static final String KEY_PREFIX = "rate:create:";

    private final StringRedisTemplate redis;
    private final int maxRequests;
    private final Duration window;

    public RateLimiterService(StringRedisTemplate redis,
                              @Value("${app.rate-limit.max-creations}") int maxRequests,
                              @Value("${app.rate-limit.window}") Duration window) {
        this.redis = redis;
        this.maxRequests = maxRequests;
        this.window = window;
    }

    /**
     * Counts one creation attempt for the user; throws if over the limit.
     *
     * Fails OPEN: if Redis is unreachable we log and allow the request rather than
     * blocking all creation — availability is preferred over strict enforcement here.
     */
    public void checkAndConsume(String username) {
        String key = KEY_PREFIX + username;

        Long count;
        try {
            count = redis.opsForValue().increment(key);     // INCR (atomic); creates at 1
            if (count != null && count == 1L) {
                redis.expire(key, window);                   // arm the window on first hit
            }
        } catch (DataAccessException redisDown) {
            log.warn("Rate limiter unavailable (Redis error) — failing OPEN for user='{}'. Cause: {}",
                    username, redisDown.toString());
            return;
        }

        if (count != null && count > maxRequests) {
            throw new RateLimitExceededException(maxRequests, remainingSeconds(key));
        }
    }

    /** Seconds until the window resets; falls back to the full window if TTL is unavailable. */
    private long remainingSeconds(String key) {
        try {
            Long ttl = redis.getExpire(key, TimeUnit.SECONDS);
            if (ttl != null && ttl > 0) {
                return ttl;
            }
        } catch (DataAccessException ignored) {
            // fall through to default below
        }
        return window.getSeconds();
    }
}
