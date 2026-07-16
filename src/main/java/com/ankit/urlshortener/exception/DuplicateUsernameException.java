package com.ankit.urlshortener.exception;

/** Thrown when registration is attempted with a username that already exists. */
public class DuplicateUsernameException extends RuntimeException {

    public DuplicateUsernameException(String username) {
        super("Username already taken: " + username);
    }
}
