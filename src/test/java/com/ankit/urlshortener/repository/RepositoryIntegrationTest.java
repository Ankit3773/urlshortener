package com.ankit.urlshortener.repository;

import com.ankit.urlshortener.entity.ClickEvent;
import com.ankit.urlshortener.entity.Url;
import com.ankit.urlshortener.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @DataJpaTest spins up only the JPA slice (entities + repositories), wraps each
 * test in a transaction, and rolls it back afterwards — so these inserts never
 * pollute the real database.
 *
 * Replace.NONE tells Spring NOT to swap in an in-memory H2; we test against the
 * actual PostgreSQL configured in application.yml, which is the whole point —
 * it proves our mappings work on the real database, reserved words and all.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class RepositoryIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UrlRepository urlRepository;

    @Autowired
    private ClickEventRepository clickEventRepository;

    @Test
    void savesAndReadsUserByUsername() {
        userRepository.save(new User("alice", "hashed-pw"));

        Optional<User> found = userRepository.findByUsername("alice");

        assertThat(found).isPresent();
        assertThat(found.get().getId()).isNotNull();          // IDENTITY assigned a PK
        assertThat(found.get().getCreatedAt()).isNotNull();   // @PrePersist stamped the time
        assertThat(userRepository.existsByUsername("alice")).isTrue();
        assertThat(userRepository.existsByUsername("ghost")).isFalse();
    }

    @Test
    void savesUrlLinkedToUserAndReadsByShortCode() {
        User owner = userRepository.save(new User("bob", "hashed-pw"));
        urlRepository.save(new Url("aZ3kP9", "https://example.com/some/long/path", owner));

        Optional<Url> found = urlRepository.findByShortCode("aZ3kP9");

        assertThat(found).isPresent();
        assertThat(found.get().getOriginalUrl()).isEqualTo("https://example.com/some/long/path");
        assertThat(found.get().getClickCount()).isZero();            // default
        assertThat(found.get().getUser().getUsername()).isEqualTo("bob"); // 1—* relationship resolves
        assertThat(urlRepository.findByUserId(owner.getId())).hasSize(1);
    }

    @Test
    void savesClickEventsAndReadsRecentFirst() {
        User owner = userRepository.save(new User("carol", "hashed-pw"));
        Url url = urlRepository.save(new Url("Bb7xQ2", "https://example.org", owner));

        clickEventRepository.save(new ClickEvent(url, "curl/8.0"));
        clickEventRepository.save(new ClickEvent(url, "Mozilla/5.0"));

        List<ClickEvent> recent = clickEventRepository.findTop20ByUrlIdOrderByClickedAtDesc(url.getId());

        assertThat(recent).hasSize(2);
        assertThat(recent.get(0).getUrl().getShortCode()).isEqualTo("Bb7xQ2"); // 1—* relationship resolves
        assertThat(recent.get(0).getClickedAt()).isNotNull();
    }
}
