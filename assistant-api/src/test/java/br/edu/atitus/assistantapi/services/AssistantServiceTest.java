package br.edu.atitus.assistantapi.services;

import br.edu.atitus.assistantapi.TestProducts;
import br.edu.atitus.assistantapi.clients.GeminiClient;
import br.edu.atitus.assistantapi.clients.GeminiSuggestion;
import br.edu.atitus.assistantapi.clients.GeminiUnavailableException;
import br.edu.atitus.assistantapi.clients.GeminiUnavailableException.Reason;
import br.edu.atitus.assistantapi.dtos.ProductSummary;
import br.edu.atitus.assistantapi.dtos.SearchResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AssistantServiceTest {

    private final CatalogCache cache = mock(CatalogCache.class);
    private final GeminiClient gemini = mock(GeminiClient.class);
    private final AssistantService service = new AssistantService(cache, gemini);

    private static List<Long> ids(SearchResponse response) {
        return response.products().stream().map(ProductSummary::id).toList();
    }

    @Test
    void returnsRealProductsForGeminiIds() {
        when(cache.snapshot()).thenReturn(new CatalogCache.Snapshot(TestProducts.catalog(), true));
        when(gemini.suggest(anyString(), any())).thenReturn(new GeminiSuggestion(List.of(1L), "Bah, achei, tchê!"));

        SearchResponse response = service.search("quero uma erva mate pura folha");

        assertFalse(response.degraded());
        assertEquals("Bah, achei, tchê!", response.reply());
        assertEquals(List.of(1L), ids(response));
        assertEquals(TestProducts.catalog().getFirst(), response.products().getFirst());
    }

    @Test
    void discardsIdsThatAreNotInTheCatalog() {
        when(cache.snapshot()).thenReturn(new CatalogCache.Snapshot(TestProducts.catalog(), true));
        when(gemini.suggest(anyString(), any()))
                .thenReturn(new GeminiSuggestion(List.of(999L, 2L, 3L), "Bah, olha essas, tchê!"));

        SearchResponse response = service.search("cuia e bomba");

        assertFalse(response.degraded());
        assertEquals(List.of(2L, 3L), ids(response));
        assertEquals("Bah, olha essas, tchê!", response.reply());
    }

    @Test
    void onlyInvalidIdsGiveEmptyResultWithSafeReply() {
        when(cache.snapshot()).thenReturn(new CatalogCache.Snapshot(TestProducts.catalog(), true));
        when(gemini.suggest(anyString(), any()))
                .thenReturn(new GeminiSuggestion(List.of(999L), "Bah, achei a cuia de ouro, tchê!"));

        SearchResponse response = service.search("cuia de ouro");

        assertFalse(response.degraded());
        assertEquals(List.of(), response.products());
        assertEquals(AssistantService.NO_MATCH_REPLY, response.reply());
    }

    @ParameterizedTest
    @EnumSource(value = Reason.class, names = {"RATE_LIMITED", "TIMEOUT", "MISSING_API_KEY", "SERVER_ERROR", "INVALID_RESPONSE"})
    void geminiFailureFallsBackToKeywordSearch(Reason reason) {
        when(cache.snapshot()).thenReturn(new CatalogCache.Snapshot(TestProducts.catalog(), true));
        when(gemini.suggest(anyString(), any())).thenThrow(new GeminiUnavailableException(reason, "falha"));

        SearchResponse response = service.search("quero uma erva mate pura folha");

        assertTrue(response.degraded());
        assertEquals(List.of(1L), ids(response));
        assertEquals(AssistantService.DEGRADED_WITH_RESULTS, response.reply());
        assertTrue(response.reply().startsWith("Bah, tô recuperando o fôlego, volta já, tchê!"));
    }

    @Test
    void geminiFailureWithoutKeywordMatchesReturnsEmptyList() {
        when(cache.snapshot()).thenReturn(new CatalogCache.Snapshot(TestProducts.catalog(), true));
        when(gemini.suggest(anyString(), any()))
                .thenThrow(new GeminiUnavailableException(Reason.RATE_LIMITED, "429"));

        SearchResponse response = service.search("televisão 4k");

        assertTrue(response.degraded());
        assertEquals(List.of(), response.products());
        assertEquals(AssistantService.DEGRADED_NO_RESULTS, response.reply());
    }

    @Test
    void productApiDownWithoutCacheReturnsEmptyDegradedResponse() {
        when(cache.snapshot()).thenReturn(new CatalogCache.Snapshot(List.of(), false));

        SearchResponse response = service.search("cuia");

        assertTrue(response.degraded());
        assertEquals(List.of(), response.products());
        assertEquals(AssistantService.CATALOG_UNAVAILABLE_REPLY, response.reply());
        verifyNoInteractions(gemini);
    }
}
