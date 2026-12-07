package br.edu.atitus.assistantapi.services;

import br.edu.atitus.assistantapi.TestProducts;
import br.edu.atitus.assistantapi.clients.CatalogUnavailableException;
import br.edu.atitus.assistantapi.clients.ProductCatalogClient;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CatalogCacheTest {

    private final ProductCatalogClient client = mock(ProductCatalogClient.class);
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-24T12:00:00Z"));
    private final CatalogCache cache = new CatalogCache(client, clock, Duration.ofSeconds(60));

    @Test
    void reusesCatalogInsideTtlAndRefreshesAfterIt() {
        when(client.fetchActiveProducts()).thenReturn(TestProducts.catalog());

        cache.snapshot();
        clock.advance(Duration.ofSeconds(59));
        cache.snapshot();
        verify(client, times(1)).fetchActiveProducts();

        clock.advance(Duration.ofSeconds(2));
        cache.snapshot();
        verify(client, times(2)).fetchActiveProducts();
    }

    @Test
    void productApiDownUsesLastCache() {
        when(client.fetchActiveProducts())
                .thenReturn(TestProducts.catalog())
                .thenThrow(new CatalogUnavailableException("fora do ar", null));
        cache.snapshot();
        clock.advance(Duration.ofSeconds(61));

        CatalogCache.Snapshot snapshot = cache.snapshot();

        assertTrue(snapshot.available());
        assertEquals(4, snapshot.products().size());
    }

    @Test
    void productApiDownWithoutCacheReturnsEmptyAndWaitsBeforeRetrying() {
        when(client.fetchActiveProducts()).thenThrow(new CatalogUnavailableException("fora do ar", null));

        CatalogCache.Snapshot snapshot = cache.snapshot();
        cache.snapshot();

        assertFalse(snapshot.available());
        assertEquals(List.of(), snapshot.products());
        verify(client, times(1)).fetchActiveProducts();

        clock.advance(Duration.ofSeconds(11));
        cache.snapshot();
        verify(client, times(2)).fetchActiveProducts();
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
