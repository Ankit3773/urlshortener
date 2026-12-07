package com.ankit.urlshortener.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * Redirects the application's front-door paths to the static demo client at
 * /app/index.html. The client file lives one folder below the static root
 * (classpath:/static/app/index.html), so Spring Boot's welcome-page handling does
 * not serve it at "/", and nothing is served at "/app" or "/app/" out of the box.
 *
 * Why a controller and NOT a WebMvcConfigurer view controller: the public short-link
 * endpoint is GET /{shortCode} (see {@link RedirectController}). View controllers are
 * registered in a handler mapping that sits BEHIND the annotated-controller mapping,
 * so a view controller for "/app" would be shadowed — GET /app would match
 * /{shortCode} first (shortCode="app") and 404. Declaring these mappings on a
 * controller puts them in the SAME handler mapping as /{shortCode}, where Spring picks
 * the most specific pattern: the literal "/app" beats the variable "/{shortCode}", so
 * /app redirects correctly. ("/" and "/app/" are not matched by /{shortCode} at all.)
 *
 * 302 (FOUND), mirroring RedirectController, rather than a cacheable 301.
 */
@RestController
public class RootRedirectController {

    private static final URI CLIENT = URI.create("/app/index.html");

    @GetMapping({"/", "/app", "/app/"})
    public ResponseEntity<Void> toClient() {
        return ResponseEntity.status(HttpStatus.FOUND).location(CLIENT).build();
    }
}
