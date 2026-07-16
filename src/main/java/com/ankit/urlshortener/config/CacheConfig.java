package com.ankit.urlshortener.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;

/**
 * Wires Spring's cache abstraction to Redis.
 *
 * @EnableCaching turns on the AOP proxy that intercepts @Cacheable/@CacheEvict
 * methods. We define our own RedisCacheManager so the TTL and serializers are
 * explicit (not hidden auto-config):
 *   - keys/values serialized as plain Strings -> entries are human-readable in
 *     redis-cli (e.g. GET "urlCache::aZ3kP9" returns the literal URL), which also
 *     makes the cache cheap and easy to reason about. We only cache String->String.
 *   - entryTtl: entries self-expire, so a stale mapping can never live forever even
 *     if an eviction is somehow missed.
 *   - disableCachingNullValues: never store a null; a "not found" must hit the DB.
 */
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    /** Single source of truth for the cache name, referenced by @Cacheable/@CacheEvict. */
    public static final String URL_CACHE = "urlCache";

    /**
     * Override the default (rethrowing) error handler so a Redis outage degrades to
     * "read from Postgres" instead of failing the request. See LoggingCacheErrorHandler.
     */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory,
                                          @Value("${app.cache.url-ttl}") Duration urlTtl) {

        RedisCacheConfiguration defaults = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(urlTtl)
                .disableCachingNullValues()
                .serializeKeysWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new StringRedisSerializer()));

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaults)
                .build();
    }
}
