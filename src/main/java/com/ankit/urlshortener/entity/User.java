package com.ankit.urlshortener.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * An account that owns shortened URLs.
 *
 * Table is named "users" (not "user") because USER is a reserved keyword in
 * PostgreSQL — mapping it to the literal "user" would force quoting everywhere.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    /** BCrypt hash — never the plaintext password. 60 chars today; 100 leaves headroom. */
    @Column(nullable = false, length = 100)
    private String password;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** JPA requires a no-arg constructor; kept protected so app code uses the real one. */
    protected User() {
    }

    public User(String username, String password) {
        this.username = username;
        this.password = password;
    }

    /** Lifecycle hook: stamp creation time in UTC just before the INSERT. */
    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
