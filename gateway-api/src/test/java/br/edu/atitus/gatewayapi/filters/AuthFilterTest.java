package br.edu.atitus.gatewayapi.filters;

import br.edu.atitus.gatewayapi.components.TokenRevocationClient;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthFilterTest {

    @Test
    void rejectsMissingTokenWithPlainTextUnauthorizedResponse() {
        AuthFilter filter = new AuthFilter(mock(TokenRevocationClient.class),
                "service-token", "inventory-token", "order-token",
                "cart-token", "analytics-token", "payment-token", "assistant-token");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/ws/cart").build()
        );

        filter.filter(exchange, ignored -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        assertTrue(MediaType.TEXT_PLAIN.isCompatibleWith(
                exchange.getResponse().getHeaders().getContentType()));
        assertEquals("Token ausente, inválido ou revogado.",
                exchange.getResponse().getBodyAsString().block());
    }

    @Test
    void mapsGatewayNotFoundToSafePlainTextMessage() {
        GatewayErrorHandler handler = new GatewayErrorHandler();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/unknown").build()
        );

        handler.handle(exchange, new ResponseStatusException(HttpStatus.NOT_FOUND, "internal detail")).block();

        assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode());
        assertEquals("Recurso não encontrado.", exchange.getResponse().getBodyAsString().block());
    }

    @Test
    void forwardsServiceErrorStatusAndBodyUnchanged() {
        AuthFilter filter = new AuthFilter(mock(TokenRevocationClient.class),
                "service-token", "inventory-token", "order-token",
                "cart-token", "analytics-token", "payment-token", "assistant-token");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/products/42").build()
        );

        filter.filter(exchange, downstream -> {
            downstream.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            downstream.getResponse().getHeaders().setContentType(
                    MediaType.parseMediaType("text/plain;charset=UTF-8"));
            byte[] body = "Produto não encontrado.".getBytes(StandardCharsets.UTF_8);
            return downstream.getResponse().writeWith(
                    Mono.just(downstream.getResponse().bufferFactory().wrap(body)));
        }).block();

        assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode());
        assertEquals("Produto não encontrado.", exchange.getResponse().getBodyAsString().block());
    }

    @Test
    void forwardsAuthenticatedAssistantRequestWithAssistantGatewayToken() {
        TokenRevocationClient revocationClient = mock(TokenRevocationClient.class);
        when(revocationClient.isRevoked(anyString())).thenReturn(Mono.just(false));
        AuthFilter filter = new AuthFilter(revocationClient,
                "service-token", "inventory-token", "order-token",
                "cart-token", "analytics-token", "payment-token", "assistant-token");
        String jwt = Jwts.builder()
                .claim("id", 42L)
                .claim("type", 1)
                .claim("email", "cliente@example.com")
                .signWith(Keys.hmacShaKeyFor("chaveSuperSecretaParaJWTdeExemplo!@#123".getBytes()))
                .compact();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/ws/assistant/search")
                        .header("Authorization", "Bearer " + jwt)
                        .header("X-Gateway-Token", "forjado")
                        .build()
        );
        AtomicReference<String> forwardedToken = new AtomicReference<>();
        AtomicReference<String> forwardedUser = new AtomicReference<>();

        filter.filter(exchange, downstream -> {
            forwardedToken.set(downstream.getRequest().getHeaders().getFirst("X-Gateway-Token"));
            forwardedUser.set(downstream.getRequest().getHeaders().getFirst("X-User-Id"));
            return Mono.empty();
        }).block();

        assertEquals("assistant-token", forwardedToken.get());
        assertEquals("42", forwardedUser.get());
    }

    @Test
    void rejectsAssistantRequestWithoutToken() {
        AuthFilter filter = new AuthFilter(mock(TokenRevocationClient.class),
                "service-token", "inventory-token", "order-token",
                "cart-token", "analytics-token", "payment-token", "assistant-token");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/ws/assistant/search").build()
        );

        filter.filter(exchange, ignored -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }
}
