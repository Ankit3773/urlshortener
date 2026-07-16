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
 * One recorded redirect of a Url. These rows are the detailed audit trail behind
 * the "recent clicks" view; the fast count lives on Url.clickCount.
 */
@Entity
@Table(name = "click_events")
public class ClickEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Owning side of Url 1—* ClickEvent. LAZY, NOT NULL FK. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "url_id", nullable = false)
    private Url url;

    @Column(nullable = false, updatable = false)
    private Instant clickedAt;

    /** Optional client detail for analytics; nullable because we may not always have it. */
    @Column(length = 512)
    private String userAgent;

    protected ClickEvent() {
    }

    public ClickEvent(Url url, String userAgent) {
        this.url = url;
        this.userAgent = userAgent;
    }

    @PrePersist
    void onCreate() {
        this.clickedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Url getUrl() {
        return url;
    }

    public Instant getClickedAt() {
        return clickedAt;
    }

    public String getUserAgent() {
        return userAgent;
    }
}
