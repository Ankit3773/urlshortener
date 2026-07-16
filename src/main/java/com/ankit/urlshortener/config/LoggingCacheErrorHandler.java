package com.ankit.urlshortener.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.lang.Nullable;

/**
 * Makes the cache a performance optimisation, not a dependency.
 *
 * Spring's DEFAULT error handler rethrows any exception from the cache layer — so
 * if Redis is unreachable, a @Cacheable redirect would blow up with a 500. That
 * turns Redis from "nice-to-have speed" into "single point of failure", which
 * defeats the point of cache-aside.
 *
 * This handler logs and SWALLOWS cache errors instead:
 *   - get error  -> treated as a miss, so the method runs and reads Postgres
 *   - put error  -> the value just isn't cached this time
 *   - evict error-> the stale entry survives only until its TTL expires (the TTL
 *                   is exactly our safety net for this case)
 * Net effect: Redis down => the app keeps working, just slower (every read hits PG).
 */
public class LoggingCacheErrorHandler implements CacheErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(LoggingCacheErrorHandler.class);

    @Override
    public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
        log.warn("Redis GET failed for cache='{}' key='{}' — falling back to Postgres. Cause: {}",
                cache.getName(), key, exception.toString());
    }

    @Override
    public void handleCachePutError(RuntimeException exception, Cache cache, Object key, @Nullable Object value) {
        log.warn("Redis PUT failed for cache='{}' key='{}' — value not cached this time. Cause: {}",
                cache.getName(), key, exception.toString());
    }

    @Override
    public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
        log.warn("Redis EVICT failed for cache='{}' key='{}' — entry will expire via TTL. Cause: {}",
                cache.getName(), key, exception.toString());
    }

    @Override
    public void handleCacheClearError(RuntimeException exception, Cache cache) {
        log.warn("Redis CLEAR failed for cache='{}'. Cause: {}", cache.getName(), exception.toString());
    }
}
