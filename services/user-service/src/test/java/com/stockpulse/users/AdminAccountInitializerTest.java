package com.stockpulse.users;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class AdminAccountInitializerTest {
    private final UserRepository users = mock(UserRepository.class);
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final String configuredPassword = "Secure-admin-password-123";

    @Test
    void createsConfiguredAdminWithBcryptPasswordHash() throws Exception {
        when(users.findByUsernameIgnoreCase("admin")).thenReturn(Optional.empty());

        new AdminAccountInitializer(users, passwordEncoder, "admin", configuredPassword)
                .run(mock(ApplicationArguments.class));

        ArgumentCaptor<UserAccount> saved = ArgumentCaptor.forClass(UserAccount.class);
        verify(users).save(saved.capture());
        UserAccount admin = saved.getValue();
        assertEquals("admin", admin.getUsername());
        assertEquals(UserRole.ADMIN, admin.getRole());
        assertNotEquals(configuredPassword, admin.getPasswordHash());
        assertTrue(passwordEncoder.matches(configuredPassword, admin.getPasswordHash()));
    }

    @Test
    void refreshesConfiguredAdminPasswordWithoutCreatingAnotherAccount() throws Exception {
        UserAccount existing = UserAccount.admin("admin", passwordEncoder.encode("Old-admin-password-123"));
        ReflectionTestUtils.setField(existing, "id", java.util.UUID.randomUUID());
        when(users.findByUsernameIgnoreCase("admin")).thenReturn(Optional.of(existing));
        when(users.save(any(UserAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));

        new AdminAccountInitializer(users, passwordEncoder, "admin", configuredPassword)
                .run(mock(ApplicationArguments.class));

        verify(users).save(existing);
        assertTrue(passwordEncoder.matches(configuredPassword, existing.getPasswordHash()));
        assertEquals(UserRole.ADMIN, existing.getRole());
    }
}
