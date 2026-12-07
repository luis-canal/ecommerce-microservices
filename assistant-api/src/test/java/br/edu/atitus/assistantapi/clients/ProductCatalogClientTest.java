package br.edu.atitus.assistantapi.clients;

import br.edu.atitus.assistantapi.dtos.ProductSummary;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductCatalogClientTest {

    private HttpServer server;
    private final List<String> queries = new CopyOnWriteArrayList<>();

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void start(int status, String... pages) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/products", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            queries.add(query);
            int page = Integer.parseInt(query.replaceAll(".*page=(\\d+).*", "$1"));
            byte[] body = (page < pages.length ? pages[page] : "{\"content\":[],\"last\":true}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
    }

    private ProductCatalogClient client(String baseUrl) {
        return new ProductCatalogClient(RestClient.builder(), baseUrl, 2, 50);
    }

    private static String product(long id, String name) {
        return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"categoryName\":\"Cuias\",\"active\":true,"
                + "\"price\":10.0,\"convertedPrice\":10.0,\"images\":[],\"extraField\":\"ignorado\"}";
    }

    @Test
    void readsAllPagesInDirectPageFormat() throws IOException {
        start(200,
                "{\"content\":[" + product(1, "A") + "," + product(2, "B") + "],\"last\":false,\"totalPages\":2}",
                "{\"content\":[" + product(3, "C") + "],\"last\":true,\"totalPages\":2}");

        List<ProductSummary> products = client("http://127.0.0.1:" + server.getAddress().getPort()).fetchActiveProducts();

        assertEquals(List.of(1L, 2L, 3L), products.stream().map(ProductSummary::id).toList());
        assertEquals(2, queries.size());
        assertTrue(queries.getFirst().contains("targetCurrency=BRL"));
    }

    @Test
    void readsAllPagesInDtoPageFormat() throws IOException {
        start(200,
                "{\"content\":[" + product(1, "A") + "," + product(2, "B") + "],\"page\":{\"size\":2,\"number\":0,\"totalElements\":3,\"totalPages\":2}}",
                "{\"content\":[" + product(3, "C") + "],\"page\":{\"size\":2,\"number\":1,\"totalElements\":3,\"totalPages\":2}}");

        List<ProductSummary> products = client("http://127.0.0.1:" + server.getAddress().getPort()).fetchActiveProducts();

        assertEquals(3, products.size());
    }

    @Test
    void errorStatusMeansCatalogUnavailable() throws IOException {
        start(503, "Serviço indisponível");

        assertThrows(CatalogUnavailableException.class,
                () -> client("http://127.0.0.1:" + server.getAddress().getPort()).fetchActiveProducts());
    }

    @Test
    void productApiDownMeansCatalogUnavailable() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        assertThrows(CatalogUnavailableException.class,
                () -> client("http://127.0.0.1:" + closedPort).fetchActiveProducts());
    }
}
