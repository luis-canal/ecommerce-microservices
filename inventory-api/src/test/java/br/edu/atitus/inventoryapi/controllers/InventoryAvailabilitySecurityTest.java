package br.edu.atitus.inventoryapi.controllers;

import br.edu.atitus.inventoryapi.config.GatewayTokenFilter;
import br.edu.atitus.inventoryapi.config.ServiceTokenFilter;
import br.edu.atitus.inventoryapi.services.InventoryAuthorizationService;
import br.edu.atitus.inventoryapi.services.InventoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class InventoryAvailabilitySecurityTest {

    private static final String BODY = "{\"productIds\":[1,2]}";

    private InventoryService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(InventoryService.class);
        mockMvc = standaloneSetup(new InventoryController(service, new InventoryAuthorizationService()))
                .setControllerAdvice(new ApiExceptionHandler())
                .addFilters(
                        new GatewayTokenFilter("gateway-token", "service-token"),
                        new ServiceTokenFilter("service-token")
                )
                .build();
    }

    @Test
    void catalogEndpointsRejectCallsWithoutServiceCredential() throws Exception {
        mockMvc.perform(post("/ws/inventory/availability/lookup")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/ws/inventory/availability/in-stock"))
                .andExpect(status().isUnauthorized());
        // A credencial do Gateway sozinha não basta, nem para um administrador.
        mockMvc.perform(get("/ws/inventory/availability/in-stock")
                        .header("X-Gateway-Token", "gateway-token")
                        .header("X-User-Type", 0))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/ws/inventory/availability/in-stock").header("X-Service-Token", "errado"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(service);
    }

    @Test
    void catalogEndpointsAcceptTheServiceCredential() throws Exception {
        mockMvc.perform(post("/ws/inventory/availability/lookup")
                        .header("X-Service-Token", "service-token")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ws/inventory/availability/in-stock").header("X-Service-Token", "service-token"))
                .andExpect(status().isOk());

        verify(service).getInStock();
    }
}
