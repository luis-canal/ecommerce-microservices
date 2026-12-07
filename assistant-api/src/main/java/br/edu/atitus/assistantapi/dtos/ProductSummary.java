package br.edu.atitus.assistantapi.dtos;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.List;

/**
 * Resumo de produto no mesmo formato dos itens de {@code content} em GET /products do product-api.
 * O assistente devolve estes objetos como vieram do catálogo; o modelo de IA nunca os gera.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProductSummary(
        Long id,
        String name,
        String brand,
        String model,
        String description,
        String currency,
        BigDecimal price,
        String image,
        List<ProductImage> images,
        Long subcategoryId,
        String subcategoryName,
        Long categoryId,
        String categoryName,
        String productType,
        boolean active,
        String environment,
        String promotionMessage,
        String targetCurrency,
        BigDecimal convertedPrice,
        // Nulos quando o product-api não conseguiu consultar o estoque.
        Long availableQuantity,
        Boolean inStock
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProductImage(Long id, String url, boolean isPrimary, int position) {
    }
}
