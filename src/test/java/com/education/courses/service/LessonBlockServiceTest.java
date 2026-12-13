package com.education.courses.service;

import com.education.courses.dto.LessonBlockCreateRequest;
import com.education.courses.dto.LessonBlockResponse;
import com.education.courses.dto.LessonBlockUpdateRequest;
import com.education.courses.entity.BlockType;
import com.education.courses.entity.Course;
import com.education.courses.entity.Lesson;
import com.education.courses.entity.LessonBlock;
import com.education.courses.repository.LessonBlockRepository;
import com.education.courses.repository.LessonRepository;
import com.education.tasks.repository.TaskRepository;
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

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("LessonBlockService Unit Tests")
class LessonBlockServiceTest {

    @Mock
    private LessonBlockRepository lessonBlockRepository;

    @Mock
    private LessonRepository lessonRepository;

    @Mock
    private TaskRepository taskRepository;
    @Mock private TaskAttemptRepository taskAttemptRepository;

    @Mock private com.education.tasks.service.TaskService taskService;
    @Mock private CourseAccessService courseAccessService;
    @Mock private BlockContentValidator contentValidator;

    @InjectMocks
    private LessonBlockService lessonBlockService;

    private Lesson lesson;
    private CustomUserDetails teacherDetails;

    @BeforeEach
    void setUp() {
        User teacher = User.builder()
                .id(1L)
                .email("teacher@test.com")
                .role(Role.TEACHER)
                .build();
        Course course = Course.builder()
                .id(10L)
                .author(teacher)
                .build();
        lesson = Lesson.builder()
                .id(100L)
                .course(course)
                .build();
        teacherDetails = new CustomUserDetails(teacher);
    }

    @Test
    @DisplayName("Добавление блока нормализует пропуски в порядке")
    void addBlock_NormalizesOrderAfterDeletion() {
        LessonBlock firstBlock = block(11L, 1);
        LessonBlock remainingBlock = block(12L, 3);
        LessonBlockCreateRequest request = LessonBlockCreateRequest.builder()
                .blockType(BlockType.TEXT)
                .content(Map.of("text", "Новый блок"))
                .orderIndex(4)
                .build();

        when(lessonRepository.findById(100L)).thenReturn(Optional.of(lesson));
        when(lessonBlockRepository.findByLessonIdOrderByOrderIndexAsc(100L))
                .thenReturn(List.of(firstBlock, remainingBlock));
        when(lessonBlockRepository.save(any(LessonBlock.class))).thenAnswer(invocation -> {
            LessonBlock block = invocation.getArgument(0);
            block.setId(13L);
            return block;
        });

        LessonBlockResponse response = lessonBlockService.addBlock(100L, request, teacherDetails);

        assertThat(response.getOrderIndex()).isEqualTo(3);
        assertThat(firstBlock.getOrderIndex()).isEqualTo(1);
        assertThat(remainingBlock.getOrderIndex()).isEqualTo(2);
        verify(lessonBlockRepository, times(3)).flush();
    }

    @Test
    @DisplayName("Перемещение блока меняет порядок одним запросом")
    void updateBlock_ReordersBlocksInOneTransaction() {
        LessonBlock firstBlock = block(11L, 1);
        firstBlock.setBlockType(BlockType.TEST);
        LessonBlock secondBlock = block(12L, 2);
        LessonBlockUpdateRequest request = LessonBlockUpdateRequest.builder()
                .blockType(BlockType.TEXT)
                .content(Map.of("text", "Первый блок"))
                .orderIndex(2)
                .build();

        when(lessonBlockRepository.findById(11L)).thenReturn(Optional.of(firstBlock));
        when(lessonBlockRepository.findByLessonIdOrderByOrderIndexAsc(100L))
                .thenReturn(List.of(firstBlock, secondBlock));

        LessonBlockResponse response = lessonBlockService.updateBlock(11L, request, teacherDetails);

        assertThat(response.getOrderIndex()).isEqualTo(2);
        assertThat(secondBlock.getOrderIndex()).isEqualTo(1);
        verify(taskRepository).deleteByLessonBlockId(11L);
        verify(lessonBlockRepository, times(3)).flush();
    }

    private LessonBlock block(Long id, int orderIndex) {
        return LessonBlock.builder()
                .id(id)
                .lesson(lesson)
                .blockType(BlockType.TEXT)
                .content(Map.of("text", "Блок " + id))
                .orderIndex(orderIndex)
                .build();
    }
}
