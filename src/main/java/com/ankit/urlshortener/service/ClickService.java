package com.ankit.urlshortener.service;

import com.ankit.urlshortener.entity.ClickEvent;
import com.ankit.urlshortener.repository.ClickEventRepository;
import com.ankit.urlshortener.repository.UrlRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Records a click for analytics, entirely off the redirect's critical path.
 *
 * recordClick is @Async, so the redirect returns its 302 immediately and the
 * counting + logging happen on a background thread. Both steps are fail-soft:
 * analytics must never break a redirect.
 */
@Service
public class ClickService {

    private static final Logger log = LoggerFactory.getLogger(ClickService.class);

    /** Redis key prefix for the per-URL "clicks since last flush" delta counter. */
    public static final String CLICK_KEY_PREFIX = "clicks:";

    /** Mirrors the click_events.user_agent column length, so we never overflow it. */
    private static final int MAX_USER_AGENT_LENGTH = 512;

    private final StringRedisTemplate redis;
    private final UrlRepository urlRepository;
    private final ClickEventRepository clickEventRepository;

    public ClickService(StringRedisTemplate redis,
                        UrlRepository urlRepository,
                        ClickEventRepository clickEventRepository) {
        this.redis = redis;
        this.urlRepository = urlRepository;
        this.clickEventRepository = clickEventRepository;
    }

    @Async("clickExecutor")
    public void recordClick(String shortCode, String userAgent) {
        // 1) Fast aggregate increment in Redis (the write-behind counter).
        try {
            redis.opsForValue().increment(CLICK_KEY_PREFIX + shortCode);
        } catch (DataAccessException redisError) {
            log.warn("Skipped Redis click increment for {} (Redis error): {}", shortCode, redisError.toString());
        }

        // 2) Detailed ClickEvent row for the "recent clicks" feed.
        try {
            urlRepository.findByShortCode(shortCode).ifPresent(url ->
                    clickEventRepository.save(new ClickEvent(url, truncate(userAgent))));
        } catch (DataAccessException dbError) {
            log.warn("Skipped ClickEvent persist for {} (DB error): {}", shortCode, dbError.toString());
        }
    }

    private String truncate(String userAgent) {
        if (userAgent != null && userAgent.length() > MAX_USER_AGENT_LENGTH) {
            return userAgent.substring(0, MAX_USER_AGENT_LENGTH);
        }
        return userAgent;
    }
}
