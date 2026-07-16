package com.ankit.urlshortener.dto;

/**
 * Returned on successful login. The client sends this back as
 * "Authorization: Bearer &lt;token&gt;" on subsequent requests.
 */
public record AuthResponse(String token) {
}
