package com.education.courses.service;

import com.education.common.exception.BusinessException;
import com.education.courses.dto.LessonCreateRequest;
import com.education.courses.dto.LessonResponse;
import com.education.courses.dto.LessonUpdateRequest;
import com.education.courses.entity.Course;
import com.education.courses.entity.Lesson;
import com.education.courses.entity.LessonBlock;
import com.education.courses.entity.BlockType;
import com.education.courses.repository.CourseRepository;
import com.education.courses.repository.LessonRepository;
import com.education.progress.repository.LessonProgressRepository;
import com.education.tasks.repository.TaskAttemptRepository;
import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.security.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("LessonService Unit Tests")
class LessonServiceTest {

    @Mock
    private LessonRepository lessonRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseAccessService courseAccessService;
    @Mock private LessonProgressRepository lessonProgressRepository;
    @Mock private TaskAttemptRepository taskAttemptRepository;

    @InjectMocks
    private LessonService lessonService;

    private User teacherUser;
    private User studentUser;
    private CustomUserDetails teacherDetails;
    private CustomUserDetails studentDetails;
    private Course course;

    @BeforeEach
    void setUp() {
        teacherUser = User.builder()
                .id(1L)
                .email("teacher@test.com")
                .role(Role.TEACHER)
                .build();

        studentUser = User.builder()
                .id(2L)
                .email("student@test.com")
                .role(Role.STUDENT)
                .build();

        teacherDetails = new CustomUserDetails(teacherUser);
        studentDetails = new CustomUserDetails(studentUser);

        course = Course.builder()
                .id(100L)
                .title("Test Course")
                .author(teacherUser)
                .build();
    }

    @Test
    @DisplayName("Создание урока автором курса должно быть успешным")
    void createLesson_ByCourseAuthor_ShouldSucceed() {
        LessonCreateRequest request = LessonCreateRequest.builder()
                .title("Test Lesson")
                .description("Description")
                .orderIndex(1)
                .build();

        when(courseRepository.findById(100L)).thenReturn(Optional.of(course));
        when(lessonRepository.save(any(Lesson.class))).thenAnswer(invocation -> {
            Lesson lesson = invocation.getArgument(0);
            lesson.setId(200L);
            lesson.setBlocks(new ArrayList<>()); // <-- ДОБАВИТЬ ЭТУ СТРОКУ
            return lesson;
        });

        LessonResponse response = lessonService.createLesson(100L, request, teacherDetails);

        assertThat(response).isNotNull();
        assertThat(response.getTitle()).isEqualTo("Test Lesson");
        verify(lessonRepository, times(1)).save(any(Lesson.class));
    }

    @Test
    @DisplayName("Создание урока не автором курса должно быть запрещено")
    void createLesson_ByNonAuthor_ShouldThrowForbidden() {
        LessonCreateRequest request = LessonCreateRequest.builder()
                .title("Test Lesson")
                .description("Description")
                .orderIndex(1)
                .build();


        when(courseRepository.findById(100L)).thenReturn(Optional.of(course));
        doThrow(new BusinessException("FORBIDDEN", "У вас нет прав на изменение этого курса"))
                .when(courseAccessService).checkEditAccess(100L, studentDetails);

        assertThatThrownBy(() -> lessonService.createLesson(100L, request, studentDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("У вас нет прав на изменение этого курса");

        verify(lessonRepository, never()).save(any(Lesson.class));
    }

    @Test
    @DisplayName("Обновление урока автором курса должно быть успешным")
    void updateLesson_ByCourseAuthor_ShouldSucceed() {
        Lesson lesson = Lesson.builder()
                .id(200L)
                .course(course)
                .title("Old Title")
                .orderIndex(1)
                .blocks(new ArrayList<>()) // <-- ДОБАВИТЬ ЭТУ СТРОКУ
                .build();

        LessonUpdateRequest request = LessonUpdateRequest.builder()
                .title("New Title")
                .orderIndex(2)
                .build();

        when(lessonRepository.findById(200L)).thenReturn(Optional.of(lesson));
        when(lessonRepository.findByCourseIdOrderByOrderIndexAsc(100L)).thenReturn(List.of(lesson));

        LessonResponse response = lessonService.updateLesson(200L, request, teacherDetails);

        assertThat(response).isNotNull();
        assertThat(response.getTitle()).isEqualTo("New Title");
        assertThat(response.getOrderIndex()).isEqualTo(1);
    }

    @Test
    @DisplayName("Удаление урока не автором курса должно быть запрещено")
    void deleteLesson_ByNonAuthor_ShouldThrowForbidden() {
        Lesson lesson = Lesson.builder()
                .id(200L)
                .course(course)
                .build();

        when(lessonRepository.findById(200L)).thenReturn(Optional.of(lesson));

        doThrow(new BusinessException("FORBIDDEN", "У вас нет прав на изменение этого курса"))
                .when(courseAccessService).checkEditAccess(100L, studentDetails);

        assertThatThrownBy(() -> lessonService.deleteLesson(200L, studentDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("У вас нет прав на изменение этого курса");

        verify(lessonRepository, never()).delete(any(Lesson.class));
    }

    @Test
    void deleteLesson_WithHistoryIsRejected() {
        Lesson lesson = Lesson.builder().id(200L).course(course).build();
        when(lessonRepository.findById(200L)).thenReturn(Optional.of(lesson));
        when(lessonProgressRepository.existsByLessonId(200L)).thenReturn(true);
        assertThatThrownBy(() -> lessonService.deleteLesson(200L, teacherDetails))
                .isInstanceOf(BusinessException.class).hasMessageContaining("историей обучения");
        verify(lessonRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Студент не получает правильный ответ из содержимого тестового блока")
    void getLessonsByCourse_ForStudent_ShouldHideCorrectAnswer() {
        Lesson lesson = Lesson.builder()
                .id(200L)
                .course(course)
                .title("Тест")
                .orderIndex(1)
                .isPublished(true)
                .build();
        lesson.setBlocks(List.of(LessonBlock.builder()
                .id(300L)
                .lesson(lesson)
                .blockType(BlockType.TEST)
                .content(Map.of("question", "2 + 2?", "correctAnswer", "4"))
                .orderIndex(1)
                .build()));
        when(courseRepository.getReferenceById(100L)).thenReturn(course);
        when(lessonRepository.findByCourseIdOrderByOrderIndexAsc(100L)).thenReturn(List.of(lesson));

        LessonResponse response = lessonService.getLessonsByCourse(100L, studentDetails).getFirst();

        assertThat(response.getBlocks().getFirst().getContent())
                .containsEntry("question", "2 + 2?")
                .doesNotContainKey("correctAnswer");
    }
}
