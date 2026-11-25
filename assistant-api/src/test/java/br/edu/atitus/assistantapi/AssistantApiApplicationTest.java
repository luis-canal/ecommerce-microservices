package br.edu.atitus.assistantapi;

import br.edu.atitus.assistantapi.clients.ProductCatalogClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sobe o contexto completo sem Consul e sem chave do Gemini: a busca responde em modo degradado.
 */
@SpringBootTest(properties = {
        "spring.cloud.consul.enabled=false",
        "spring.config.import=optional:consul:",
        "management.tracing.enabled=false",
        "assistant.security.gateway-token=gateway-test-token"
})
@AutoConfigureMockMvc
class AssistantApiApplicationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductCatalogClient productCatalogClient;

    @Test
    void requestWithoutGatewayTokenIsRejected() throws Exception {
        mockMvc.perform(post("/ws/assistant/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"cuia\"}")
                        .header("X-User-Id", 42L)
                        .header("X-User-Type", 1))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void missingGeminiKeyAnswersDegradedWithKeywordResults() throws Exception {
        when(productCatalogClient.fetchActiveProducts()).thenReturn(TestProducts.catalog());

        mockMvc.perform(post("/ws/assistant/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"quero uma cuia\"}")
                        .header("X-Gateway-Token", "gateway-test-token")
                        .header("X-User-Id", 42L)
                        .header("X-User-Type", 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.degraded").value(true))
                .andExpect(jsonPath("$.products[0].id").value(2));
    }
}
