package br.edu.atitus.assistantapi.dtos;

/**
 * Corpo de POST /ws/assistant/search. A mensagem é tratada somente como texto de busca.
 */
public record SearchRequest(String message) {
}
