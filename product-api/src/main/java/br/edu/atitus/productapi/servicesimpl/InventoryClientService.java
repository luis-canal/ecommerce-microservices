package br.edu.atitus.productapi.servicesimpl;

import br.edu.atitus.productapi.clients.InventoryClient;
import br.edu.atitus.productapi.dtos.InventoryAvailability;
import br.edu.atitus.productapi.dtos.InventoryLookupRequest;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Consultas de disponibilidade no inventory-api, sempre em lote. Sem cache: o saldo muda a
 * cada reserva e um valor antigo mostraria produto esgotado como disponível.
 */
@Service
public class InventoryClientService {

    private final InventoryClient inventoryClient;
    private final String serviceToken;

    public InventoryClientService(
            InventoryClient inventoryClient,
            @Value("${inventory.security.service-token:}") String serviceToken
    ) {
        this.inventoryClient = inventoryClient;
        this.serviceToken = serviceToken;
    }

    /** Quantidade disponível por produto. Produtos sem registro de estoque não aparecem no mapa. */
    @Retry(name = "inventory-api")
    @CircuitBreaker(name = "inventory-api")
    public Map<Long, Long> findAvailability(List<Long> productIds) {
        return toQuantityByProduct(
                inventoryClient.lookupAvailability(serviceToken, new InventoryLookupRequest(productIds))
        );
    }

    /** Quantidade disponível de todos os produtos com pelo menos uma unidade disponível. */
    @Retry(name = "inventory-api")
    @CircuitBreaker(name = "inventory-api")
    public Map<Long, Long> findInStock() {
        return toQuantityByProduct(inventoryClient.getInStock(serviceToken));
    }

    private Map<Long, Long> toQuantityByProduct(List<InventoryAvailability> response) {
        if (response == null || response.stream().anyMatch(item -> item == null
                || item.productId() == null || item.availableQuantity() == null)) {
            throw new IllegalStateException("O inventory-api retornou dados incompletos para a disponibilidade.");
        }
        return response.stream().collect(Collectors.toUnmodifiableMap(
                InventoryAvailability::productId,
                InventoryAvailability::availableQuantity
        ));
    }
}
