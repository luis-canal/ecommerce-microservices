package br.edu.atitus.assistantapi.clients;

import java.util.List;

/**
 * O que o Gemini devolve: somente IDs (ainda não validados) e uma frase curta.
 */
public record GeminiSuggestion(List<Long> productIds, String reply) {

    public GeminiSuggestion {
        productIds = productIds == null ? List.of() : List.copyOf(productIds);
    }
}
