package br.edu.atitus.assistantapi.controllers;

import br.edu.atitus.assistantapi.dtos.SearchRequest;
import br.edu.atitus.assistantapi.dtos.SearchResponse;
import br.edu.atitus.assistantapi.services.AssistantService;
import br.edu.atitus.assistantapi.services.UserRateLimiter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/ws/assistant")
public class AssistantController {

    static final int MAX_MESSAGE_LENGTH = 300;

    private final AssistantService assistantService;
    private final UserRateLimiter rateLimiter;

    public AssistantController(AssistantService assistantService, UserRateLimiter rateLimiter) {
        this.assistantService = assistantService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/search")
    public ResponseEntity<SearchResponse> search(
            @RequestBody(required = false) SearchRequest request,
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-User-Type") Integer userType
    ) {
        requireCustomer(userType);
        String message = cleanMessage(request == null ? null : request.message());
        rateLimiter.acquire(userId);
        return ResponseEntity.ok(assistantService.search(message));
    }

    /**
     * Remove caracteres de controle e espaços repetidos. O limite vale para o texto já limpo.
     */
    static String cleanMessage(String raw) {
        String message = raw == null ? "" : raw.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").strip();
        if (message.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A mensagem de busca é obrigatória.");
        }
        if (message.codePointCount(0, message.length()) > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A mensagem de busca deve ter no máximo " + MAX_MESSAGE_LENGTH + " caracteres.");
        }
        return message;
    }

    private static void requireCustomer(Integer userType) {
        if (userType == null || userType != 1) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Somente clientes podem usar o assistente de busca.");
        }
    }
}
