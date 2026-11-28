package br.edu.atitus.productapi.servicesimpl;

import br.edu.atitus.productapi.clients.InventoryClient;
import br.edu.atitus.productapi.dtos.InventoryAvailability;
import br.edu.atitus.productapi.dtos.InventoryLookupRequest;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(
        classes = InventoryClientServiceResilienceTest.TestApplication.class,
        properties = {
                "spring.config.import=",
                "spring.main.web-application-type=none",
                "inventory.security.service-token=service-token",
                "resilience4j.retry.instances.inventory-api.max-attempts=3",
                "resilience4j.retry.instances.inventory-api.wait-duration=5ms",
                "resilience4j.retry.instances.inventory-api.ignore-exceptions[0]=io.github.resilience4j.circuitbreaker.CallNotPermittedException",
                "resilience4j.retry.retry-aspect-order=100",
                "resilience4j.circuitbreaker.instances.inventory-api.sliding-window-type=COUNT_BASED",
                "resilience4j.circuitbreaker.instances.inventory-api.sliding-window-size=5",
                "resilience4j.circuitbreaker.instances.inventory-api.minimum-number-of-calls=5",
                "resilience4j.circuitbreaker.instances.inventory-api.failure-rate-threshold=50",
                "resilience4j.circuitbreaker.instances.inventory-api.wait-duration-in-open-state=30s",
                "resilience4j.circuitbreaker.circuit-breaker-aspect-order=101"
        }
)
class InventoryClientServiceResilienceTest {

    private static final InventoryLookupRequest REQUEST = new InventoryLookupRequest(List.of(1L, 2L));

    @Autowired
    private InventoryClientService service;

    @Autowired
    private InventoryClient inventoryClient;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @BeforeEach
    void resetState() {
        circuitBreakerRegistry.circuitBreaker("inventory-api").reset();
        reset(inventoryClient);
    }

    @Test
    void sendsServiceTokenAndDoesNotCacheAvailability() {
        when(inventoryClient.lookupAvailability("service-token", REQUEST))
                .thenReturn(List.of(new InventoryAvailability(1L, 3L)))
                .thenReturn(List.of(new InventoryAvailability(1L, 0L)));

        assertEquals(Map.of(1L, 3L), service.findAvailability(List.of(1L, 2L)));
        assertEquals(Map.of(1L, 0L), service.findAvailability(List.of(1L, 2L)));

        verify(inventoryClient, times(2)).lookupAvailability("service-token", REQUEST);
    }

    @Test
    void retriesTransientFailureUpToConfiguredAttemptLimit() {
        when(inventoryClient.getInStock("service-token"))
                .thenThrow(new IllegalStateException("temporary failure"))
                .thenThrow(new IllegalStateException("temporary failure"))
                .thenReturn(List.of(new InventoryAvailability(1L, 2L)));

        assertEquals(Map.of(1L, 2L), service.findInStock());

        verify(inventoryClient, times(3)).getInStock("service-token");
    }

    @Test
    void treatsIncompleteResponseAsFailure() {
        when(inventoryClient.lookupAvailability("service-token", REQUEST))
                .thenReturn(List.of(new InventoryAvailability(1L, null)));

        assertThrows(IllegalStateException.class, () -> service.findAvailability(List.of(1L, 2L)));
    }

    @Test
    void opensCircuitAfterFailureWindowAndRejectsFurtherCalls() {
        when(inventoryClient.lookupAvailability("service-token", REQUEST))
                .thenThrow(new IllegalStateException("inventory down"));

        assertThrows(RuntimeException.class, () -> service.findAvailability(List.of(1L, 2L)));
        assertThrows(RuntimeException.class, () -> service.findAvailability(List.of(1L, 2L)));
        assertEquals("OPEN", circuitBreakerRegistry.circuitBreaker("inventory-api").getState().name());

        assertThrows(CallNotPermittedException.class, () -> service.findAvailability(List.of(1L, 2L)));
        // As duas consultas compartilham o mesmo circuito.
        assertThrows(CallNotPermittedException.class, () -> service.findInStock());
        verify(inventoryClient, times(5)).lookupAvailability("service-token", REQUEST);
        verify(inventoryClient, times(0)).getInStock("service-token");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import(InventoryClientService.class)
    static class TestApplication {
        @Bean
        InventoryClient inventoryClient() {
            return mock(InventoryClient.class);
        }
    }
}
