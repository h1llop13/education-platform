package com.education.courses.service;

import com.education.common.exception.BusinessException;
import com.education.courses.dto.InvitationRequest;
import com.education.courses.dto.InvitationResponse;
import com.education.courses.entity.Course;
import com.education.courses.entity.CourseEnrollment;
import com.education.courses.entity.CourseInvitation;
import com.education.courses.entity.CourseVisibility;
import com.education.courses.entity.InvitationStatus;
import com.education.courses.repository.CourseEnrollmentRepository;
import com.education.courses.repository.CourseInvitationRepository;
import com.education.courses.repository.CourseRepository;
import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InvitationServiceTest {
    @Mock private CourseRepository courseRepository;
    @Mock private CourseInvitationRepository invitationRepository;
    @Mock private CourseEnrollmentRepository enrollmentRepository;
    @Mock private UserRepository userRepository;
    @Mock private CourseAccessService courseAccessService;
    @InjectMocks private InvitationService invitationService;

    @Test
    void expiredInvitationDoesNotPreventReinvitation() {
        User teacher = User.builder().id(1L).role(Role.TEACHER).build();
        Course course = Course.builder().id(10L).author(teacher).visibility(CourseVisibility.PRIVATE).build();
        CourseInvitation expired = CourseInvitation.builder().status(InvitationStatus.PENDING).build();
        when(courseRepository.findById(10L)).thenReturn(Optional.of(course));
        when(invitationRepository.findByCourseIdAndEmailAndStatusAndExpiresAtLessThanEqual(
                eq(10L), eq("student@example.com"), eq(InvitationStatus.PENDING), any(LocalDateTime.class)))
                .thenReturn(List.of(expired));
        when(invitationRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        invitationService.createInvitation(10L, new InvitationRequest("student@example.com"), new CustomUserDetails(teacher));

        assertThat(expired.getStatus()).isEqualTo(InvitationStatus.EXPIRED);
        verify(invitationRepository).save(any(CourseInvitation.class));
    }

    @Test
    void expiredAcceptanceRecordsExpirationBeforeRejecting() throws Exception {
        User student = User.builder().id(2L).role(Role.STUDENT).email("student@example.com").build();
        CourseInvitation invitation = CourseInvitation.builder().status(InvitationStatus.PENDING)
                .expiresAt(LocalDateTime.now().minusDays(1)).build();
        when(invitationRepository.findByToken("expired")).thenReturn(Optional.of(invitation));
        assertThatThrownBy(() -> invitationService.acceptInvitation("expired", new CustomUserDetails(student)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("истёк");
        assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.EXPIRED);
        assertThat(InvitationService.class.getMethod("acceptInvitation", String.class, CustomUserDetails.class)
                .getAnnotation(Transactional.class).noRollbackFor()).contains(BusinessException.class);
    }

    @Test
    void editorCanRetrieveOnlyActiveInvitationLinks() {
        User teacher = User.builder().id(1L).role(Role.TEACHER).build();
        CustomUserDetails principal = new CustomUserDetails(teacher);
        LocalDateTime now = LocalDateTime.now();
        CourseInvitation active = CourseInvitation.builder().status(InvitationStatus.PENDING)
                .expiresAt(now.plusDays(1)).token("active").build();
        CourseInvitation expired = CourseInvitation.builder().status(InvitationStatus.PENDING)
                .expiresAt(now.minusDays(1)).token("expired").build();
        CourseInvitation accepted = CourseInvitation.builder().status(InvitationStatus.ACCEPTED)
                .expiresAt(now.plusDays(1)).token("accepted").build();
        when(invitationRepository.findByCourseId(10L)).thenReturn(List.of(active, expired, accepted));

        List<InvitationResponse> responses = invitationService.getCourseInvitations(10L, principal);

        verify(courseAccessService).checkEditAccess(10L, principal);
        assertThat(responses).extracting(InvitationResponse::token).containsExactly("active", null, null);
    }

    @Test
    void invitationEnrolsMatchingAccountAndCannotBeReused() {
        User student = User.builder().id(2L).role(Role.STUDENT).email("STUDENT@example.com").build();
        Course course = Course.builder().id(10L).build();
        CourseInvitation invitation = CourseInvitation.builder().course(course).email("student@example.com")
                .status(InvitationStatus.PENDING).expiresAt(LocalDateTime.now().plusDays(1)).build();
        when(invitationRepository.findByToken("link-token")).thenReturn(Optional.of(invitation));

        invitationService.acceptInvitation("link-token", new CustomUserDetails(student));

        verify(enrollmentRepository).save(any(CourseEnrollment.class));
        assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        assertThatThrownBy(() -> invitationService.acceptInvitation("link-token", new CustomUserDetails(student)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("недействительно");
        verify(enrollmentRepository, times(1)).save(any(CourseEnrollment.class));
    }

    @Test
    void invitationRejectsAnotherEmailWithoutEnrolling() {
        User student = User.builder().id(2L).role(Role.STUDENT).email("other@example.com").build();
        CourseInvitation invitation = CourseInvitation.builder().email("student@example.com")
                .status(InvitationStatus.PENDING).expiresAt(LocalDateTime.now().plusDays(1)).build();
        when(invitationRepository.findByToken("link-token")).thenReturn(Optional.of(invitation));

        assertThatThrownBy(() -> invitationService.acceptInvitation("link-token", new CustomUserDetails(student)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("другого email");
        verify(enrollmentRepository, never()).save(any());
        assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.PENDING);
    }
}
