package com.ankit.urlshortener.repository;

import com.ankit.urlshortener.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Spring Data derives the SQL from the method names — no implementation needed.
 * JpaRepository already gives save/findById/findAll/delete/etc.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    /** Used at login to look the account up by its unique username. */
    Optional<User> findByUsername(String username);

    /** Used at registration to reject duplicate usernames cheaply. */
    boolean existsByUsername(String username);
}
