package com.stockpulse.users;

import static com.stockpulse.users.UserDtos.AuthResponse;
import static com.stockpulse.users.UserDtos.LoginRequest;
import static com.stockpulse.users.UserDtos.RegisterRequest;
import static com.stockpulse.users.UserDtos.UserProfile;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserApplicationService {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;

    public UserApplicationService(UserRepository users, PasswordEncoder passwordEncoder, JwtTokenService tokens) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase(java.util.Locale.ROOT);
        String displayName = request.displayName().trim();
        validateBcryptPasswordLength(request.password());
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
        }
        UserAccount customer = new UserAccount(email, displayName,
                passwordEncoder.encode(request.password()), UserRole.CUSTOMER);
        try {
            customer = users.saveAndFlush(customer);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An account with this email already exists", ex);
        }
        return response(customer);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        UserAccount account = users.findByUsernameIgnoreCase(request.identifier().trim())
                .or(() -> users.findByEmailIgnoreCase(request.identifier().trim().toLowerCase(java.util.Locale.ROOT)))
                .orElseThrow(UserApplicationService::invalidCredentials);
        if (!passwordEncoder.matches(request.password(), account.getPasswordHash())) {
            throw invalidCredentials();
        }
        return response(account);
    }

    @Transactional(readOnly = true)
    public UserProfile profile(UUID userId) {
        return users.findById(userId).map(UserProfile::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User profile not found"));
    }

    private AuthResponse response(UserAccount account) {
        JwtTokenService.IssuedToken token = tokens.issue(account);
        return new AuthResponse(token.value(), "Bearer", token.expiresAt(), UserProfile.from(account));
    }

    private static ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid username/email or password");
    }

    private static void validateBcryptPasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds the supported length");
        }
    }
}
