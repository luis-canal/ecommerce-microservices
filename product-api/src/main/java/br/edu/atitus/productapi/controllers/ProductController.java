package br.edu.atitus.productapi.controllers;

import br.edu.atitus.productapi.dtos.ProductResponse;
import br.edu.atitus.productapi.dtos.ProductSearchCriteria;
import br.edu.atitus.productapi.enums.ProductStatusFilter;
import br.edu.atitus.productapi.services.ProductService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

@RestController
@RequestMapping("products")
public class ProductController {
    private final ProductService service;

    public ProductController(@Qualifier("productServiceJpa") ProductService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductResponse> getById(
            @PathVariable Long id,
            @RequestParam String targetCurrency
    ) throws Exception {
        var response = service.findById(id, targetCurrency);
        return ResponseEntity.ok(response);
    }


    @GetMapping
    public ResponseEntity<Page<ProductResponse>> getAll(
            @RequestParam(defaultValue = "BRL") String targetCurrency,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long subcategoryId,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(defaultValue = "false") boolean inStock,
            @PageableDefault(size = 10, sort = "description", page = 0) Pageable pageable
    ) throws Exception {
        var criteria = new ProductSearchCriteria(
                name, categoryId, subcategoryId, minPrice, maxPrice, ProductStatusFilter.ACTIVE, inStock, null);
        String responseCurrency = targetCurrency == null || targetCurrency.isBlank() ? "BRL" : targetCurrency;
        var response = service.findAll(criteria, pageable, responseCurrency);
        return ResponseEntity.ok(response);
    }

}