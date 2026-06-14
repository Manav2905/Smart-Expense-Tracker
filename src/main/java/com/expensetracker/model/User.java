package com.expensetracker.model;

import java.time.LocalDateTime;

/**
 * Represents a registered user of the system.
 * Maps to the dbo.Users table.
 *
 * passwordHash holds the SHA-256 hash, never the raw password.
 */
public class User {

    private Integer userId;
    private String username;
    private String email;
    private String passwordHash;
    private LocalDateTime createdAt;
    private boolean admin;     // mapped from dbo.Users.is_admin

    public User() {
    }

    public User(String username, String email, String passwordHash) {
        this.username = username;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    public Integer getUserId() {
        return userId;
    }

    public void setUserId(Integer userId) {
        this.userId = userId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public boolean isAdmin() {
        return admin;
    }

    public void setAdmin(boolean admin) {
        this.admin = admin;
    }

    @Override
    public String toString() {
        // Deliberately skipping passwordHash — never log credentials.
        return "User{id=" + userId +
                ", username='" + username + '\'' +
                ", email='" + email + '\'' +
                ", createdAt=" + createdAt + '}';
    }
}
