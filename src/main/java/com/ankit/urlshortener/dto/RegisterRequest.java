package com.ankit.urlshortener.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Registration payload. A record gives us an immutable, boilerplate-free DTO;
 * the annotations are checked by @Valid in the controller before we touch the DB.
 */
public record RegisterRequest(

        @NotBlank
        @Size(min = 3, max = 50)
        String username,

        // 72 is BCrypt's max significant input length, so we cap there.
        @NotBlank
        @Size(min = 6, max = 72)
        String password) {
}
