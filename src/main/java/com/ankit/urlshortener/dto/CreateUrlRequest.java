package com.ankit.urlshortener.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

/**
 * Request body for creating a short URL.
 * @URL rejects malformed input; @Size mirrors the column limit so we fail fast
 * with a 400 instead of a database error.
 */
public record CreateUrlRequest(

        @NotBlank
        @Size(max = 2048)
        @URL
        String originalUrl) {
}
