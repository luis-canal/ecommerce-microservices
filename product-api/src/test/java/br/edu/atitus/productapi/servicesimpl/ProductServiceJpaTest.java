package br.edu.atitus.productapi.servicesimpl;

import br.edu.atitus.productapi.dtos.CurrencyResponse;
import br.edu.atitus.productapi.dtos.ProductImageResponse;
import br.edu.atitus.productapi.dtos.ProductRequest;
import br.edu.atitus.productapi.dtos.ProductResponse;
import br.edu.atitus.productapi.dtos.ProductSearchCriteria;
import br.edu.atitus.productapi.dtos.ProductStatusRequest;
import br.edu.atitus.productapi.dtos.ProductUpdateRequest;
import br.edu.atitus.productapi.entities.CategoryEntity;
import br.edu.atitus.productapi.entities.ProductEntity;
import br.edu.atitus.productapi.entities.SubcategoryEntity;
import br.edu.atitus.productapi.enums.ProductStatusFilter;
import br.edu.atitus.productapi.enums.ProductType;
import br.edu.atitus.productapi.repositories.ProductRepository;
import br.edu.atitus.productapi.repositories.SubcategoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ProductServiceJpaTest {

    private ProductRepository repository;
    private SubcategoryRepository subcategoryRepository;
    private CurrencyClientService currencyClientService;
    private ProductServiceJpa productService;
    private ProductImageService productImageService;
    private InventoryClientService inventoryClientService;

    @BeforeEach
    void setUp() {
        repository = mock(ProductRepository.class);
        subcategoryRepository = mock(SubcategoryRepository.class);
        currencyClientService = mock(CurrencyClientService.class);
        productImageService = mock(ProductImageService.class);
        inventoryClientService = mock(InventoryClientService.class);
        productService = new ProductServiceJpa(
                repository, currencyClientService, subcategoryRepository, productImageService,
                inventoryClientService);
        ReflectionTestUtils.setField(productService, "serverPort", "8000");
        ReflectionTestUtils.setField(productService, "promotionMessage", "Test promotion");
        when(repository.findByIdAndActiveTrueAndSubcategory_ActiveTrueAndSubcategory_Category_ActiveTrue(1L))
                .thenReturn(Optional.of(product()));
    }

    @Test
    void convertsPriceUsingCurrencyRate() throws Exception {
        when(currencyClientService.getCurrency("USD", "BRL"))
                .thenReturn(new CurrencyResponse("USD", "BRL", 5.0, "currency-api"));

        var response = productService.findById(1L, "BRL");

        assertEquals("Name", response.name());
        assertEquals("Brand", response.brand());
        assertEquals("Model", response.model());
        assertEquals("Description", response.description());
        assertEquals(ProductType.SINGLE_UNIT, response.productType());
        assertEquals(new BigDecimal("100.00"), response.convertedPrice());
        assertTrue(response.environment().contains("currency-api"));
    }

    @Test
    void returnsFallbackPriceAndErrorEnvironmentWhenConversionFails() throws Exception {
        when(currencyClientService.getCurrency("USD", "BRL"))
                .thenThrow(new IllegalStateException("currency unavailable"));

        var response = productService.findById(1L, "BRL");

        assertEquals(BigDecimal.valueOf(-1), response.convertedPrice());
        assertTrue(response.environment().contains("ERROR: currency unavailable"));
    }

    @Test
    void hidesProductWhenCategoryOrSubcategoryIsInactive() {
        when(repository.findByIdAndActiveTrueAndSubcategory_ActiveTrueAndSubcategory_Category_ActiveTrue(1L))
                .thenReturn(Optional.empty());

        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> productService.findById(1L, "BRL"));
    }

    @Test
    void listsProductsUsingActiveSubcategoryAndCategoryFilter() throws Exception {
        var criteria = new ProductSearchCriteria(null, null, null, null, null);
        var pageable = PageRequest.of(0, 10, Sort.by("description"));
        when(repository.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        productService.findAll(criteria, pageable, "BRL");

        verify(repository).search(criteria, pageable, java.util.Map.of());
    }

    @Test
    void requiresAnActiveSubcategoryToCreateProduct() {
        var exception = assertThrows(
                ResponseStatusException.class,
                () -> productService.save(new ProductRequest(
                        "Name", "Brand", "Model", "Description", "BRL", new BigDecimal("10.00"),
                        null, null, ProductType.MULTI_UNIT
                ))
        );

        assertEquals(400, exception.getStatusCode().value());
        verify(subcategoryRepository, never()).findByIdAndActiveTrueAndCategory_ActiveTrue(any());
        verify(repository, never()).save(any());
    }

    @Test
    void rejectsInactiveSubcategoryWhenCreatingProduct() {
        when(subcategoryRepository.findByIdAndActiveTrueAndCategory_ActiveTrue(4L))
                .thenReturn(Optional.empty());

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> productService.save(new ProductRequest(
                        "Name", "Brand", "Model", "Description", "BRL", new BigDecimal("10.00"),
                        null, 4L, ProductType.MULTI_UNIT
                ))
        );

        assertEquals(400, exception.getStatusCode().value());
        verify(repository, never()).save(any());
    }

    @Test
    void assignsActiveSubcategoryWhenCreatingProduct() throws Exception {
        var category = new CategoryEntity();
        category.setId(2L);
        category.setName("Cuias");
        category.setSlug("cuias");
        var subcategory = new SubcategoryEntity();
        subcategory.setId(4L);
        subcategory.setName("Porongo");
        subcategory.setSlug("porongo");
        subcategory.setCategory(category);
        when(subcategoryRepository.findByIdAndActiveTrueAndCategory_ActiveTrue(4L))
                .thenReturn(Optional.of(subcategory));
        when(repository.save(any(ProductEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var product = productService.save(new ProductRequest(
                "Name", "Brand", "Model", "Description", "BRL", new BigDecimal("10.00"),
                null, 4L, ProductType.SINGLE_UNIT
        ));

        assertEquals("Name", product.getName());
        assertEquals(ProductType.SINGLE_UNIT, product.getProductType());
        assertEquals(subcategory, product.getSubcategory());
        verify(repository).save(any(ProductEntity.class));
    }

    @Test
    void requiresNameAndProductTypeWhenCreatingProduct() {
        var noName = assertThrows(
                ResponseStatusException.class,
                () -> productService.save(new ProductRequest(
                        " ", "Brand", "Model", "Description", "BRL", new BigDecimal("10.00"),
                        null, 4L, ProductType.MULTI_UNIT
                ))
        );
        var noType = assertThrows(
                ResponseStatusException.class,
                () -> productService.save(new ProductRequest(
                        "Name", "Brand", "Model", "Description", "BRL", new BigDecimal("10.00"),
                        null, 4L, null
                ))
        );

        assertEquals(400, noName.getStatusCode().value());
        assertEquals(400, noType.getStatusCode().value());
        verify(repository, never()).save(any());
    }

    @Test
    void roundsStoredPricesToTwoDecimalPlacesAndRejectsValuesRoundedToZero() throws Exception {
        var subcategory = activeSubcategory();
        when(subcategoryRepository.findByIdAndActiveTrueAndCategory_ActiveTrue(4L))
                .thenReturn(Optional.of(subcategory));
        when(repository.save(any(ProductEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var created = productService.save(new ProductRequest(
                "Name", "Brand", "Model", "Description", "BRL", new BigDecimal("10.005"),
                null, 4L, ProductType.MULTI_UNIT
        ));
        var invalid = assertThrows(
                ResponseStatusException.class,
                () -> productService.save(new ProductRequest(
                        "Name", "Brand", "Model", "Description", "BRL", new BigDecimal("0.004"),
                        null, 4L, ProductType.MULTI_UNIT
                ))
        );

        assertEquals(new BigDecimal("10.01"), created.getPrice());
        assertEquals(400, invalid.getStatusCode().value());
    }

    @Test
    void updatesEditableFieldsWithoutChangingProductTypeOrStatus() {
        var product = product();
        product.setActive(false);
        when(repository.findById(1L)).thenReturn(Optional.of(product));
        var newSubcategory = activeSubcategory();
        when(subcategoryRepository.findByIdAndActiveTrueAndCategory_ActiveTrue(5L))
                .thenReturn(Optional.of(newSubcategory));
        when(repository.save(any(ProductEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var updated = productService.update(1L, new ProductUpdateRequest(
                "Updated name", "Updated brand", "Updated model", "Updated description",
                "EUR", new BigDecimal("15.00"), "new-image", 5L
        ));

        assertEquals(1L, updated.getId());
        assertEquals("Updated name", updated.getName());
        assertEquals("Updated description", updated.getDescription());
        assertEquals(ProductType.SINGLE_UNIT, updated.getProductType());
        assertEquals(false, updated.isActive());
        assertEquals(newSubcategory, updated.getSubcategory());
    }

    @Test
    void rejectsUpdateWhenSubcategoryIsInactiveOrMissing() {
        when(repository.findById(1L)).thenReturn(Optional.of(product()));
        when(subcategoryRepository.findByIdAndActiveTrueAndCategory_ActiveTrue(5L)).thenReturn(Optional.empty());

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> productService.update(1L, new ProductUpdateRequest(
                        "Name", "Brand", "Model", "Description", "BRL", new BigDecimal("10.00"), null, 5L
                ))
        );

        assertEquals(400, exception.getStatusCode().value());
        verify(repository, never()).save(any());
    }

    @Test
    void reportsMissingProductBeforeValidatingUpdateRequest() {
        var exception = assertThrows(
                jakarta.persistence.EntityNotFoundException.class,
                () -> productService.update(99L, null)
        );

        assertEquals("Produto não encontrado.", exception.getMessage());
    }

    @Test
    void preventsReactivationWhenCategoryOrSubcategoryIsInactive() {
        var product = product();
        var category = new CategoryEntity();
        category.setActive(false);
        var subcategory = new SubcategoryEntity();
        subcategory.setActive(true);
        subcategory.setCategory(category);
        product.setSubcategory(subcategory);
        when(repository.findById(1L)).thenReturn(Optional.of(product));

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> productService.updateStatus(1L, new ProductStatusRequest(true))
        );

        assertEquals(409, exception.getStatusCode().value());
        verify(repository, never()).save(any());
    }

    @Test
    void deactivatesProductWithoutDeletingIt() {
        var product = product();
        when(repository.findById(1L)).thenReturn(Optional.of(product));
        when(repository.save(any(ProductEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var updated = productService.updateStatus(1L, new ProductStatusRequest(false));

        assertEquals(false, updated.isActive());
        verify(repository).save(product);
    }

    @Test
    void reactivatesProductWhenCategoryAndSubcategoryAreActive() {
        var product = product();
        product.setActive(false);
        when(repository.findById(1L)).thenReturn(Optional.of(product));
        when(repository.save(any(ProductEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var updated = productService.updateStatus(1L, new ProductStatusRequest(true));

        assertEquals(true, updated.isActive());
        verify(repository).save(product);
    }

    @Test
    void loadsImagesOfTheWholePageInASingleQueryAndKeepsImageCompatible() {
        var withImages = product();
        var withoutImages = product();
        withoutImages.setId(2L);
        withoutImages.setImage("legado.jpg");
        when(repository.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of(withImages, withoutImages)));
        when(currencyClientService.getCurrency("USD", "BRL"))
                .thenReturn(new CurrencyResponse("USD", "BRL", 5.0, "currency-api"));
        when(productImageService.findByProductIds(List.of(1L, 2L))).thenReturn(java.util.Map.of(
                1L, List.of(new ProductImageResponse(10L, "https://cdn/p1.png", true, 1)),
                2L, List.of()
        ));

        var page = productService.findAll(null, PageRequest.of(0, 10), "BRL");

        verify(productImageService, times(1)).findByProductIds(any());
        assertEquals("https://cdn/p1.png", page.getContent().get(0).image());
        assertEquals(1, page.getContent().get(0).images().size());
        assertEquals("legado.jpg", page.getContent().get(1).image());
        assertEquals(List.of(), page.getContent().get(1).images());
    }

    @Test
    void adminDetailReturnsInactiveProduct() throws Exception {
        var inactive = product();
        inactive.setCurrency("BRL");
        inactive.setActive(false);
        when(repository.findById(1L)).thenReturn(Optional.of(inactive));

        var response = productService.findByIdForAdmin(1L, "BRL");

        assertEquals(1L, response.id());
        assertEquals(false, response.active());
        verify(repository, never())
                .findByIdAndActiveTrueAndSubcategory_ActiveTrueAndSubcategory_Category_ActiveTrue(any());
    }

    @Test
    void adminDetailReturnsActiveProductUnderInactiveCategory() throws Exception {
        var product = product();
        product.setCurrency("BRL");
        product.getSubcategory().getCategory().setActive(false);
        when(repository.findById(1L)).thenReturn(Optional.of(product));

        var response = productService.findByIdForAdmin(1L, "BRL");

        assertEquals(true, response.active());
    }

    @Test
    void adminDetailReturnsNotFoundForUnknownProduct() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(jakarta.persistence.EntityNotFoundException.class,
                () -> productService.findByIdForAdmin(99L, "BRL"));
    }

    @Test
    void publicDetailStillUsesActiveOnlyQuery() throws Exception {
        productService.findById(1L, "USD");

        verify(repository)
                .findByIdAndActiveTrueAndSubcategory_ActiveTrueAndSubcategory_Category_ActiveTrue(1L);
        verify(repository, never()).findById(any());
    }

    @Test
    void criteriaWithoutStatusDefaultsToActive() {
        assertEquals(ProductStatusFilter.ACTIVE,
                new ProductSearchCriteria(null, null, null, null, null).status());
        assertEquals(ProductStatusFilter.ACTIVE,
                new ProductSearchCriteria(null, null, null, null, null, null).status());
    }

    @Test
    void searchPreservesStatusAfterNormalizingTheOtherFilters() throws Exception {
        var criteria = new ProductSearchCriteria("  cuia  ", 2L, 7L, null, null, ProductStatusFilter.INACTIVE);
        var pageable = PageRequest.of(1, 5, Sort.by("name"));
        when(repository.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        productService.findAll(criteria, pageable, "BRL");

        verify(repository).search(
                new ProductSearchCriteria("cuia", 2L, 7L, null, null, ProductStatusFilter.INACTIVE),
                pageable,
                java.util.Map.of()
        );
    }

    @Test
    void priceSearchLooksUpCurrenciesWithTheRequestedStatus() throws Exception {
        var criteria = new ProductSearchCriteria(null, null, null, new BigDecimal("10"), null, ProductStatusFilter.ALL);
        when(repository.findCurrencies(criteria)).thenReturn(List.of("BRL"));
        when(repository.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        productService.findAll(criteria, PageRequest.of(0, 10), "BRL");

        verify(repository).findCurrencies(criteria);
        verify(repository).search(criteria, PageRequest.of(0, 10), java.util.Map.of("BRL", BigDecimal.ONE));
    }

    @Test
    void listsAvailabilityWithASingleBatchCallIncludingZeroAndMissingRecords() {
        var pageable = PageRequest.of(0, 10);
        when(repository.search(any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(product(1L), product(2L), product(3L)), pageable, 3));
        // 2 tem estoque zerado e 3 não tem registro no inventory-api.
        when(inventoryClientService.findAvailability(List.of(1L, 2L, 3L))).thenReturn(Map.of(1L, 5L, 2L, 0L));

        var content = productService.findAll(
                new ProductSearchCriteria(null, null, null, null, null), pageable, "USD").getContent();

        assertEquals(List.of(5L, 0L, 0L), content.stream().map(ProductResponse::availableQuantity).toList());
        assertEquals(List.of(true, false, false), content.stream().map(ProductResponse::inStock).toList());
        verify(inventoryClientService, times(1)).findAvailability(List.of(1L, 2L, 3L));
        verify(inventoryClientService, never()).findInStock();
    }

    @Test
    void keepsListingWithNullAvailabilityWhenInventoryIsUnavailable() {
        var pageable = PageRequest.of(0, 10);
        when(repository.search(any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(product(1L), product(2L)), pageable, 2));
        when(inventoryClientService.findAvailability(any()))
                .thenThrow(new IllegalStateException("inventory unavailable"));

        var page = productService.findAll(
                new ProductSearchCriteria(null, null, null, null, null), pageable, "USD");

        assertEquals(2, page.getTotalElements());
        page.getContent().forEach(response -> {
            assertNull(response.availableQuantity());
            assertNull(response.inStock());
            assertEquals("Name", response.name());
        });
    }

    @Test
    void doesNotCallInventoryForAnEmptyPage() {
        when(repository.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        productService.findAll(new ProductSearchCriteria(null, null, null, null, null), PageRequest.of(0, 10), "BRL");

        verifyNoInteractions(inventoryClientService);
    }

    @Test
    void inStockFilterRestrictsTheSearchAndReusesTheSameInventoryCall() {
        var criteria = new ProductSearchCriteria(
                null, null, null, null, null, ProductStatusFilter.ACTIVE, true, null);
        var pageable = PageRequest.of(0, 10);
        when(inventoryClientService.findInStock()).thenReturn(Map.of(1L, 4L));
        when(repository.search(any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(product(1L)), pageable, 1));

        var response = productService.findAll(criteria, pageable, "USD").getContent().get(0);

        assertEquals(4L, response.availableQuantity());
        assertEquals(true, response.inStock());
        verify(repository).search(criteria.restrictedTo(Set.of(1L)), pageable, Map.of());
        verify(inventoryClientService, times(1)).findInStock();
        verify(inventoryClientService, never()).findAvailability(any());
    }

    @Test
    void inStockFilterAlsoLimitsTheCurrenciesLookedUpForPriceSearch() {
        var criteria = new ProductSearchCriteria(
                null, null, null, new BigDecimal("10"), null, ProductStatusFilter.ACTIVE, true, null);
        when(inventoryClientService.findInStock()).thenReturn(Map.of());
        when(repository.findCurrencies(any())).thenReturn(List.of());
        when(repository.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        productService.findAll(criteria, PageRequest.of(0, 10), "BRL");

        verify(repository).findCurrencies(criteria.restrictedTo(Set.of()));
    }

    @Test
    void inStockFilterIsIgnoredWhenInventoryIsUnavailable() {
        var criteria = new ProductSearchCriteria(
                null, null, null, null, null, ProductStatusFilter.ACTIVE, true, null);
        var pageable = PageRequest.of(0, 10);
        when(inventoryClientService.findInStock()).thenThrow(new IllegalStateException("inventory unavailable"));
        when(repository.search(any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(product(1L)), pageable, 1));

        var response = productService.findAll(criteria, pageable, "USD").getContent().get(0);

        assertNull(response.availableQuantity());
        assertNull(response.inStock());
        verify(repository).search(criteria, pageable, Map.of());
        // Não insiste com uma segunda chamada a um serviço que acabou de falhar.
        verify(inventoryClientService, never()).findAvailability(any());
    }

    @Test
    void detailReportsAvailabilityZeroAndUnavailableStates() throws Exception {
        when(inventoryClientService.findAvailability(List.of(1L)))
                .thenReturn(Map.of(1L, 1L))
                .thenReturn(Map.of())
                .thenThrow(new IllegalStateException("inventory unavailable"));

        var available = productService.findById(1L, "USD");
        var withoutRecord = productService.findById(1L, "USD");
        var unavailable = productService.findById(1L, "USD");

        assertEquals(1L, available.availableQuantity());
        assertEquals(true, available.inStock());
        assertEquals(0L, withoutRecord.availableQuantity());
        assertEquals(false, withoutRecord.inStock());
        assertNull(unavailable.availableQuantity());
        assertNull(unavailable.inStock());
    }

    private ProductEntity product(Long id) {
        var product = product();
        product.setId(id);
        return product;
    }

    private ProductEntity product() {
        var product = new ProductEntity();
        product.setId(1L);
        product.setName("Name");
        product.setBrand("Brand");
        product.setModel("Model");
        product.setDescription("Description");
        product.setCurrency("USD");
        product.setPrice(new BigDecimal("20.00"));
        product.setImage("image");
        product.setProductType(ProductType.SINGLE_UNIT);
        product.setSubcategory(activeSubcategory());
        return product;
    }

    private SubcategoryEntity activeSubcategory() {
        var category = new CategoryEntity();
        category.setActive(true);
        var subcategory = new SubcategoryEntity();
        subcategory.setActive(true);
        subcategory.setCategory(category);
        return subcategory;
    }

    @Test
    void appliesAllSearchFiltersAndConvertsCandidateCurrenciesToBrl() {
        var criteria = new ProductSearchCriteria(
                "cuia",
                3L,
                7L,
                new BigDecimal("50"),
                new BigDecimal("100")
        );
        var pageable = PageRequest.of(0, 5, Sort.by(Sort.Direction.ASC, "price"));
        when(repository.findCurrencies(criteria)).thenReturn(List.of("BRL", "USD"));
        when(currencyClientService.getCurrency("USD", "BRL"))
                .thenReturn(new CurrencyResponse("USD", "BRL", 5.0, "currency-api"));
        when(repository.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        productService.findAll(criteria, pageable, "BRL");

        verify(repository).search(
                criteria,
                pageable,
                java.util.Map.of("BRL", BigDecimal.ONE, "USD", BigDecimal.valueOf(5.0))
        );
    }

    @Test
    void rejectsNegativePriceBoundsAndInvertedRange() {
        var negative = assertThrows(
                ResponseStatusException.class,
                () -> productService.findAll(
                        new ProductSearchCriteria(null, null, null, new BigDecimal("-0.01"), null),
                        PageRequest.of(0, 10),
                        "BRL"
                )
        );
        var inverted = assertThrows(
                ResponseStatusException.class,
                () -> productService.findAll(
                        new ProductSearchCriteria(null, null, null, new BigDecimal("150"), new BigDecimal("50")),
                        PageRequest.of(0, 10),
                        "BRL"
                )
        );

        assertEquals(400, negative.getStatusCode().value());
        assertEquals(400, inverted.getStatusCode().value());
        verify(repository, never()).search(any(), any(), any());
    }

    @Test
    void failsPriceSearchWhenCurrencyConversionIsUnavailable() {
        var criteria = new ProductSearchCriteria(null, null, null, new BigDecimal("10"), null);
        when(repository.findCurrencies(criteria)).thenReturn(List.of("USD"));
        when(currencyClientService.getCurrency("USD", "BRL"))
                .thenThrow(new IllegalStateException("currency unavailable"));

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> productService.findAll(criteria, PageRequest.of(0, 10), "BRL")
        );

        assertEquals(503, exception.getStatusCode().value());
        verify(repository, never()).search(any(), any(), any());
    }

    @Test
    void rejectsUnsupportedSortFields() {
        var exception = assertThrows(
                ResponseStatusException.class,
                () -> productService.findAll(
                        new ProductSearchCriteria(null, null, null, null, null),
                        PageRequest.of(0, 10, Sort.by("currency")),
                        "BRL"
                )
        );

        assertEquals(400, exception.getStatusCode().value());
        verify(repository, never()).search(any(), any(), any());
    }
}
