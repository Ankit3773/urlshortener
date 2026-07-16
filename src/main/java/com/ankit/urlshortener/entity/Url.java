package com.ankit.urlshortener.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A shortened URL: the mapping from a generated shortCode to an originalUrl,
 * owned by a User.
 */
@Entity
@Table(name = "urls")
public class Url {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * The base62 code that appears in the short link, e.g. "aZ3kP9".
     * unique = true creates a unique constraint, which PostgreSQL backs with an
     * index — and that index is exactly the lookup path for GET /{shortCode}.
     */
    @Column(nullable = false, unique = true, length = 16)
    private String shortCode;

    /** 2048 is the practical max URL length supported across browsers/servers. */
    @Column(nullable = false, length = 2048)
    private String originalUrl;

    /**
     * Owning side of User 1—* Url. LAZY so loading a Url does not drag in the
     * full User unless we actually ask for it. optional = false => NOT NULL FK.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /**
     * Denormalised running total of clicks. We keep this fast aggregate here
     * (fed from the Redis counter in Stage 7) so the stats endpoint never has to
     * COUNT(*) over potentially millions of ClickEvent rows.
     */
    @Column(nullable = false)
    private long clickCount = 0;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Url() {
    }

    public Url(String shortCode, String originalUrl, User user) {
        this.shortCode = shortCode;
        this.originalUrl = originalUrl;
        this.user = user;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getShortCode() {
        return shortCode;
    }

    public String getOriginalUrl() {
        return originalUrl;
    }

    public User getUser() {
        return user;
    }

    public long getClickCount() {
        return clickCount;
    }

    public void setClickCount(long clickCount) {
        this.clickCount = clickCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
