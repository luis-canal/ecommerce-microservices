package br.edu.atitus.assistantapi.services;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserRateLimiterTest {

    private final CatalogCacheTest.MutableClock clock = new CatalogCacheTest.MutableClock(Instant.parse("2026-11-24T12:00:00Z"));
    private final UserRateLimiter limiter = new UserRateLimiter(clock, 10, Duration.ofSeconds(60));

    @Test
    void allowsTenPerMinuteThenRejectsUntilTheWindowMoves() {
        for (int i = 0; i < 10; i++) {
            limiter.acquire(7L);
            clock.advance(Duration.ofSeconds(1));
        }

        RateLimitExceededException exception = assertThrows(RateLimitExceededException.class, () -> limiter.acquire(7L));
        assertEquals(50, exception.retryAfterSeconds());

        clock.advance(Duration.ofSeconds(50));
        assertDoesNotThrow(() -> limiter.acquire(7L));
    }

    @Test
    void usersHaveSeparateLimits() {
        for (int i = 0; i < 10; i++) {
            limiter.acquire(1L);
        }

        assertThrows(RateLimitExceededException.class, () -> limiter.acquire(1L));
        assertDoesNotThrow(() -> limiter.acquire(2L));
    }
}
