package com.stockpulse.users;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class UserApplicationServiceTest {
    private final UserRepository users = org.mockito.Mockito.mock(UserRepository.class);
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final JwtTokenService tokens = org.mockito.Mockito.mock(JwtTokenService.class);
    private final UserApplicationService service =
            new UserApplicationService(users, passwordEncoder, tokens);

    UserApplicationServiceTest() {
        when(tokens.issue(any(UserAccount.class)))
                .thenReturn(new JwtTokenService.IssuedToken("signed-access-token", Instant.now().plusSeconds(900)));
    }

    @Test
    void registrationStoresOnlyBcryptHashAndCreatesCustomerToken() {
        when(users.existsByEmailIgnoreCase("person@example.com")).thenReturn(false);
        when(users.saveAndFlush(any(UserAccount.class))).thenAnswer(invocation -> {
            UserAccount account = invocation.getArgument(0);
            ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
            return account;
        });

        UserDtos.AuthResponse response = service.register(
                new UserDtos.RegisterRequest("  Customer Name  ", " Person@Example.com ", "Secure-password-123"));

        org.mockito.ArgumentCaptor<UserAccount> saved = org.mockito.ArgumentCaptor.forClass(UserAccount.class);
        verify(users).saveAndFlush(saved.capture());
        UserAccount account = saved.getValue();
        assertEquals("person@example.com", account.getEmail());
        assertEquals("Customer Name", account.getDisplayName());
        assertEquals(UserRole.CUSTOMER, account.getRole());
        assertNotEquals("Secure-password-123", account.getPasswordHash());
        org.junit.jupiter.api.Assertions.assertTrue(
                passwordEncoder.matches("Secure-password-123", account.getPasswordHash()));
        assertEquals("signed-access-token", response.accessToken());
        assertEquals(UserRole.CUSTOMER, response.user().role());
    }

    @Test
    void duplicateEmailIsRejected() {
        when(users.existsByEmailIgnoreCase("person@example.com")).thenReturn(true);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.register(new UserDtos.RegisterRequest(
                        "Customer", "person@example.com", "Secure-password-123")));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(users, never()).saveAndFlush(any(UserAccount.class));
    }

    @Test
    void adminCanLogInWithConfiguredUsernameAndCustomerCanLogInWithEmail() {
        UserAccount customer = new UserAccount("person@example.com", "Customer",
                passwordEncoder.encode("Secure-password-123"), UserRole.CUSTOMER);
        ReflectionTestUtils.setField(customer, "id", UUID.randomUUID());
        when(users.findByUsernameIgnoreCase("person@example.com")).thenReturn(Optional.empty());
        when(users.findByEmailIgnoreCase("person@example.com")).thenReturn(Optional.of(customer));

        UserDtos.AuthResponse customerResponse =
                service.login(new UserDtos.LoginRequest("person@example.com", "Secure-password-123"));
        assertEquals(UserRole.CUSTOMER, customerResponse.user().role());

        UserAccount admin = UserAccount.admin("admin", passwordEncoder.encode("Secure-admin-password-123"));
        ReflectionTestUtils.setField(admin, "id", UUID.randomUUID());
        when(users.findByUsernameIgnoreCase("admin")).thenReturn(Optional.of(admin));
        UserDtos.AuthResponse adminResponse =
                service.login(new UserDtos.LoginRequest("admin", "Secure-admin-password-123"));
        assertEquals(UserRole.ADMIN, adminResponse.user().role());
    }

    @Test
    void invalidCredentialsUseGenericUnauthorizedResponse() {
        UserAccount customer = new UserAccount("person@example.com", "Customer",
                passwordEncoder.encode("Secure-password-123"), UserRole.CUSTOMER);
        when(users.findByUsernameIgnoreCase("person@example.com")).thenReturn(Optional.empty());
        when(users.findByEmailIgnoreCase("person@example.com")).thenReturn(Optional.of(customer));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.login(new UserDtos.LoginRequest("person@example.com", "Wrong-password-123")));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        assertEquals("Invalid username/email or password", error.getReason());
    }
}
