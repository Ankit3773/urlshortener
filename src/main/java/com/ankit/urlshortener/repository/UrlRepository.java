package com.ankit.urlshortener.repository;

import com.ankit.urlshortener.entity.Url;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UrlRepository extends JpaRepository<Url, Long> {

    /** The hot path: resolve a short code to its row (on a cache miss). */
    Optional<Url> findByShortCode(String shortCode);

    /** Guard against handing out a code that already exists. */
    boolean existsByShortCode(String shortCode);

    /** List a user's links (navigating by FK without a mapped collection). */
    List<Url> findByUserId(Long userId);

    /**
     * Atomic, single-statement aggregate update used by the write-behind flusher.
     * Doing it as one UPDATE (not load-modify-save) avoids a read and any lost-update
     * race between the flush and concurrent edits.
     */
    @Modifying
    @Query("UPDATE Url u SET u.clickCount = u.clickCount + :delta WHERE u.shortCode = :shortCode")
    int incrementClickCount(@Param("shortCode") String shortCode, @Param("delta") long delta);
}
