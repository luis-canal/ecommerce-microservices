package br.edu.atitus.productapi.dtos;

/** Recorte da resposta de disponibilidade do inventory-api usado pelo catálogo. */
public record InventoryAvailability(Long productId, Long availableQuantity) {
}
