package com.stockpulse.users;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.util.ReflectionTestUtils;

class JwtTokenServiceTest {
    private static final String SECRET = "test-jwt-signing-secret-that-is-long-enough";

    @Test
    void issuesShortLivedRoleTokenThatDecoderValidates() {
        JwtConfiguration configuration = new JwtConfiguration();
        var key = JwtConfiguration.createSigningKey(SECRET);
        JwtTokenService service = new JwtTokenService(configuration.jwtEncoder(key));
        var decoder = configuration.jwtDecoder(key);
        UUID userId = UUID.randomUUID();
        UserAccount account = new UserAccount("person@example.com", "Customer", "hash", UserRole.CUSTOMER);
        ReflectionTestUtils.setField(account, "id", userId);

        JwtTokenService.IssuedToken issued = service.issue(account);
        var decoded = decoder.decode(issued.value());

        assertEquals(userId.toString(), decoded.getSubject());
        assertEquals(JwtTokenService.ISSUER, decoded.getIssuer().toString());
        assertEquals("ROLE_CUSTOMER", decoded.getClaimAsStringList("roles").get(0));
        assertTrue(issued.expiresAt().isAfter(Instant.now()));
        assertTrue(issued.expiresAt().isBefore(Instant.now().plusSeconds(901)));
    }

    @Test
    void rejectsTamperedTokenAndWeakSigningSecret() {
        JwtConfiguration configuration = new JwtConfiguration();
        var key = JwtConfiguration.createSigningKey(SECRET);
        JwtTokenService service = new JwtTokenService(configuration.jwtEncoder(key));
        var decoder = configuration.jwtDecoder(key);
        UserAccount account = UserAccount.admin("admin", "hash");
        ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
        String[] parts = service.issue(account).value().split("\\.");
        parts[2] = (parts[2].startsWith("A") ? "B" : "A") + parts[2].substring(1);

        assertThrows(JwtException.class, () -> decoder.decode(String.join(".", parts)));
        assertThrows(IllegalArgumentException.class, () -> JwtConfiguration.createSigningKey("too-short"));
    }
}
