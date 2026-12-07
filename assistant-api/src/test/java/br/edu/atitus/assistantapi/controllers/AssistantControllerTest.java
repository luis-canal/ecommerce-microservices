package br.edu.atitus.assistantapi.controllers;

import br.edu.atitus.assistantapi.TestProducts;
import br.edu.atitus.assistantapi.clients.GeminiClient;
import br.edu.atitus.assistantapi.clients.GeminiSuggestion;
import br.edu.atitus.assistantapi.clients.GeminiUnavailableException;
import br.edu.atitus.assistantapi.services.AssistantService;
import br.edu.atitus.assistantapi.services.CatalogCache;
import br.edu.atitus.assistantapi.services.UserRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class AssistantControllerTest {

    private final CatalogCache cache = mock(CatalogCache.class);
    private final GeminiClient gemini = mock(GeminiClient.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        UserRateLimiter rateLimiter = new UserRateLimiter(Clock.systemUTC(), 10, Duration.ofSeconds(60));
        mockMvc = standaloneSetup(new AssistantController(new AssistantService(cache, gemini), rateLimiter))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
        when(cache.snapshot()).thenReturn(new CatalogCache.Snapshot(TestProducts.catalog(), true));
    }

    private static MockHttpServletRequestBuilder search(String json) {
        return post("/ws/assistant/search")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .header("X-User-Id", 42L)
                .header("X-User-Type", 1);
    }

    @Test
    void returnsReplyAndProductsInTheProductListFormat() throws Exception {
        when(gemini.suggest(anyString(), any()))
                .thenReturn(new GeminiSuggestion(List.of(1L, 777L), "Bah, essa erva é das boas, tchê!"));

        mockMvc.perform(search("{\"message\":\"quero uma erva mate pura folha\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Bah, essa erva é das boas, tchê!"))
                .andExpect(jsonPath("$.degraded").value(false))
                .andExpect(jsonPath("$.products.length()").value(1))
                .andExpect(jsonPath("$.products[0].id").value(1))
                .andExpect(jsonPath("$.products[0].name").value("Erva-mate pura folha 1 kg"))
                .andExpect(jsonPath("$.products[0].categoryName").value("Erva-mate"))
                .andExpect(jsonPath("$.products[0].convertedPrice").value(50.0))
                .andExpect(jsonPath("$.products[0].images").isArray())
                .andExpect(jsonPath("$.products[0].active").value(true));
    }

    @Test
    void geminiRateLimitGivesDegradedOk() throws Exception {
        when(gemini.suggest(anyString(), any())).thenThrow(
                new GeminiUnavailableException(GeminiUnavailableException.Reason.RATE_LIMITED, "429"));

        mockMvc.perform(search("{\"message\":\"cuia de porongo\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.degraded").value(true))
                .andExpect(jsonPath("$.reply").value(startsWith("Bah, tô recuperando o fôlego")))
                .andExpect(jsonPath("$.products[0].id").value(2));
    }

    @Test
    void emptyMessageIsRejected() throws Exception {
        mockMvc.perform(search("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string("A mensagem de busca é obrigatória."));
        mockMvc.perform(search("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(gemini);
    }

    @Test
    void missingBodyIsRejected() throws Exception {
        mockMvc.perform(post("/ws/assistant/search")
                        .header("X-User-Id", 42L)
                        .header("X-User-Type", 1))
                .andExpect(status().isBadRequest());
    }

    @Test
    void longMessageIsRejected() throws Exception {
        mockMvc.perform(search("{\"message\":\"" + "a".repeat(301) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string("A mensagem de busca deve ter no máximo 300 caracteres."));
        verifyNoInteractions(gemini);
    }

    @Test
    void messageWithExactlyTheLimitIsAccepted() throws Exception {
        when(gemini.suggest(anyString(), any())).thenReturn(new GeminiSuggestion(List.of(), "Bah, nada, tchê."));

        mockMvc.perform(search("{\"message\":\"" + "é".repeat(300) + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void adminIsForbidden() throws Exception {
        mockMvc.perform(post("/ws/assistant/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"cuia\"}")
                        .header("X-User-Id", 1L)
                        .header("X-User-Type", 0))
                .andExpect(status().isForbidden());
    }

    @Test
    void eleventhRequestInAMinuteIsRateLimited() throws Exception {
        when(gemini.suggest(anyString(), any())).thenReturn(new GeminiSuggestion(List.of(2L), "Bah, cuia boa!"));

        for (int i = 0; i < 10; i++) {
            mockMvc.perform(search("{\"message\":\"cuia\"}")).andExpect(status().isOk());
        }
        mockMvc.perform(search("{\"message\":\"cuia\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(content().string(startsWith("Bah, muitas buscas em pouco tempo")));
    }
}
