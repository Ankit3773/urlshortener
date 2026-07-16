package com.ankit.urlshortener.service;

import com.ankit.urlshortener.dto.ClickEventResponse;
import com.ankit.urlshortener.dto.UrlStatsResponse;
import com.ankit.urlshortener.entity.Url;
import com.ankit.urlshortener.exception.ShortCodeNotFoundException;
import com.ankit.urlshortener.repository.ClickEventRepository;
import com.ankit.urlshortener.repository.UrlRepository;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class StatsService {

    private final StringRedisTemplate redis;
    private final UrlRepository urlRepository;
    private final ClickEventRepository clickEventRepository;

    public StatsService(StringRedisTemplate redis,
                        UrlRepository urlRepository,
                        ClickEventRepository clickEventRepository) {
        this.redis = redis;
        this.urlRepository = urlRepository;
        this.clickEventRepository = clickEventRepository;
    }

    /**
     * @Transactional(readOnly) so the LAZY url.getUser() load works (OSIV is off)
     * and the reads see a consistent snapshot.
     */
    @Transactional(readOnly = true)
    public UrlStatsResponse getStats(String shortCode, String username) {
        Url url = urlRepository.findByShortCode(shortCode)
                .orElseThrow(() -> new ShortCodeNotFoundException(shortCode));

        if (!url.getUser().getUsername().equals(username)) {
            throw new AccessDeniedException("You do not own this short URL");
        }

        long total = url.getClickCount() + unflushedDelta(shortCode);

        List<ClickEventResponse> recent = clickEventRepository
                .findTop20ByUrlIdOrderByClickedAtDesc(url.getId())
                .stream()
                .map(ce -> new ClickEventResponse(ce.getClickedAt(), ce.getUserAgent()))
                .toList();

        return new UrlStatsResponse(url.getShortCode(), url.getOriginalUrl(), total, recent);
    }

    /** Clicks counted in Redis but not yet flushed to Postgres; 0 if Redis is unavailable. */
    private long unflushedDelta(String shortCode) {
        try {
            String value = redis.opsForValue().get(ClickService.CLICK_KEY_PREFIX + shortCode);
            return value == null ? 0L : Long.parseLong(value);
        } catch (DataAccessException redisDown) {
            return 0L;
        }
    }
}
