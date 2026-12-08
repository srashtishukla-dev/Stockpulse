package com.stockpulse.orders;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockpulse.events.OrderCreatedEvent;
import java.util.List;
import java.util.UUID;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import javax.crypto.SecretKey;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(OrderController.class)
@Import({SecurityConfiguration.class, WebConfiguration.class})
@TestPropertySource(properties = {
        "app.jwt.secret=test-jwt-signing-secret-that-is-long-enough",
        "app.cors.allowed-origin=http://localhost:5173",
        "app.kafka.order-created-topic=order.created"
})
class OrderSecurityTest {
    private static final String TEST_SECRET = "test-jwt-signing-secret-that-is-long-enough";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderRepository repository;

    @MockitoBean
    private OrderApplicationService service;

    @MockitoBean
    private KafkaTemplate<String, Object> kafka;

    @BeforeEach
    void setUpStatusSummaries() {
        when(repository.countStatusSummary(eq(OrderStatus.PENDING), eq(OrderStatus.CONFIRMED),
                eq(OrderStatus.REJECTED)))
                .thenReturn(new OrderStatusCounts(0, 0, 0));
        when(repository.countStatusSummaryByCustomerId(any(UUID.class), eq(OrderStatus.PENDING),
                eq(OrderStatus.CONFIRMED), eq(OrderStatus.REJECTED)))
                .thenReturn(new OrderStatusCounts(0, 0, 0));
    }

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
    void customerOrderListIsScopedToAuthenticatedCustomer() throws Exception {
        UUID customerId = UUID.randomUUID();
        when(repository.findAllByCustomerId(org.mockito.ArgumentMatchers.eq(customerId),
                any(Pageable.class))).thenAnswer(invocation ->
                Page.empty(invocation.getArgument(1)));

        mockMvc.perform(get("/api/orders").with(customer(customerId)))
                .andExpect(status().isOk());
        verify(repository).findAllByCustomerId(org.mockito.ArgumentMatchers.eq(customerId),
                any(Pageable.class));
        org.mockito.Mockito.verify(repository, org.mockito.Mockito.never()).findAll(any(Pageable.class));
    }

    @Test
    void adminOrderListIsUnscoped() throws Exception {
        when(repository.findAll(any(Pageable.class))).thenAnswer(invocation ->
                Page.empty(invocation.getArgument(0)));
        mockMvc.perform(get("/api/orders").with(admin()))
                .andExpect(status().isOk());
        verify(repository).findAll(any(Pageable.class));
    }

    @Test
    void rejectsInvalidOrderFiltersAndPagination() throws Exception {
        UUID customerId = UUID.randomUUID();

        mockMvc.perform(get("/api/orders?status=COMPLETE").with(customer(customerId)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/orders?page=-1").with(customer(customerId)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/orders?size=101").with(customer(customerId)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlyCustomersCanCreateOrdersAndBearerTokensAreRequired() throws Exception {
        String body = """
                {"productId":"b9c9ae3a-5762-4eb1-b317-3226a5a4822e","quantity":1}
                """;
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.fromString("b9c9ae3a-5762-4eb1-b317-3226a5a4822e");
        UUID orderId = UUID.randomUUID();
        OrderEntity order = new OrderEntity(customerId, productId, 1);
        org.springframework.test.util.ReflectionTestUtils.setField(order, "id", orderId);
        when(service.create(customerId, productId, 1)).thenReturn(order);
        when(kafka.send(eq("order.created"), eq(orderId.toString()), any(OrderCreatedEvent.class)))
                .thenReturn(CompletableFuture.<SendResult<String, Object>>completedFuture(null));

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/orders").with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/orders").with(customer(customerId))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor customer(UUID id) {
        return jwt().jwt(token -> token.subject(id.toString()).claim("roles", List.of("ROLE_CUSTOMER")))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor admin() {
        return jwt().jwt(token -> token.claim("roles", List.of("ROLE_ADMIN")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
}
