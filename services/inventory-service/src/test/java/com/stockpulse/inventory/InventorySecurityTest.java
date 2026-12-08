package com.stockpulse.inventory;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(InventoryController.class)
@Import({SecurityConfiguration.class, WebConfiguration.class})
@TestPropertySource(properties = {
        "app.jwt.secret=test-jwt-signing-secret-that-is-long-enough",
        "app.cors.allowed-origin=http://localhost:5173"
})
class InventorySecurityTest {
    private static final String TEST_SECRET = "test-jwt-signing-secret-that-is-long-enough";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductRepository products;

    @MockitoBean
    private InventoryApplicationService service;

    @Test
    void acceptsJwtIssuerUsedByUserService() {
        SecurityConfiguration configuration = new SecurityConfiguration();
        SecretKey key = configuration.jwtSecretKey(TEST_SECRET);
        JwtDecoder decoder = configuration.jwtDecoder(key);
        var jwk = new OctetSequenceKey.Builder(key)
                .keyID("stockpulse-auth").algorithm(JWSAlgorithm.HS256).build();
        JwtEncoder encoder = new NimbusJwtEncoder(
                new ImmutableJWKSet<SecurityContext>(new JWKSet(jwk)));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("https://stockpulse.invalid")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .subject(UUID.randomUUID().toString())
                .claim("roles", List.of("ROLE_CUSTOMER"))
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        assertDoesNotThrow(() -> decoder.decode(token));
    }

    @Test
    void requiresAdminForInventoryMutations() throws Exception {
        String productId = "b9c9ae3a-5762-4eb1-b317-3226a5a4822e";
        String productJson = """
                {"sku":"TEST-001","name":"Test product","category":"Test","price":12.50,"quantityOnHand":3}
                """;

        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(productJson))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/products").with(jwt().authorities(
                        new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON).content(productJson))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/products/{id}", productId).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"TEST-001","name":"Test product","category":"Test","price":12.50}
                                """))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/products/{id}/stock", productId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantityOnHand\":3}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/products/{id}", productId)).andExpect(status().isUnauthorized());
    }

    @Test
    void allowsAdminMutationsAndProtectsAnalytics() throws Exception {
        when(service.createProduct(eq("TEST-001"), eq("Test product"), eq("Test"),
                eq(new BigDecimal("12.50")), eq(3)))
                .thenReturn(new Product("TEST-001", "Test product", "Test", new BigDecimal("12.50"), 3));

        mockMvc.perform(post("/api/products").with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"TEST-001","name":"Test product","category":"Test","price":12.50,"quantityOnHand":3}
                                """))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/products/admin/analytics")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/products/admin/analytics").with(admin()))
                .andExpect(status().isOk());

        verify(service).createProduct("TEST-001", "Test product", "Test", new BigDecimal("12.50"), 3);
    }

    @Test
    void validatesProductFieldsBeforeCallingService() throws Exception {
        String longName = "x".repeat(161);
        mockMvc.perform(post("/api/products").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"TEST-001","name":"%s","category":"Test","price":12.50,"quantityOnHand":3}
                                """.formatted(longName)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsBlankAndOutOfRangeProductFields() throws Exception {
        List<String> invalidProducts = List.of(
                """
                {"sku":" ","name":"Test","category":"Test","price":12.50,"quantityOnHand":3}
                """,
                """
                {"sku":"TEST-001","name":"Test","category":" ","price":12.50,"quantityOnHand":3}
                """,
                """
                {"sku":"TEST-001","name":"Test","category":"Test","price":-0.01,"quantityOnHand":3}
                """,
                """
                {"sku":"TEST-001","name":"Test","category":"Test","price":12.345,"quantityOnHand":3}
                """,
                """
                {"sku":"TEST-001","name":"Test","category":"Test","price":12.50,"quantityOnHand":-1}
                """);

        for (String product : invalidProducts) {
            mockMvc.perform(post("/api/products").with(admin())
                            .contentType(MediaType.APPLICATION_JSON).content(product))
                    .andExpect(status().isBadRequest());
        }

        verify(service, never()).createProduct(any(), any(), any(), any(), anyInt());
    }

    @Test
    void requiresOpeningStockQuantity() throws Exception {
        List<String> productsWithoutQuantity = List.of(
                """
                {"sku":"TEST-001","name":"Test","category":"Test","price":12.50}
                """,
                """
                {"sku":"TEST-001","name":"Test","category":"Test","price":12.50,"quantityOnHand":null}
                """);

        for (String product : productsWithoutQuantity) {
            mockMvc.perform(post("/api/products").with(admin())
                            .contentType(MediaType.APPLICATION_JSON).content(product))
                    .andExpect(status().isBadRequest());
        }

        verify(service, never()).createProduct(any(), any(), any(), any(), anyInt());
    }

    @Test
    void paginatesProductsAndReturnsFilteringMetadata() throws Exception {
        Product product = new Product("ELEC-MOUSE", "Wireless Mouse", "Electronics",
                new BigDecimal("25.00"), 8);
        org.springframework.test.util.ReflectionTestUtils.setField(product, "id", UUID.randomUUID());
        when(products.searchProducts(eq("mouse"), eq("Electronics"), eq(StockStatus.LOW_STOCK.name()),
                any(Pageable.class))).thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(3);
                    return new PageImpl<>(List.of(product), pageable, 41);
                });

        mockMvc.perform(get("/api/products/page")
                        .param("page", "1")
                        .param("size", "20")
                        .param("search", "mouse")
                        .param("category", "Electronics")
                        .param("stockStatus", "LOW_STOCK"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Wireless Mouse"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(41))
                .andExpect(jsonPath("$.totalPages").value(3));

        org.mockito.ArgumentCaptor<Pageable> pageable = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(products).searchProducts(eq("mouse"), eq("Electronics"), eq(StockStatus.LOW_STOCK.name()),
                pageable.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                List.of(Sort.Order.asc("name"), Sort.Order.asc("id")),
                pageable.getValue().getSort().stream().toList());
    }

    @Test
    void rejectsInvalidPaginationAndFilterParameters() throws Exception {
        mockMvc.perform(get("/api/products/page").param("page", "-1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products/page").param("size", "0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products/page").param("size", "101"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products/page").param("stockStatus", "UNKNOWN"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products/page").param("search", "x".repeat(161)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products/page").param("category", "x".repeat(101)))
                .andExpect(status().isBadRequest());

        verify(products, never()).searchProducts(any(), any(), any(), any());
    }

    @Test
    void acceptsMaximumCatalogPageSizeAndCategoryLength() throws Exception {
        String category = "x".repeat(100);
        when(products.searchProducts(eq(null), eq(category), eq(null), any(Pageable.class)))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(3)));

        mockMvc.perform(get("/api/products/page")
                        .param("size", "100")
                        .param("category", category))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));

        org.mockito.ArgumentCaptor<Pageable> pageable = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(products).searchProducts(eq(null), eq(category), eq(null), pageable.capture());
        org.junit.jupiter.api.Assertions.assertEquals(100, pageable.getValue().getPageSize());
    }

    @Test
    void escapesWildcardCharactersInProductSearch() throws Exception {
        when(products.searchProducts(eq("100!%"), eq(null), eq(null), any(Pageable.class)))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(3)));

        mockMvc.perform(get("/api/products/page").param("search", "100%"))
                .andExpect(status().isOk());

        verify(products).searchProducts(eq("100!%"), eq(null), eq(null), any(Pageable.class));
    }

    @Test
    void keepsLegacyProductsEndpointAsAnUnpaginatedList() throws Exception {
        when(products.findAllByOrderByNameAsc()).thenReturn(List.of(
                new Product("SKU-1", "Mouse", "Electronics", new BigDecimal("15.00"), 4)));

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Mouse"));
    }

    @Test
    void rejectsMalformedBearerTokens() throws Exception {
        mockMvc.perform(get("/api/products/admin/session")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void allowsCrossOriginDeletePreflightFromConfiguredFrontend() throws Exception {
        mockMvc.perform(options("/api/products/{id}", "b9c9ae3a-5762-4eb1-b317-3226a5a4822e")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, HttpMethod.DELETE.name()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS,
                        org.hamcrest.Matchers.containsString(HttpMethod.DELETE.name())));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor admin() {
        return jwt().jwt(token -> token.claim("roles", List.of("ROLE_ADMIN")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
}
