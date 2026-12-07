package br.edu.atitus.assistantapi.clients;

import br.edu.atitus.assistantapi.dtos.PageResponse;
import br.edu.atitus.assistantapi.dtos.ProductSummary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Lê todos os produtos ATIVOS pelo endpoint público GET /products do product-api,
 * descoberto pelo Consul (lb://product-api), percorrendo todas as páginas.
 */
@Component
public class ProductCatalogClient {

    private static final ParameterizedTypeReference<PageResponse<ProductSummary>> PAGE_TYPE =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient restClient;
    private final String baseUrl;
    private final int pageSize;
    private final int maxPages;

    public ProductCatalogClient(
            @LoadBalanced RestClient.Builder builder,
            @Value("${assistant.clients.product-api.base-url:http://product-api}") String baseUrl,
            @Value("${assistant.catalog.page-size:100}") int pageSize,
            @Value("${assistant.catalog.max-pages:50}") int maxPages
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(1));
        // Acima do pior caso do product-api com o inventory-api sem resposta (3 tentativas de 1 s).
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = builder.requestFactory(requestFactory).build();
        this.baseUrl = baseUrl;
        this.pageSize = Math.max(1, pageSize);
        this.maxPages = Math.max(1, maxPages);
    }

    public List<ProductSummary> fetchActiveProducts() {
        List<ProductSummary> products = new ArrayList<>();
        try {
            for (int page = 0; page < maxPages; page++) {
                PageResponse<ProductSummary> response = restClient.get()
                        .uri(baseUrl + "/products?targetCurrency=BRL&sort=name,asc&page={page}&size={size}",
                                page, pageSize)
                        .retrieve()
                        .body(PAGE_TYPE);
                if (response == null) {
                    throw new CatalogUnavailableException("O product-api retornou uma página vazia.", null);
                }
                response.safeContent().stream()
                        .filter(product -> product != null && product.id() != null && product.active())
                        .forEach(products::add);
                if (response.safeContent().isEmpty() || !response.hasNext(page, pageSize)) {
                    return List.copyOf(products);
                }
            }
            return List.copyOf(products);
        } catch (RestClientException exception) {
            throw new CatalogUnavailableException("Não foi possível consultar o catálogo no product-api.", exception);
        }
    }
}
