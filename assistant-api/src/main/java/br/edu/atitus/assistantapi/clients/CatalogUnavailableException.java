package br.edu.atitus.assistantapi.clients;

/**
 * O product-api não respondeu ou respondeu com erro ao listar o catálogo.
 */
public class CatalogUnavailableException extends RuntimeException {

    public CatalogUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
