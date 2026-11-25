package br.edu.atitus.assistantapi.clients;

/**
 * O Gemini não pôde ser usado nesta busca. O assistente responde em modo degradado.
 * A mensagem nunca contém a chave da API nem o texto do usuário.
 */
public class GeminiUnavailableException extends RuntimeException {

    public enum Reason {
        MISSING_API_KEY,
        RATE_LIMITED,
        SERVER_ERROR,
        CLIENT_ERROR,
        TIMEOUT,
        NETWORK_ERROR,
        BLOCKED,
        INVALID_RESPONSE
    }

    private final Reason reason;

    public GeminiUnavailableException(Reason reason, String message) {
        this(reason, message, null);
    }

    public GeminiUnavailableException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
