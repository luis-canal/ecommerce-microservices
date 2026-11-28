package br.edu.atitus.productapi.clients;

import br.edu.atitus.productapi.dtos.InventoryAvailability;
import br.edu.atitus.productapi.dtos.InventoryLookupRequest;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;

@HttpExchange
public interface InventoryClient {

    @PostExchange("/ws/inventory/availability/lookup")
    List<InventoryAvailability> lookupAvailability(
            @RequestHeader("X-Service-Token") String serviceToken,
            @RequestBody InventoryLookupRequest request
    );

    @GetExchange("/ws/inventory/availability/in-stock")
    List<InventoryAvailability> getInStock(@RequestHeader("X-Service-Token") String serviceToken);
}
