package br.edu.atitus.assistantapi.services;

import br.edu.atitus.assistantapi.clients.GeminiClient;
import br.edu.atitus.assistantapi.clients.GeminiSuggestion;
import br.edu.atitus.assistantapi.clients.GeminiUnavailableException;
import br.edu.atitus.assistantapi.dtos.ProductSummary;
import br.edu.atitus.assistantapi.dtos.SearchResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Busca assistida: pede ao Gemini os IDs que combinam com a mensagem, valida os IDs contra o
 * catálogo em cache e devolve os produtos reais. Sem Gemini, usa a busca por palavras (degraded).
 * <p>
 * Os logs registram só tamanhos, contagens e o motivo da falha: nunca a mensagem nem a chave.
 */
@Service
public class AssistantService {

    static final int MAX_PRODUCTS = 8;

    static final String DEGRADED_REPLY = "Bah, tô recuperando o fôlego, volta já, tchê!";
    static final String DEGRADED_WITH_RESULTS = DEGRADED_REPLY + " Enquanto isso, separei o que achei pelo nome.";
    static final String DEGRADED_NO_RESULTS = DEGRADED_REPLY + " Não achei nada parecido agora; tenta outras palavras.";
    static final String CATALOG_UNAVAILABLE_REPLY =
            "Bah, o catálogo deu uma sumida agora, tchê! Tenta de novo daqui a pouquinho.";
    static final String EMPTY_CATALOG_REPLY = "Bah, o catálogo tá vazio por enquanto, tchê. Volta mais tarde!";
    static final String NO_MATCH_REPLY =
            "Bah, não achei nada no catálogo com essa descrição, tchê. Tenta com outras palavras!";

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    private final CatalogCache catalogCache;
    private final GeminiClient geminiClient;

    public AssistantService(CatalogCache catalogCache, GeminiClient geminiClient) {
        this.catalogCache = catalogCache;
        this.geminiClient = geminiClient;
    }

    public SearchResponse search(String searchText) {
        CatalogCache.Snapshot snapshot = catalogCache.snapshot();
        List<ProductSummary> catalog = snapshot.products();
        if (catalog.isEmpty()) {
            boolean degraded = !snapshot.available();
            log.info("Busca do assistente sem catálogo: {} caracteres, degraded={}.",
                    searchText.length(), degraded);
            return new SearchResponse(degraded ? CATALOG_UNAVAILABLE_REPLY : EMPTY_CATALOG_REPLY, List.of(), degraded);
        }

        try {
            GeminiSuggestion suggestion = geminiClient.suggest(searchText, catalog);
            List<ProductSummary> products = resolve(suggestion.productIds(), catalog);
            int discarded = suggestion.productIds().size() - products.size();
            if (discarded > 0) {
                log.warn("Gemini devolveu {} ID(s) fora do catálogo; descartados.", discarded);
            }
            String reply = !suggestion.productIds().isEmpty() && products.isEmpty()
                    ? NO_MATCH_REPLY
                    : suggestion.reply();
            log.info("Busca do assistente: {} caracteres, {} produto(s), degraded=false.",
                    searchText.length(), products.size());
            return new SearchResponse(reply, products, false);
        } catch (GeminiUnavailableException exception) {
            List<ProductSummary> products = KeywordSearch.search(searchText, catalog, MAX_PRODUCTS);
            log.warn("Gemini indisponível ({}); busca por palavras: {} caracteres, {} produto(s), degraded=true.",
                    exception.reason(), searchText.length(), products.size());
            return new SearchResponse(products.isEmpty() ? DEGRADED_NO_RESULTS : DEGRADED_WITH_RESULTS,
                    products, true);
        }
    }

    /**
     * Mantém a ordem do modelo, descarta IDs que não estão no catálogo ativo e repetições.
     */
    private static List<ProductSummary> resolve(List<Long> ids, List<ProductSummary> catalog) {
        Map<Long, ProductSummary> byId = catalog.stream()
                .collect(Collectors.toMap(ProductSummary::id, Function.identity(), (first, ignored) -> first));
        List<ProductSummary> products = new ArrayList<>();
        for (Long id : ids) {
            ProductSummary product = byId.get(id);
            if (product != null && !products.contains(product)) {
                products.add(product);
            }
            if (products.size() >= MAX_PRODUCTS) {
                break;
            }
        }
        return List.copyOf(products);
    }
}
