package br.edu.atitus.assistantapi.services;

import br.edu.atitus.assistantapi.TestProducts;
import br.edu.atitus.assistantapi.dtos.ProductSummary;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeywordSearchTest {

    private static List<Long> search(String message) {
        return KeywordSearch.search(message, TestProducts.catalog(), 8).stream().map(ProductSummary::id).toList();
    }

    @Test
    void ignoresAccentsCaseAndStopwords() {
        assertEquals(List.of(1L), search("Quero uma ERVA-MATE pura folha"));
        // "bomba" também é início de "bombacha", mas a bomba de chimarrão soma mais pontos.
        assertEquals(List.of(3L, 4L), search("bomba pra chimarrão"));
    }

    @Test
    void matchesSimplePluralAndCategory() {
        assertEquals(List.of(2L), search("cuias"));
        assertEquals(List.of(4L), search("vestuário"));
    }

    @Test
    void ranksNameMatchesBeforeDescriptionMatches() {
        assertEquals(List.of(4L, 3L), search("bombacha bomba"));
    }

    @Test
    void returnsEmptyWithoutUsefulWords() {
        assertEquals(List.of(), search("quero uma"));
        assertEquals(List.of(), search("televisão"));
    }
}
