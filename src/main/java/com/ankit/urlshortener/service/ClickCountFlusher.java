package com.ankit.urlshortener.service;

import com.ankit.urlshortener.repository.UrlRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Write-behind: periodically folds the Redis click deltas into Postgres.
 *
 * For each "clicks:<shortCode>" key it does GETDEL (atomic read + remove) and adds
 * that delta to urls.click_count. GETDEL is what makes this lossless under
 * concurrency: clicks that arrive mid-flush land in a fresh key and are picked up
 * next time, never double-counted and never lost.
 *
 * We use SCAN (cursor) rather than KEYS so a large keyspace never blocks Redis.
 */
@Component
public class ClickCountFlusher {

    private static final Logger log = LoggerFactory.getLogger(ClickCountFlusher.class);

    private final StringRedisTemplate redis;
    private final UrlRepository urlRepository;

    public ClickCountFlusher(StringRedisTemplate redis, UrlRepository urlRepository) {
        this.redis = redis;
        this.urlRepository = urlRepository;
    }

    @Scheduled(fixedDelayString = "${app.analytics.flush-interval-ms}")
    @Transactional
    public void flush() {
        ScanOptions options = ScanOptions.scanOptions()
                .match(ClickService.CLICK_KEY_PREFIX + "*")
                .count(100)
                .build();

        int flushed = 0;
        try (Cursor<String> cursor = redis.scan(options)) {
            while (cursor.hasNext()) {
                String key = cursor.next();
                String value = redis.opsForValue().getAndDelete(key); // GETDEL
                if (value == null) {
                    continue;
                }
                long delta = Long.parseLong(value);
                if (delta <= 0) {
                    continue;
                }
                String shortCode = key.substring(ClickService.CLICK_KEY_PREFIX.length());
                urlRepository.incrementClickCount(shortCode, delta);
                flushed++;
            }
        } catch (DataAccessException error) {
            log.warn("Click-count flush aborted (Redis/DB error): {}", error.toString());
        }

        if (flushed > 0) {
            log.info("Flushed click counts for {} URL(s) to Postgres", flushed);
        }
    }
}
