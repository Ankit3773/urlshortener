package com.ankit.urlshortener;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-layer behaviour for the root/frontend entry points and the public/protected
 * boundary. Boots the full application (MOCK servlet environment) so the real
 * security filter chain and MVC handler mappings participate, then drives requests
 * with MockMvc. No token is ever sent, which is exactly how we assert the
 * public endpoints stay reachable and the protected ones return 401.
 *
 * Uses the full context (not a slice) to match the project's existing test style and
 * because the unknown-short-code case exercises the real redirect controller, which
 * needs the Postgres/Redis-backed services wired in.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class RootRedirectMvcTest {

    @Autowired
    private MockMvc mockMvc;

    /** GET / -> 3xx to the demo client, no authentication required. */
    @Test
    void rootRedirectsToAppIndexWithoutAuth() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/app/index.html"));
    }

    /** GET /app -> 3xx to the demo client, no authentication required. */
    @Test
    void appRedirectsToAppIndexWithoutAuth() throws Exception {
        mockMvc.perform(get("/app"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/app/index.html"));
    }

    /** GET /app/ -> 3xx to the demo client, no authentication required. */
    @Test
    void appTrailingSlashRedirectsToAppIndexWithoutAuth() throws Exception {
        mockMvc.perform(get("/app/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/app/index.html"));
    }

    /** The real client file is served (static resource), still public. */
    @Test
    void appIndexHtmlIsServedWithoutAuth() throws Exception {
        mockMvc.perform(get("/app/index.html"))
                .andExpect(status().isOk());
    }

    /** A protected API path with no token -> 401 (custom entry point), not 403/404. */
    @Test
    void protectedApiWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/urls"))
                .andExpect(status().isUnauthorized());
    }

    /** An unknown single-segment path is treated as a short code -> 404. */
    @Test
    void unknownShortCodeIsNotFound() throws Exception {
        mockMvc.perform(get("/someunknowncode"))
                .andExpect(status().isNotFound());
    }
}
