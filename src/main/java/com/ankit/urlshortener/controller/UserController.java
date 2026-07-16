package com.ankit.urlshortener.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * A minimal protected endpoint used to prove auth end-to-end: it requires a valid
 * token and simply echoes back who you are. @AuthenticationPrincipal pulls the
 * UserDetails our JWT filter placed in the SecurityContext.
 */
@RestController
@RequestMapping("/api")
public class UserController {

    @GetMapping("/me")
    public Map<String, String> me(@AuthenticationPrincipal UserDetails principal) {
        return Map.of("username", principal.getUsername());
    }
}
