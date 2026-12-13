package com.education.progress.service;

import com.education.common.exception.BusinessException;
import com.education.courses.repository.CourseRepository;
import com.education.courses.repository.CourseEnrollmentRepository;
import com.education.courses.entity.CourseEnrollment;
import com.education.courses.repository.LessonRepository;
import com.education.courses.service.CourseAccessService;
import com.education.courses.entity.Course;
import com.education.courses.entity.Lesson;
import com.education.progress.entity.LessonProgress;
import com.education.progress.repository.LessonProgressRepository;
import com.education.tasks.repository.TaskAttemptRepository;
import com.education.tasks.repository.TaskRepository;
import com.education.tasks.entity.Task;
import com.education.tasks.entity.AttemptStatus;
import com.education.tasks.practice.Practice;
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

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProgressService Unit Tests")
class ProgressServiceTest {

    @Mock private LessonProgressRepository lessonProgressRepository;
    @Mock private LessonRepository lessonRepository;
    @Mock private CourseRepository courseRepository;
    @Mock private CourseEnrollmentRepository courseEnrollmentRepository;
    @Mock private TaskRepository taskRepository;
    @Mock private TaskAttemptRepository taskAttemptRepository;
    @Mock private UserRepository userRepository;
    @Mock private CourseAccessService courseAccessService;

    @InjectMocks private ProgressService progressService;

    private User student;
    private CustomUserDetails studentDetails;

    @BeforeEach
    void setUp() {
        student = User.builder().id(2L).role(Role.STUDENT).build();
        studentDetails = new CustomUserDetails(student);
    }

    @Test
    void requiredPracticeMustBeAcceptedEvenIfAnotherTaskWasAttempted() {
        var lesson = Lesson.builder().id(100L).course(Course.builder().id(10L).build()).isPublished(true).build();
        var task = Task.builder().id(7L).practice(new Practice(Practice.Language.JAVA, "solve", List.of(), List.of(), true)).build();
        when(lessonRepository.findById(100L)).thenReturn(Optional.of(lesson));
        when(taskRepository.countByLessonId(100L)).thenReturn(2L);
        when(taskRepository.findByLessonIdOrderByCreatedAtAsc(100L)).thenReturn(List.of(task, new Task()));
        assertThatThrownBy(() -> progressService.completeLesson(100L, studentDetails))
                .isInstanceOf(BusinessException.class).hasMessageContaining("обязательные задания");
        verify(lessonProgressRepository, never()).save(any());
        when(taskAttemptRepository.existsByTask_IdAndUser_IdAndStatus(7L, 2L, AttemptStatus.CORRECT)).thenReturn(true);
        when(taskAttemptRepository.existsByTask_Lesson_IdAndUser_Id(100L, 2L)).thenReturn(true);
        when(userRepository.findById(2L)).thenReturn(Optional.of(student));
        progressService.completeLesson(100L, studentDetails);
        verify(lessonProgressRepository).save(argThat(progress -> progress.getIsCompleted()));
    }

    @Test
    @DisplayName("Нельзя завершить урок с заданиями, если не было ни одной попытки")
    void completeLesson_WithTasksButNoAttempts_ShouldThrowForbidden() {
        User teacher = User.builder().id(1L).role(Role.TEACHER).build();
        Course course = Course.builder().id(10L).author(teacher).build();
        Lesson lesson = Lesson.builder().id(100L).course(course).isPublished(true).build();
        when(lessonRepository.findById(100L)).thenReturn(Optional.of(lesson));
        when(taskRepository.countByLessonId(100L)).thenReturn(2L);
        when(taskAttemptRepository.existsByTask_Lesson_IdAndUser_Id(100L, 2L)).thenReturn(false);

        assertThatThrownBy(() -> progressService.completeLesson(100L, studentDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("необходимо выполнить хотя бы одно задание");

        verify(lessonProgressRepository, never()).save(any());
    }

    @Test
    @DisplayName("Мой прогресс содержит только завершённые уроки текущего студента")
    void getMyProgress_ShouldReturnCompletedLessonIds() {
        Lesson completedLesson = Lesson.builder().id(100L).build();
        LessonProgress completedProgress = LessonProgress.builder()
                .lesson(completedLesson)
                .user(student)
                .isCompleted(true)
                .build();
        when(lessonProgressRepository.findByUserIdAndIsCompletedTrue(2L))
                .thenReturn(List.of(completedProgress));

        var response = progressService.getMyProgress(studentDetails);

        assertThat(response.completedLessonIds()).containsExactly(100L);
    }

    @Test
    void courseProgress_OnlyCountsPublishedLessonsAndIncludesEnrolledStudents() {
        User teacher = User.builder().id(1L).role(Role.TEACHER).build();
        User newcomer = User.builder().id(3L).role(Role.STUDENT).build();
        Course course = Course.builder().id(10L).author(teacher).build();
        Lesson published = Lesson.builder().id(100L).course(course).isPublished(true).build();
        Lesson hidden = Lesson.builder().id(101L).course(course).isPublished(false).build();
        when(courseRepository.findById(10L)).thenReturn(Optional.of(course));
        when(lessonRepository.countByCourseIdAndIsPublishedTrue(10L)).thenReturn(1L);
        when(lessonProgressRepository.findByLesson_Course_Id(10L)).thenReturn(List.of(
                LessonProgress.builder().user(student).lesson(published).isCompleted(true).build(),
                LessonProgress.builder().user(student).lesson(hidden).isCompleted(true).build()));
        when(courseEnrollmentRepository.findByCourseId(10L)).thenReturn(List.of(
                CourseEnrollment.builder().course(course).user(newcomer).build()));

        var result = progressService.getCourseStudentsProgress(10L, new CustomUserDetails(teacher));
        assertThat(result).hasSize(2);
        assertThat(result).filteredOn(item -> item.userId().equals(2L))
                .singleElement().satisfies(item -> {
                    assertThat(item.completedLessonsCount()).isEqualTo(1);
                    assertThat(item.progressPercentage()).isEqualTo(100.0);
                });
        assertThat(result).filteredOn(item -> item.userId().equals(3L))
                .singleElement().satisfies(item -> assertThat(item.progressPercentage()).isZero());
    }
}
