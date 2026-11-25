package br.edu.atitus.assistantapi.dtos;

import java.util.List;

/**
 * Resposta da busca. {@code degraded = true} indica que o Gemini não respondeu (ou o catálogo
 * estava indisponível) e que {@code products} veio da busca simples por palavras.
 */
public record SearchResponse(String reply, List<ProductSummary> products, boolean degraded) {

    public SearchResponse {
        products = products == null ? List.of() : List.copyOf(products);
    }
}
