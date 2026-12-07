package br.edu.atitus.assistantapi;

import br.edu.atitus.assistantapi.dtos.ProductSummary;

import java.math.BigDecimal;
import java.util.List;

public final class TestProducts {

    private TestProducts() {
    }

    public static ProductSummary product(long id, String name, String category, String subcategory, String description) {
        return new ProductSummary(id, name, "Marca Gaúcha", "M-" + id, description, "BRL", new BigDecimal("50.00"),
                "https://example.com/" + id + ".jpg", List.of(), id * 10, subcategory, id * 100, category,
                "MULTI_UNIT", true, "Product API running in port 8000", "Nenhuma Promoção Ativa", "BRL",
                new BigDecimal("50.00"), 5L, true);
    }

    public static List<ProductSummary> catalog() {
        return List.of(
                product(1, "Erva-mate pura folha 1 kg", "Erva-mate", "Pura folha", "Erva moída grossa, sem açúcar."),
                product(2, "Cuia de porongo", "Cuias", "Porongo", "Cuia artesanal tradicional."),
                product(3, "Bomba de inox", "Bombas", "Inox", "Bomba para chimarrão com filtro."),
                product(4, "Bombacha de brim", "Vestuário", "Bombachas", "Bombacha campeira de brim.")
        );
    }
}
