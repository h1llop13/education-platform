package com.education.users.dto.request;

import com.education.users.entity.Role;

public record AdminUserUpdateRequest(
        Role role,
        Boolean isActive
) {
}
