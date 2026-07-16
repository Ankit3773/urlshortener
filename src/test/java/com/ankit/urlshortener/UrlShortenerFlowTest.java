package com.ankit.urlshortener;

import com.ankit.urlshortener.dto.AuthResponse;
import com.ankit.urlshortener.dto.CreateUrlRequest;
import com.ankit.urlshortener.dto.LoginRequest;
import com.ankit.urlshortener.dto.RegisterRequest;
import com.ankit.urlshortener.dto.UrlResponse;
import com.ankit.urlshortener.entity.ClickEvent;
import com.ankit.urlshortener.entity.Url;
import com.ankit.urlshortener.repository.ClickEventRepository;
import com.ankit.urlshortener.repository.UrlRepository;
import com.ankit.urlshortener.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Full end-to-end flow tests. Unlike the @DataJpaTest slice, this boots the WHOLE
 * application on a random port and drives it over real HTTP with a TestRestTemplate,
 * so the security filter chain, JWT auth, controllers, services, Redis cache and the
 * Postgres source of truth all participate — exactly what runs in production.
 *
 * Requires a local Postgres AND Redis (same as the app itself), which is deliberate:
 * we test against the real infrastructure, not in-memory fakes. TestRestTemplate does
 * not follow redirects, which is what lets us assert the 302 on the redirect endpoint.
 *
 * Because a real server runs on its own thread, the test cannot roll back its writes,
 * so each test uses a unique (UUID) username and we clean up explicitly in @AfterEach.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UrlShortenerFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UrlRepository urlRepository;

    @Autowired
    private ClickEventRepository clickEventRepository;

    @Autowired
    private TransactionTemplate txTemplate;

    /** Usernames created during a test, removed afterwards so reruns stay clean. */
    private final List<String> createdUsers = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        txTemplate.executeWithoutResult(status -> {
            for (String username : createdUsers) {
                userRepository.findByUsername(username).ifPresent(user -> {
                    urlRepository.findByUserId(user.getId()).forEach(url -> {
                        clickEventRepository.deleteByUrlId(url.getId());
                        urlRepository.delete(url);
                    });
                    userRepository.delete(user);
                });
            }
        });
        createdUsers.clear();
    }

    @Test
    void registersLogsInAndAccessesProtectedEndpoint() {
        String username = uniqueUsername();
        register(username, "password123");

        String token = login(username, "password123");
        assertThat(token).isNotBlank();

        // No token -> 401 (our custom entry point), not 403.
        ResponseEntity<String> noToken = rest.exchange(
                "/api/me", HttpMethod.GET, new HttpEntity<>(new HttpHeaders()), String.class);
        assertThat(noToken.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // With token -> 200, and the principal is the user we registered.
        ResponseEntity<Map> me = rest.exchange(
                "/api/me", HttpMethod.GET, new HttpEntity<>(bearer(token)), Map.class);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody()).containsEntry("username", username);
    }

    @Test
    void createsShortUrlThenRedirectsToOriginal() {
        String username = uniqueUsername();
        register(username, "password123");
        String token = login(username, "password123");

        String original = "https://example.com/some/very/long/path?x=1";
        UrlResponse created = createUrl(token, original);
        assertThat(created.shortCode()).isNotBlank();
        assertThat(created.originalUrl()).isEqualTo(original);

        // Public redirect: 302 FOUND with the original URL in Location, no auth needed.
        ResponseEntity<Void> redirect = rest.exchange(
                "/" + created.shortCode(), HttpMethod.GET, HttpEntity.EMPTY, Void.class);
        assertThat(redirect.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(redirect.getHeaders().getLocation()).hasToString(original);

        // Stats endpoint is owner-only and returns the live view.
        ResponseEntity<Map> stats = rest.exchange(
                "/api/urls/" + created.shortCode() + "/stats",
                HttpMethod.GET, new HttpEntity<>(bearer(token)), Map.class);
        assertThat(stats.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stats.getBody()).containsEntry("originalUrl", original);

        // Unknown code -> 404.
        ResponseEntity<Void> missing = rest.exchange(
                "/doesNotExist", HttpMethod.GET, HttpEntity.EMPTY, Void.class);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void deleteIsOwnerOnlyAndCascadesToClickEvents() {
        String owner = uniqueUsername();
        register(owner, "password123");
        String ownerToken = login(owner, "password123");

        String attacker = uniqueUsername();
        register(attacker, "password123");
        String attackerToken = login(attacker, "password123");

        UrlResponse url = createUrl(ownerToken, "https://example.org");

        // Give the URL a click event, so the delete must cascade past the FK.
        seedClickEvent(url.shortCode());

        // A different user cannot delete it -> 403, and it survives.
        ResponseEntity<String> forbidden = rest.exchange(
                "/api/urls/" + url.shortCode(), HttpMethod.DELETE,
                new HttpEntity<>(bearer(attackerToken)), String.class);
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(urlRepository.findByShortCode(url.shortCode())).isPresent();

        // The owner can: 204, even though a child click_event exists (cascade fix).
        ResponseEntity<Void> deleted = rest.exchange(
                "/api/urls/" + url.shortCode(), HttpMethod.DELETE,
                new HttpEntity<>(bearer(ownerToken)), Void.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(urlRepository.findByShortCode(url.shortCode())).isEmpty();

        // And the cache was evicted: the public redirect now 404s.
        ResponseEntity<Void> afterDelete = rest.exchange(
                "/" + url.shortCode(), HttpMethod.GET, HttpEntity.EMPTY, Void.class);
        assertThat(afterDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // ---- helpers ---------------------------------------------------------------

    private String uniqueUsername() {
        String username = "it_" + UUID.randomUUID().toString().substring(0, 8);
        createdUsers.add(username);
        return username;
    }

    private void register(String username, String password) {
        ResponseEntity<Void> response = rest.postForEntity(
                "/api/auth/register", new RegisterRequest(username, password), Void.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private String login(String username, String password) {
        ResponseEntity<AuthResponse> response = rest.postForEntity(
                "/api/auth/login", new LoginRequest(username, password), AuthResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().token();
    }

    private UrlResponse createUrl(String token, String originalUrl) {
        HttpEntity<CreateUrlRequest> request =
                new HttpEntity<>(new CreateUrlRequest(originalUrl), bearer(token));
        ResponseEntity<UrlResponse> response =
                rest.postForEntity("/api/urls", request, UrlResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    /** Inserts a click_event row directly so the cascade-on-delete path is exercised. */
    private void seedClickEvent(String shortCode) {
        txTemplate.executeWithoutResult(status -> {
            Url url = urlRepository.findByShortCode(shortCode).orElseThrow();
            clickEventRepository.save(new ClickEvent(url, "integration-test-agent"));
        });
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }
}
