package com.stockpulse.users;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static com.stockpulse.users.UserDtos.*;

@WebMvcTest({AuthController.class, UserProfileController.class})
@Import({JwtConfiguration.class, UserSecurityConfiguration.class, UserWebConfiguration.class})
@TestPropertySource(properties = {
        "app.jwt.secret=test-jwt-signing-secret-that-is-long-enough",
        "app.cors.allowed-origin=http://localhost:5173"
})
class UserSecurityTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserApplicationService service;

    @Test
    void exposesValidatedCustomerRegistrationEndpoint() throws Exception {
        when(service.register(any(RegisterRequest.class))).thenReturn(authResponse(UserRole.CUSTOMER));

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"displayName":"Customer","email":"person@example.com","password":"Secure-password-123"}
                                """))
                .andExpect(status().isCreated());

        verify(service).register(any(RegisterRequest.class));
    }

    @Test
    void profileRequiresAuthenticatedCustomerOrAdmin() throws Exception {
        UUID userId = UUID.randomUUID();
        when(service.profile(userId)).thenReturn(new UserProfile(
                userId, null, "person@example.com", "Customer", UserRole.CUSTOMER));

        mockMvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/users/me").with(jwt().jwt(token -> token
                        .subject(userId.toString()).claim("roles", List.of("ROLE_CUSTOMER")))
                        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk());

        verify(service).profile(userId);
    }

    @Test
    void rejectsInvalidBearerToken() throws Exception {
        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
    }

    private static AuthResponse authResponse(UserRole role) {
        return new AuthResponse("test-token", "Bearer", Instant.now().plusSeconds(900),
                new UserProfile(UUID.randomUUID(), null, "person@example.com", "Customer", role));
    }
}
