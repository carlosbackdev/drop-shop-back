package com.motogear.dropshopback.users.dtd;

import com.motogear.dropshopback.users.domain.User;
import com.motogear.dropshopback.users.domain.UserRole;

import java.time.LocalDateTime;

public record AdminUserSummary(Long id, String fullName, String email, UserRole role,
                               String authProvider, LocalDateTime createdAt) {
    public static AdminUserSummary from(User user) {
        return new AdminUserSummary(user.getId(), user.getFullName(), user.getEmail(), user.getRole(),
                user.getAuthProvider(), user.getCreatedAt());
    }
}
