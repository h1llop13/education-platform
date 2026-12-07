package com.education.users.dto.response;

import com.education.users.entity.Role;

import java.time.LocalDateTime;

public record AdminUserResponse(
        Long id,
        String email,
        String fullName,
        Role role,
        Boolean isActive,
        LocalDateTime createdAt
) {
}
