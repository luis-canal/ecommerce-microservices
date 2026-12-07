package br.edu.atitus.productapi.controllers;

import br.edu.atitus.productapi.ProductApiApplication;
import br.edu.atitus.productapi.entities.ProductEntity;
import br.edu.atitus.productapi.enums.ProductType;
import br.edu.atitus.productapi.repositories.ProductRepository;
import br.edu.atitus.productapi.repositories.SubcategoryRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /products de ponta a ponta: banco real, client HTTP com load balancer, Retry/Circuit
 * Breaker e um inventory-api falso registrado na descoberta de serviços.
 */
@SpringBootTest(
        classes = ProductApiApplication.class,
        properties = {
                "spring.cloud.consul.enabled=false",
                "spring.config.import=optional:consul:",
                "spring.cache.type=caffeine",
                "spring.cache.cache-names=currency-api",
                "inventory.security.service-token=service-token",
                "resilience4j.retry.instances.inventory-api.max-attempts=3",
                "resilience4j.retry.instances.inventory-api.wait-duration=5ms"
        }
)
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class ProductCatalogInventoryIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17");

    private static final HttpServer INVENTORY = startInventory();
    private static final List<String> CALLS = new CopyOnWriteArrayList<>();

    private static volatile int inventoryStatus;
    private static volatile String inventoryBody;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.cloud.discovery.client.simple.instances.inventory-api[0].uri",
                () -> "http://127.0.0.1:" + INVENTORY.getAddress().getPort());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private SubcategoryRepository subcategoryRepository;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    private Long available;
    private Long soldOut;
    private Long unregistered;
    private Long inactive;

    @BeforeEach
    void seed() {
        productRepository.deleteAllInBatch();
        available = product("A disponível", true);
        soldOut = product("B esgotado", true);
        unregistered = product("C sem registro", true);
        inactive = product("D inativo", false);
        CALLS.clear();
        circuitBreakerRegistry.circuitBreaker("inventory-api").reset();
        inventoryStatus = 200;
    }

    @AfterAll
    static void stopInventory() {
        INVENTORY.stop(0);
    }

    @Test
    void listsEveryActiveProductWithAvailabilityUsingOneBatchCall() throws Exception {
        inventoryBody = stock(item(available, 7), item(soldOut, 0));

        mockMvc.perform(get("/products").param("sort", "name,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].availableQuantity").value(contains(7, 0, 0)))
                .andExpect(jsonPath("$.content[*].inStock").value(contains(true, false, false)))
                // Campos já existentes continuam presentes.
                .andExpect(jsonPath("$.content[0].name").value("A disponível"))
                .andExpect(jsonPath("$.content[0].convertedPrice").value(10.0));

        assertEquals(List.of("POST /ws/inventory/availability/lookup service-token"), CALLS);
    }

    @Test
    void detailReportsProductWithoutStockRecordAsSoldOut() throws Exception {
        inventoryBody = stock();

        mockMvc.perform(get("/products/{id}", unregistered).param("targetCurrency", "BRL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(0))
                .andExpect(jsonPath("$.inStock").value(false));
    }

    @Test
    void inStockFilterReturnsOnlyActiveAvailableProductsWithCorrectTotal() throws Exception {
        // O inventory-api não conhece o status do catálogo: o inativo também vem com saldo.
        inventoryBody = stock(item(available, 7), item(inactive, 2));

        mockMvc.perform(get("/products").param("inStock", "true").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content[0].id").value(available))
                .andExpect(jsonPath("$.content[0].availableQuantity").value(7))
                .andExpect(jsonPath("$.content[0].inStock").value(true));

        assertEquals(List.of("GET /ws/inventory/availability/in-stock service-token"), CALLS);
    }

    @Test
    void inStockFilterReturnsEmptyPageWhenNothingIsAvailable() throws Exception {
        inventoryBody = stock();

        mockMvc.perform(get("/products").param("inStock", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.empty").value(true));
    }

    @Test
    void catalogStaysUpWithNullAvailabilityWhenInventoryIsUnavailable() throws Exception {
        inventoryStatus = 503;
        inventoryBody = "indisponível";

        for (String inStock : List.of("false", "true")) {
            circuitBreakerRegistry.circuitBreaker("inventory-api").reset();
            mockMvc.perform(get("/products").param("inStock", inStock))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.content[0].availableQuantity").value(nullValue()))
                    .andExpect(jsonPath("$.content[0].inStock").value(nullValue()));
        }
        // Três tentativas por requisição (Retry).
        assertEquals(6, CALLS.size());

        mockMvc.perform(get("/products/{id}", available).param("targetCurrency", "BRL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inStock").value(nullValue()));
    }

    private Long product(String name, boolean active) {
        var product = new ProductEntity();
        product.setName(name);
        product.setBrand("Marca");
        product.setModel("Modelo");
        product.setDescription(name);
        product.setCurrency("BRL");
        product.setPrice(new BigDecimal("10.00"));
        product.setProductType(ProductType.MULTI_UNIT);
        product.setActive(active);
        product.setSubcategory(subcategoryRepository.findAll().stream()
                .filter(subcategory -> subcategoryRepository
                        .findByIdAndActiveTrueAndCategory_ActiveTrue(subcategory.getId()).isPresent())
                .findFirst()
                .orElseThrow());
        return productRepository.save(product).getId();
    }

    private static String item(Long productId, int quantity) {
        // Mesmos campos extras da resposta real, que o catálogo ignora.
        return "{\"productId\":" + productId + ",\"productType\":\"MULTI_UNIT\",\"availableQuantity\":" + quantity + "}";
    }

    private static String stock(String... items) {
        return "[" + String.join(",", items) + "]";
    }

    private static HttpServer startInventory() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/ws/inventory/availability", ProductCatalogInventoryIntegrationTest::respond);
            server.start();
            return server;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static void respond(HttpExchange exchange) throws IOException {
        CALLS.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath() + " "
                + exchange.getRequestHeaders().getFirst("X-Service-Token"));
        exchange.getRequestBody().readAllBytes();
        byte[] body = inventoryBody.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(inventoryStatus, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
