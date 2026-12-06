package com.stockpulse.users;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class UserDtos {
    private UserDtos() {}

    public record RegisterRequest(
            @NotBlank @Size(max = 160) String displayName,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 12, max = 72) String password) {}

    public record LoginRequest(
            @NotBlank @Size(max = 255) String identifier,
            @NotBlank @Size(max = 72) String password) {}

    public record UserProfile(UUID id, String username, String email, String displayName, UserRole role) {
        static UserProfile from(UserAccount account) {
            return new UserProfile(account.getId(), account.getUsername(), account.getEmail(),
                    account.getDisplayName(), account.getRole());
        }
    }

    public record AuthResponse(String accessToken, String tokenType, Instant expiresAt, UserProfile user) {}
}
