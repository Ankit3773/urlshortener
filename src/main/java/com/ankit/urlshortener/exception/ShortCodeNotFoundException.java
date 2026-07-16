package com.ankit.urlshortener.exception;

/** Thrown when a short code does not resolve to any stored URL. Maps to HTTP 404. */
public class ShortCodeNotFoundException extends RuntimeException {

    public ShortCodeNotFoundException(String shortCode) {
        super("No URL found for short code: " + shortCode);
    }
}
