package br.edu.atitus.productapi.dtos;

import br.edu.atitus.productapi.enums.ProductStatusFilter;

import java.math.BigDecimal;
import java.util.Set;

/**
 * inStockOnly é o pedido do cliente; productIds é a restrição já resolvida no inventory-api
 * que o repositório aplica (null = sem restrição; vazio = nenhum produto).
 */
public record ProductSearchCriteria(
        String name,
        Long categoryId,
        Long subcategoryId,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        ProductStatusFilter status,
        boolean inStockOnly,
        Set<Long> productIds
) {
    public ProductSearchCriteria {
        if (status == null) {
            status = ProductStatusFilter.ACTIVE;
        }
    }

    public ProductSearchCriteria(
            String name,
            Long categoryId,
            Long subcategoryId,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            ProductStatusFilter status
    ) {
        this(name, categoryId, subcategoryId, minPrice, maxPrice, status, false, null);
    }

    /** Sem status explícito, a busca considera somente produtos ativos (comportamento do catálogo público). */
    public ProductSearchCriteria(
            String name,
            Long categoryId,
            Long subcategoryId,
            BigDecimal minPrice,
            BigDecimal maxPrice
    ) {
        this(name, categoryId, subcategoryId, minPrice, maxPrice, ProductStatusFilter.ACTIVE);
    }

    public ProductSearchCriteria restrictedTo(Set<Long> ids) {
        return new ProductSearchCriteria(
                name, categoryId, subcategoryId, minPrice, maxPrice, status, inStockOnly, ids
        );
    }
}
