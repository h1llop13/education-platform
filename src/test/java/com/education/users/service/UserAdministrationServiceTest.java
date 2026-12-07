package com.education.users.service;

import com.education.common.exception.BusinessException;
import com.education.users.dto.request.AdminUserUpdateRequest;
import com.education.users.dto.response.AdminUserResponse;
import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserAdministrationService Unit Tests")
class UserAdministrationServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserAdministrationService userAdministrationService;

    private CustomUserDetails adminDetails;
    private CustomUserDetails teacherDetails;

    @BeforeEach
    void setUp() {
        adminDetails = new CustomUserDetails(User.builder()
                .id(1L)
                .email("admin@college.test")
                .fullName("Администратор")
                .role(Role.ADMIN)
                .isActive(true)
                .build());
        teacherDetails = new CustomUserDetails(User.builder()
                .id(2L)
                .email("teacher@college.test")
                .fullName("Преподаватель")
                .role(Role.TEACHER)
                .isActive(true)
                .build());
    }

    @Test
    @DisplayName("Администратор может назначить пользователю роль преподавателя")
    void updateUser_AdminChangesRole() {
        User student = User.builder()
                .id(3L)
                .email("student@college.test")
                .fullName("Студент")
                .role(Role.STUDENT)
                .isActive(true)
                .createdAt(LocalDateTime.now())
                .build();
        when(userRepository.findById(3L)).thenReturn(Optional.of(student));
        when(userRepository.save(student)).thenReturn(student);

        AdminUserResponse response = userAdministrationService.updateUser(
                3L,
                new AdminUserUpdateRequest(Role.TEACHER, null),
                adminDetails
        );

        assertThat(response.role()).isEqualTo(Role.TEACHER);
        verify(userRepository).save(student);
    }

    @Test
    @DisplayName("Не администратор не может менять пользователей")
    void updateUser_NonAdminIsForbidden() {
        assertThatThrownBy(() -> userAdministrationService.updateUser(
                3L,
                new AdminUserUpdateRequest(Role.TEACHER, null),
                teacherDetails
        ))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("только администратору");

        verify(userRepository, never()).findById(3L);
    }

    @Test
    @DisplayName("Администратор не может снять собственные права")
    void updateUser_AdminCannotRevokeOwnAccess() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(User.builder()
                .id(1L)
                .email("admin@college.test")
                .fullName("Администратор")
                .role(Role.ADMIN)
                .isActive(true)
                .build()));

        assertThatThrownBy(() -> userAdministrationService.updateUser(
                1L,
                new AdminUserUpdateRequest(Role.STUDENT, false),
                adminDetails
        ))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("не может снять собственные права");

        verify(userRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }
}
