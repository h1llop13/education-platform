package com.education.courses.service;

import com.education.common.exception.BusinessException;
import com.education.courses.dto.CourseCreateRequest;
import com.education.courses.dto.CourseResponse;
import com.education.courses.dto.CourseUpdateRequest;
import com.education.courses.entity.Course;
import com.education.courses.entity.CourseStatus;
import com.education.courses.entity.CourseVisibility;
import com.education.courses.repository.CourseRepository;
import com.education.courses.repository.LessonRepository;
import com.education.courses.repository.LessonBlockRepository;
import com.education.courses.entity.Lesson;
import com.education.courses.entity.LessonBlock;
import com.education.courses.entity.BlockType;
import com.education.tasks.entity.Task;
import com.education.tasks.entity.TaskType;
import com.education.tasks.repository.TaskRepository;
import com.education.files.service.FileService;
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
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("CourseService Unit Tests")
class CourseServiceTest {

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CourseAccessService courseAccessService;
    @Mock private LessonRepository lessonRepository;
    @Mock private LessonBlockRepository lessonBlockRepository;
    @Mock private TaskRepository taskRepository;
    @Mock private FileService fileService;

    @InjectMocks
    private CourseService courseService;

    private User teacherUser;
    private User studentUser;
    private User adminUser;
    private CustomUserDetails teacherDetails;
    private CustomUserDetails studentDetails;
    private CustomUserDetails adminDetails;

    @BeforeEach
    void setUp() {
        teacherUser = User.builder()
                .id(1L)
                .email("teacher@test.com")
                .fullName("Teacher User")
                .role(Role.TEACHER)
                .build();

        studentUser = User.builder()
                .id(2L)
                .email("student@test.com")
                .fullName("Student User")
                .role(Role.STUDENT)
                .build();

        adminUser = User.builder()
                .id(3L)
                .email("admin@test.com")
                .fullName("Admin User")
                .role(Role.ADMIN)
                .build();

        teacherDetails = new CustomUserDetails(teacherUser);
        studentDetails = new CustomUserDetails(studentUser);
        adminDetails = new CustomUserDetails(adminUser);
    }

    @Test
    @DisplayName("Создание курса преподавателем должно быть успешным")
    void createCourse_ByTeacher_ShouldSucceed() {
        CourseCreateRequest request = new CourseCreateRequest(
                "Test Course",
                "Description",
                "cover.jpg",
                "Mathematics",
                CourseVisibility.PUBLIC
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(teacherUser));
        when(courseRepository.save(any(Course.class))).thenAnswer(invocation -> {
            Course course = invocation.getArgument(0);
            course.setId(100L);
            course.setCreatedAt(LocalDateTime.now());
            return course;
        });

        CourseResponse response = courseService.createCourse(request, 1L);

        assertThat(response).isNotNull();
        assertThat(response.title()).isEqualTo("Test Course");
        assertThat(response.status()).isEqualTo(CourseStatus.DRAFT);
        verify(courseRepository, times(1)).save(any(Course.class));
    }

    @Test
    @DisplayName("Создание курса студентом должно быть запрещено")
    void createCourse_ByStudent_ShouldThrowForbidden() {
        CourseCreateRequest request = new CourseCreateRequest(
                "Test Course",
                "Description",
                "cover.jpg",
                "Mathematics",
                CourseVisibility.PUBLIC
        );

        when(userRepository.findById(2L)).thenReturn(Optional.of(studentUser));

        assertThatThrownBy(() -> courseService.createCourse(request, 2L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Только преподаватели и администраторы могут создавать курсы");

        verify(courseRepository, never()).save(any(Course.class));
    }

    @Test
    @DisplayName("Редактирование курса автором должно быть успешным")
    void updateCourse_ByAuthor_ShouldSucceed() {
        Course course = Course.builder()
                .id(100L)
                .title("Old Title")
                .description("Old Description")
                .author(teacherUser)
                .status(CourseStatus.DRAFT)
                .build();

        CourseUpdateRequest request = new CourseUpdateRequest(
                "New Title",
                "New Description",
                "new-cover.jpg",
                "Physics",
                CourseVisibility.PUBLIC
        );

        when(courseRepository.findById(100L)).thenReturn(Optional.of(course));
        when(courseRepository.save(any(Course.class))).thenReturn(course);

        CourseResponse response = courseService.updateCourse(100L, request, teacherDetails);

        assertThat(response).isNotNull();
        verify(courseRepository, times(1)).save(course);
    }

    @Test
    @DisplayName("Редактирование курса не автором должно быть запрещено")
    void updateCourse_ByNonAuthor_ShouldThrowForbidden() {
        Course course = Course.builder()
                .id(100L)
                .title("Old Title")
                .author(teacherUser)
                .build();

        CourseUpdateRequest request = new CourseUpdateRequest(
                "New Title",
                "New Description",
                "new-cover.jpg",
                "Physics",
                CourseVisibility.PUBLIC
        );

        when(courseRepository.findById(100L)).thenReturn(Optional.of(course));
        doThrow(new BusinessException("FORBIDDEN", "Только автор курса или администратор может редактировать"))
                .when(courseAccessService).checkEditAccess(100L, studentDetails);

        assertThatThrownBy(() -> courseService.updateCourse(100L, request, studentDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Только автор курса или администратор может редактировать");

        verify(courseRepository, never()).save(any(Course.class));
    }

    @Test
    @DisplayName("Редактирование курса администратором должно быть успешным")
    void updateCourse_ByAdmin_ShouldSucceed() {
        Course course = Course.builder()
                .id(100L)
                .title("Old Title")
                .author(teacherUser)
                .build();

        CourseUpdateRequest request = new CourseUpdateRequest(
                "New Title",
                "New Description",
                "new-cover.jpg",
                "Physics",
                CourseVisibility.PUBLIC
        );

        when(courseRepository.findById(100L)).thenReturn(Optional.of(course));
        when(courseRepository.save(any(Course.class))).thenReturn(course);

        CourseResponse response = courseService.updateCourse(100L, request, adminDetails);

        assertThat(response).isNotNull();
        verify(courseRepository, times(1)).save(course);
    }

    @Test
    @DisplayName("Публикация курса автором должна быть успешной")
    void publishCourse_ByAuthor_ShouldSucceed() {
        Course course = Course.builder()
                .id(100L)
                .title("Test Course")
                .author(teacherUser)
                .status(CourseStatus.DRAFT)
                .build();

        when(courseRepository.findById(100L)).thenReturn(Optional.of(course));
        when(courseRepository.save(any(Course.class))).thenReturn(course);

        CourseResponse response = courseService.publishCourse(100L, teacherDetails);

        assertThat(response).isNotNull();
        assertThat(course.getStatus()).isEqualTo(CourseStatus.PUBLISHED);
    }

    @Test
    @DisplayName("Архивирование курса автором должно сохранять историю курса")
    void archiveCourse_ByAuthor_ShouldSetArchivedStatus() {
        Course course = Course.builder()
                .id(100L)
                .title("Test Course")
                .author(teacherUser)
                .status(CourseStatus.PUBLISHED)
                .build();

        when(courseRepository.findById(100L)).thenReturn(Optional.of(course));
        when(courseRepository.save(course)).thenReturn(course);

        CourseResponse response = courseService.archiveCourse(100L, teacherDetails);

        assertThat(response.status()).isEqualTo(CourseStatus.ARCHIVED);
        assertThat(course.getStatus()).isEqualTo(CourseStatus.ARCHIVED);
        verify(courseAccessService).checkEditAccess(100L, teacherDetails);
        verify(courseRepository).save(course);
    }

    @Test
    @DisplayName("Копирование курса должно создать независимую копию с новым автором")
    void copyCourse_ShouldCreateIndependentCopy() {
        Course original = Course.builder()
                .id(100L)
                .title("Original Course")
                .description("Original Description")
                .author(teacherUser)
                .status(CourseStatus.PUBLISHED)
                .build();

        User newAuthor = User.builder()
                .id(4L)
                .email("newteacher@test.com")
                .role(Role.TEACHER)
                .build();

        when(courseRepository.findById(100L)).thenReturn(Optional.of(original));
        CustomUserDetails newAuthorDetails = new CustomUserDetails(newAuthor);
        when(userRepository.findById(4L)).thenReturn(Optional.of(newAuthor));
        when(courseAccessService.hasAccess(original, newAuthorDetails)).thenReturn(true);
        when(courseRepository.save(any(Course.class))).thenAnswer(invocation -> {
            Course copy = invocation.getArgument(0);
            copy.setId(200L);
            return copy;
        });

        CourseResponse response = courseService.copyCourse(100L, newAuthorDetails);

        assertThat(response).isNotNull();
        assertThat(response.title()).isEqualTo("Original Course (Копия)");
        assertThat(response.status()).isEqualTo(CourseStatus.DRAFT);
        assertThat(response.authorId()).isEqualTo(4L);

        // Проверяем, что оригинал не был изменен
        assertThat(original.getStatus()).isEqualTo(CourseStatus.PUBLISHED);
        assertThat(original.getAuthor().getId()).isEqualTo(1L);
    }

    @Test
    void copyCourse_StudentIsForbidden() {
        assertThatThrownBy(() -> courseService.copyCourse(100L, studentDetails))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Только преподаватели");
        verify(courseRepository, never()).save(any());
    }

    @Test
    void copyCourse_CopiesLessonsBlocksTasksAndRemapsFiles() {
        Course original = Course.builder().id(100L).title("Курс").author(teacherUser).build();
        Lesson sourceLesson = Lesson.builder().id(10L).course(original).title("Урок")
                .orderIndex(1).isPublished(true).build();
        LessonBlock sourceBlock = LessonBlock.builder().id(20L).lesson(sourceLesson).blockType(BlockType.TEST)
                .orderIndex(1).content(Map.of("url", "/api/v1/files/30/download", "nested", List.of("x"))).build();
        Task sourceTask = Task.builder().lesson(sourceLesson).lessonBlock(sourceBlock)
                .taskType(TaskType.SHORT_TEXT).conditionText("Вопрос").correctAnswer("ответ").options(List.of()).build();
        when(courseRepository.findById(100L)).thenReturn(Optional.of(original));
        when(courseAccessService.hasAccess(original, teacherDetails)).thenReturn(true);
        when(userRepository.findById(1L)).thenReturn(Optional.of(teacherUser));
        when(courseRepository.save(any(Course.class))).thenAnswer(inv -> {
            Course copy = inv.getArgument(0); copy.setId(200L); return copy;
        });
        when(lessonRepository.findByCourseIdOrderByOrderIndexAsc(100L)).thenReturn(List.of(sourceLesson));
        when(lessonRepository.save(any(Lesson.class))).thenAnswer(inv -> inv.getArgument(0));
        when(lessonBlockRepository.findByLessonIdOrderByOrderIndexAsc(10L)).thenReturn(List.of(sourceBlock));
        when(lessonBlockRepository.save(any(LessonBlock.class))).thenAnswer(inv -> inv.getArgument(0));
        when(taskRepository.findByLessonBlockId(20L)).thenReturn(Optional.of(sourceTask));
        when(fileService.copyCourseFile(eq(30L), eq(original), any(Course.class), eq(teacherUser))).thenReturn(40L);

        courseService.copyCourse(100L, teacherDetails);

        var lessonCaptor = org.mockito.ArgumentCaptor.forClass(Lesson.class);
        var blockCaptor = org.mockito.ArgumentCaptor.forClass(LessonBlock.class);
        var taskCaptor = org.mockito.ArgumentCaptor.forClass(Task.class);
        verify(lessonRepository).save(lessonCaptor.capture());
        verify(lessonBlockRepository).save(blockCaptor.capture());
        verify(taskRepository).save(taskCaptor.capture());
        assertThat(lessonCaptor.getValue().getCourse().getId()).isEqualTo(200L);
        assertThat(blockCaptor.getValue().getLesson()).isSameAs(lessonCaptor.getValue());
        assertThat(blockCaptor.getValue().getContent()).containsEntry("url", "/api/v1/files/40/download");
        assertThat(blockCaptor.getValue().getContent()).isNotSameAs(sourceBlock.getContent());
        assertThat(taskCaptor.getValue().getLessonBlock()).isSameAs(blockCaptor.getValue());
        assertThat(taskCaptor.getValue().getCorrectAnswer()).isEqualTo("ответ");
    }
}
