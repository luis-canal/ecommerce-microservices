package br.edu.atitus.productapi.dtos;

import java.util.List;

public record InventoryLookupRequest(List<Long> productIds) {
}
