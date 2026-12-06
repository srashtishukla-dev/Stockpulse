package com.stockpulse.users;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "user_accounts")
public class UserAccount {
    @Id
    @GeneratedValue
    private UUID id;

    @Column(unique = true, length = 80)
    private String username;

    @Column(unique = true, length = 255)
    private String email;

    @Column(nullable = false, length = 160)
    private String displayName;

    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private UserRole role;

    protected UserAccount() {}

    public UserAccount(String email, String displayName, String passwordHash, UserRole role) {
        this.email = email;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.role = role;
    }

    public static UserAccount admin(String username, String passwordHash) {
        UserAccount account = new UserAccount(null, "Administrator", passwordHash, UserRole.ADMIN);
        account.username = username;
        return account;
    }

    public void configureAdmin(String username, String passwordHash) {
        this.username = username;
        this.displayName = "Administrator";
        this.passwordHash = passwordHash;
        this.role = UserRole.ADMIN;
    }

    public UUID getId() { return id; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getDisplayName() { return displayName; }
    public String getPasswordHash() { return passwordHash; }
    public UserRole getRole() { return role; }
}
