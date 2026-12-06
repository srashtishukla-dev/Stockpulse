package com.stockpulse.users;

import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AdminAccountInitializer implements ApplicationRunner {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final String username;
    private final String password;

    public AdminAccountInitializer(UserRepository users, PasswordEncoder passwordEncoder,
                                   @Value("${app.security.admin.username}") String username,
                                   @Value("${app.security.admin.password}") String password) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.username = username;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int passwordBytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (username.isBlank() || passwordBytes < 12 || passwordBytes > 72) {
            throw new IllegalStateException(
                    "ADMIN_USERNAME must not be blank and ADMIN_PASSWORD must contain 12 to 72 UTF-8 bytes");
        }
        UserAccount admin = users.findByUsernameIgnoreCase(username).orElse(null);
        if (admin == null) {
            admin = UserAccount.admin(username, passwordEncoder.encode(password));
        } else if (admin.getRole() != UserRole.ADMIN
                || !passwordEncoder.matches(password, admin.getPasswordHash())) {
            admin.configureAdmin(username, passwordEncoder.encode(password));
        }
        users.save(admin);
    }
}
