package com.ankit.urlshortener.config;

import com.ankit.urlshortener.security.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // Stateless JWT API uses no session cookie, so CSRF tokens are irrelevant.
                .csrf(AbstractHttpConfigurer::disable)
                // Never create an HttpSession; identity comes from the token each request.
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/**").permitAll()   // register + login are public
                        .requestMatchers("/actuator/health").permitAll()
                        // Frontend entry points: root and the /app paths redirect to
                        // /app/index.html (see RootRedirectController). Public so the demo
                        // client loads without a token, same as the static assets below.
                        .requestMatchers(HttpMethod.GET, "/", "/app", "/app/").permitAll()
                        // Static demo client (single HTML file). Served under /app/ so it
                        // can never collide with the single-segment /{shortCode} matcher.
                        .requestMatchers(HttpMethod.GET, "/app/**").permitAll()
                        // Public redirect: GET /{shortCode}. Single-segment only, so it
                        // never shadows /api/** or /actuator/** (those are multi-segment).
                        .requestMatchers(HttpMethod.GET, "/{shortCode}").permitAll()
                        .anyRequest().authenticated())                 // everything else needs a token
                // Without this, a request with no token falls back to Spring's default
                // 403 entry point. We want 401 (unauthenticated) vs 403 (authenticated
                // but forbidden), so we send 401 explicitly for missing/invalid auth.
                .exceptionHandling(ex -> ex.authenticationEntryPoint(
                        (request, response, authException) ->
                                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Authentication required")))
                // Authenticate from the JWT before Spring's form/login filter would run.
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /** BCrypt: adaptive, salted hashing. Used to hash on register and verify on login. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Exposes the AuthenticationManager so AuthService can delegate credential
     * checks to it. Backed by the auto-configured DaoAuthenticationProvider
     * (our UserDetailsService + the PasswordEncoder bean above).
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
