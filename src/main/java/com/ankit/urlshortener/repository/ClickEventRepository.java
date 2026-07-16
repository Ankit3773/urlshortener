package com.ankit.urlshortener.repository;

import com.ankit.urlshortener.entity.ClickEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ClickEventRepository extends JpaRepository<ClickEvent, Long> {

    /** The "recent clicks" feed for the stats endpoint: newest first, capped at 20. */
    List<ClickEvent> findTop20ByUrlIdOrderByClickedAtDesc(Long urlId);

    /**
     * Bulk-delete every click event belonging to a URL, in one SQL statement.
     *
     * Used when an owner deletes a short URL. We deliberately did NOT map a
     * @OneToMany collection on Url (to avoid ever loading thousands of clicks into
     * memory), so there is no JPA cascade or orphanRemoval to clean these up. The
     * click_events.url_id foreign key is NOT NULL, so deleting a parent that still
     * has children would fail with a constraint violation — we therefore delete the
     * children explicitly first. A @Modifying bulk DELETE does it in a single
     * round trip without hydrating any entities (no N+1).
     */
    @Modifying
    @Query("DELETE FROM ClickEvent c WHERE c.url.id = :urlId")
    int deleteByUrlId(@Param("urlId") Long urlId);
}
