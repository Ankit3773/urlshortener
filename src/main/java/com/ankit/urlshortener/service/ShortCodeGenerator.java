package com.ankit.urlshortener.service;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * Produces random base62 short codes.
 *
 * - base62 = [A-Z a-z 0-9], URL-safe and case-sensitive.
 * - length 7 gives 62^7 ≈ 3.5 trillion possibilities, so random collisions are
 *   vanishingly rare until we have billions of URLs.
 * - SecureRandom (not Random) because the whole point of choosing random over a
 *   sequential id is unpredictability — a weak PRNG would let codes be guessed.
 */
@Component
public class ShortCodeGenerator {

    private static final String ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final int CODE_LENGTH = 7;

    private final SecureRandom random = new SecureRandom();

    public String generate() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
