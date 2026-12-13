package com.education.tasks.service;

import com.education.common.exception.BusinessException;
import com.education.courses.entity.Course;
import com.education.courses.entity.Lesson;
import com.education.courses.entity.LessonBlock;
import com.education.courses.entity.BlockType;
import com.education.courses.repository.LessonBlockRepository;
import com.education.courses.repository.LessonRepository;
import com.education.courses.service.CourseAccessService;
import com.education.tasks.dto.TaskAttemptRequest;
import com.education.tasks.dto.TaskCreateRequest;
import com.education.tasks.entity.AttemptStatus;
import com.education.tasks.entity.Task;
import com.education.tasks.entity.TaskType;
import com.education.tasks.repository.TaskAttemptRepository;
import com.education.tasks.repository.TaskRepository;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("TaskService Unit Tests")
class TaskServiceTest {

    @Mock private TaskRepository taskRepository;
    @Mock private TaskAttemptRepository taskAttemptRepository;
    @Mock private LessonRepository lessonRepository;
    @Mock private LessonBlockRepository lessonBlockRepository;
    @Mock private UserRepository userRepository;
    @Mock private CourseAccessService courseAccessService;

    @InjectMocks private TaskService taskService;

    private User teacher;
    private User student;
    private CustomUserDetails teacherDetails;
    private CustomUserDetails studentDetails;
    private Lesson lesson;

    @BeforeEach
    void setUp() {
        teacher = User.builder().id(1L).role(Role.TEACHER).build();
        student = User.builder().id(2L).role(Role.STUDENT).build();
        teacherDetails = new CustomUserDetails(teacher);
        studentDetails = new CustomUserDetails(student);

        Course course = Course.builder().id(10L).author(teacher).build();
        lesson = Lesson.builder().id(100L).course(course).isPublished(true).build();
    }

    @Test
    @DisplayName("Студент не может создать задание")
    void createTask_ByStudent_ShouldThrowForbidden() {
        TaskCreateRequest request = new TaskCreateRequest(1L, TaskType.SHORT_TEXT, "Condition", "Answer", null);

        assertThatThrownBy(() -> taskService.createTask(100L, request, studentDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Студенты не могут создавать задания");
    }

    @Test
    @DisplayName("Проверка короткого текста должна быть регистронезависимой и игнорировать лишние пробелы")
    void submitAttempt_ShortText_ShouldNormalizeAndCheck() {
        Task task = Task.builder()
                .id(1L)
                .lesson(lesson)
                .taskType(TaskType.SHORT_TEXT)
                .correctAnswer("  Spring Boot  ")
                .build();

        TaskAttemptRequest request = new TaskAttemptRequest("spring boot");

        when(taskRepository.findForUpdateById(1L)).thenReturn(Optional.of(task));
        when(userRepository.findById(2L)).thenReturn(Optional.of(student));

        var response = taskService.submitAttempt(1L, request, studentDetails);

        assertThat(response.status()).isEqualTo(AttemptStatus.CORRECT);
        verify(taskAttemptRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("Тест с одним выбором сохраняет варианты, но не возвращает правильный ответ")
    void createTask_SingleChoice_ShouldSaveOptionsWithoutCorrectAnswerInResponse() {
        LessonBlock testBlock = LessonBlock.builder()
                .id(200L)
                .lesson(lesson)
                .blockType(BlockType.TEST)
                .build();
        TaskCreateRequest request = new TaskCreateRequest(
                200L,
                TaskType.SINGLE_CHOICE_TEST,
                "Какой язык работает в JVM?",
                "Java",
                List.of("Java", "Python", "Go")
        );

        when(lessonRepository.findById(100L)).thenReturn(Optional.of(lesson));
        when(lessonBlockRepository.findById(200L)).thenReturn(Optional.of(testBlock));
        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> {
            Task task = invocation.getArgument(0);
            task.setId(1L);
            return task;
        });

        var response = taskService.createTask(100L, request, teacherDetails);

        assertThat(response.lessonBlockId()).isEqualTo(200L);
        assertThat(response.options()).containsExactly("Java", "Python", "Go");
    }

    @Test
    @DisplayName("Правильный ответ теста должен быть среди вариантов")
    void createTask_SingleChoiceWithMissingCorrectOption_ShouldThrowException() {
        LessonBlock testBlock = LessonBlock.builder()
                .id(200L)
                .lesson(lesson)
                .blockType(BlockType.TEST)
                .build();
        TaskCreateRequest request = new TaskCreateRequest(
                200L,
                TaskType.SINGLE_CHOICE_TEST,
                "Вопрос",
                "Java",
                List.of("Python", "Go")
        );

        when(lessonRepository.findById(100L)).thenReturn(Optional.of(lesson));
        when(lessonBlockRepository.findById(200L)).thenReturn(Optional.of(testBlock));

        assertThatThrownBy(() -> taskService.createTask(100L, request, teacherDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Правильный ответ должен совпадать");
    }

    @Test
    @DisplayName("Преподаватель не может отправить попытку вместо студента")
    void submitAttempt_ByTeacher_ShouldThrowForbidden() {
        assertThatThrownBy(() -> taskService.submitAttempt(1L, new TaskAttemptRequest("Ответ"), teacherDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Только студенты могут отправлять ответы");

        verifyNoInteractions(taskRepository, taskAttemptRepository);
    }
}
