package com.ankit.urlshortener.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Enables the two background mechanisms analytics relies on:
 *   - @EnableAsync       -> @Async methods run off the request thread
 *   - @EnableScheduling  -> @Scheduled flusher runs periodically
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    /**
     * Dedicated, BOUNDED pool for fire-and-forget click persistence.
     * Bounded on purpose: an unbounded pool under a traffic spike would exhaust
     * threads and memory. CallerRunsPolicy is backpressure — if the queue fills,
     * the request thread does the insert itself rather than silently dropping a click.
     */
    @Bean("clickExecutor")
    public Executor clickExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(5);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("click-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
