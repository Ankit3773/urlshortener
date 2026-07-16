package com.ankit.urlshortener;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the URL Shortener API.
 *
 * @SpringBootApplication bundles three annotations:
 *   - @Configuration:      this class can define beans
 *   - @EnableAutoConfiguration: Spring Boot wires beans based on the classpath
 *                          (e.g. seeing the Postgres driver + JPA -> configures a DataSource;
 *                           seeing Redis starter -> configures a connection factory)
 *   - @ComponentScan:      scans this package and sub-packages for @Component/@Service/etc.
 */
@SpringBootApplication
public class UrlShortenerApplication {

    public static void main(String[] args) {
        SpringApplication.run(UrlShortenerApplication.class, args);
    }
}
