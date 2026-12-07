package com.education.progress.controller;

import com.education.progress.service.ProgressService;
import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.security.CustomUserDetails;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ProgressControllerTest {

    @Mock
    private ProgressService progressService;

    @InjectMocks
    private ProgressController progressController;

    @Test
    void completeLessonReturnsNoContent() {
        CustomUserDetails student = new CustomUserDetails(User.builder()
                .id(1L)
                .email("student@college.test")
                .fullName("Тестовый студент")
                .role(Role.STUDENT)
                .isActive(true)
                .build());

        var response = progressController.completeLesson(15L, student);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(progressService).completeLesson(15L, student);
    }
}
