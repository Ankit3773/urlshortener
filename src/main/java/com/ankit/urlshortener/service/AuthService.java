package com.ankit.urlshortener.service;

import com.ankit.urlshortener.dto.AuthResponse;
import com.ankit.urlshortener.dto.LoginRequest;
import com.ankit.urlshortener.dto.RegisterRequest;
import com.ankit.urlshortener.entity.User;
import com.ankit.urlshortener.exception.DuplicateUsernameException;
import com.ankit.urlshortener.repository.UserRepository;
import com.ankit.urlshortener.security.JwtService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager,
                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    public void register(RegisterRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new DuplicateUsernameException(request.username());
        }
        // Store only the BCrypt hash, never the raw password.
        String hashedPassword = passwordEncoder.encode(request.password());
        userRepository.save(new User(request.username(), hashedPassword));
    }

    public AuthResponse login(LoginRequest request) {
        // Delegate credential verification to Spring Security: it loads the user via
        // CustomUserDetailsService and BCrypt-matches the password. Throws
        // BadCredentialsException on failure (handled -> 401).
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.username(), request.password()));

        // Credentials are good -> mint a token.
        String token = jwtService.generateToken(request.username());
        return new AuthResponse(token);
    }
}
