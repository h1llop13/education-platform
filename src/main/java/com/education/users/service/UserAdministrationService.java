package com.education.users.service;

import com.education.common.exception.BusinessException;
import com.education.users.dto.request.AdminUserUpdateRequest;
import com.education.users.dto.response.AdminUserResponse;
import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserAdministrationService {

    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public List<AdminUserResponse> getUsers(CustomUserDetails userDetails) {
        requireAdmin(userDetails);

        return userRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public AdminUserResponse updateUser(Long userId, AdminUserUpdateRequest request,
                                        CustomUserDetails userDetails) {
        requireAdmin(userDetails);
        if (request.role() == null && request.isActive() == null) {
            throw new BusinessException("USER_UPDATE_EMPTY", "Нужно указать роль или статус активности");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", "Пользователь не найден"));

        if (userId.equals(userDetails.getId())
                && ((request.role() != null && request.role() != Role.ADMIN)
                || Boolean.FALSE.equals(request.isActive()))) {
            throw new BusinessException(
                    "CANNOT_REVOKE_OWN_ADMIN_ACCESS",
                    "Администратор не может снять собственные права или деактивировать свой аккаунт"
            );
        }

        if (request.role() != null) {
            user.setRole(request.role());
        }
        if (request.isActive() != null) {
            user.setIsActive(request.isActive());
        }

        return toResponse(userRepository.save(user));
    }

    private void requireAdmin(CustomUserDetails userDetails) {
        if (userDetails == null || !Role.ADMIN.name().equals(userDetails.getRole())) {
            throw new BusinessException("FORBIDDEN", "Управление пользователями доступно только администратору");
        }
    }

    private AdminUserResponse toResponse(User user) {
        return new AdminUserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getIsActive(),
                user.getCreatedAt()
        );
    }
}
