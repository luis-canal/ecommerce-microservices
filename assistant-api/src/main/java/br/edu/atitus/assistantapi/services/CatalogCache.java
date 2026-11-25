package br.edu.atitus.assistantapi.services;

import br.edu.atitus.assistantapi.clients.CatalogUnavailableException;
import br.edu.atitus.assistantapi.clients.ProductCatalogClient;
import br.edu.atitus.assistantapi.dtos.ProductSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Cache em memória do catálogo ativo (padrão: 60 s).
 * Se o product-api falhar, devolve a última cópia; sem cópia, devolve lista vazia.
 * Depois de uma falha, espera alguns segundos antes de tentar de novo, para que cada
 * busca não espere o timeout do product-api.
 */
@Component
public class CatalogCache {

    private static final Logger log = LoggerFactory.getLogger(CatalogCache.class);
    private static final Duration RETRY_AFTER_FAILURE = Duration.ofSeconds(10);

    private final ProductCatalogClient client;
    private final Clock clock;
    private final Duration ttl;

    private List<ProductSummary> products;
    private Instant loadedAt;
    private Instant failedAt;

    public CatalogCache(
            ProductCatalogClient client,
            Clock clock,
            @Value("${assistant.catalog.ttl:60s}") Duration ttl
    ) {
        this.client = client;
        this.clock = clock;
        this.ttl = ttl;
    }

    public synchronized Snapshot snapshot() {
        Instant now = clock.instant();
        if (products != null && loadedAt.plus(ttl).isAfter(now)) {
            return new Snapshot(products, true);
        }
        if (failedAt != null && failedAt.plus(RETRY_AFTER_FAILURE).isAfter(now)) {
            return stale();
        }
        try {
            products = client.fetchActiveProducts();
            loadedAt = now;
            failedAt = null;
            log.info("Catálogo do assistente atualizado: {} produtos ativos.", products.size());
            return new Snapshot(products, true);
        } catch (CatalogUnavailableException exception) {
            failedAt = now;
            log.warn("Catálogo indisponível no product-api; usando {}.",
                    products == null ? "lista vazia (sem cache)" : "o último cache");
            return stale();
        }
    }

    private Snapshot stale() {
        return products == null ? new Snapshot(List.of(), false) : new Snapshot(products, true);
    }

    /**
     * @param available false quando o product-api falhou e não existe cópia em cache.
     */
    public record Snapshot(List<ProductSummary> products, boolean available) {
    }
}
