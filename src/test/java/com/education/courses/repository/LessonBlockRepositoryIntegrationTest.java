package com.education.courses.repository;

import com.education.courses.dto.LessonBlockUpdateRequest;
import com.education.courses.dto.LessonBlockResponse;
import com.education.courses.service.LessonBlockService;
import com.education.courses.entity.BlockType;
import com.education.courses.entity.Course;
import com.education.courses.entity.Lesson;
import com.education.courses.entity.LessonBlock;
import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.jwt.secret=integration-test-secret-that-is-long-enough-for-hs256")
@Transactional
@DisplayName("LessonBlockRepository Integration Tests")
class LessonBlockRepositoryIntegrationTest {

    @Autowired
    private LessonBlockRepository lessonBlockRepository;

    @Autowired
    private LessonRepository lessonRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private LessonBlockService lessonBlockService;

    @Test
    @DisplayName("Сохраняет тип блока и JSON-содержимое в PostgreSQL")
    void saveAndLoad_PersistsEnumAndJsonContent() {
        User teacher = userRepository.save(User.builder()
                .email("block-test@example.com")
                .password("encoded-password")
                .fullName("Block Test Teacher")
                .role(Role.TEACHER)
                .build());
        Course course = courseRepository.save(Course.builder()
                .title("Block Test Course")
                .author(teacher)
                .build());
        Lesson lesson = lessonRepository.save(Lesson.builder()
                .course(course)
                .title("Block Test Lesson")
                .orderIndex(1)
                .build());

        LessonBlock savedBlock = lessonBlockRepository.saveAndFlush(LessonBlock.builder()
                .lesson(lesson)
                .blockType(BlockType.TEXT)
                .content(Map.of("text", "Проверка JSON"))
                .orderIndex(1)
                .build());

        entityManager.clear();

        LessonBlock loadedBlock = lessonBlockRepository.findById(savedBlock.getId()).orElseThrow();

        assertThat(loadedBlock.getBlockType()).isEqualTo(BlockType.TEXT);
        assertThat(loadedBlock.getContent()).containsEntry("text", "Проверка JSON");
    }

    @Test
    @DisplayName("Переставляет блоки без конфликта уникального порядка")
    void updateBlock_ReordersExistingBlocksWithoutUniqueConstraintViolation() {
        User teacher = userRepository.save(User.builder()
                .email("block-order-test@example.com")
                .password("encoded-password")
                .fullName("Block Order Test Teacher")
                .role(Role.TEACHER)
                .build());
        Course course = courseRepository.save(Course.builder()
                .title("Block Order Test Course")
                .author(teacher)
                .build());
        Lesson lesson = lessonRepository.save(Lesson.builder()
                .course(course)
                .title("Block Order Test Lesson")
                .orderIndex(1)
                .build());
        LessonBlock firstBlock = lessonBlockRepository.saveAndFlush(LessonBlock.builder()
                .lesson(lesson)
                .blockType(BlockType.TEXT)
                .content(Map.of("text", "Первый"))
                .orderIndex(1)
                .build());
        lessonBlockRepository.saveAndFlush(LessonBlock.builder()
                .lesson(lesson)
                .blockType(BlockType.TEXT)
                .content(Map.of("text", "Второй"))
                .orderIndex(2)
                .build());

        LessonBlockResponse response = lessonBlockService.updateBlock(
                firstBlock.getId(),
                LessonBlockUpdateRequest.builder()
                        .blockType(BlockType.TEXT)
                        .content(Map.of("text", "Первый"))
                        .orderIndex(2)
                        .build(),
                new CustomUserDetails(teacher)
        );
        entityManager.flush();
        entityManager.clear();

        assertThat(response.getOrderIndex()).isEqualTo(2);
        assertThat(lessonBlockRepository.findByLessonIdOrderByOrderIndexAsc(lesson.getId()))
                .extracting(LessonBlock::getOrderIndex)
                .containsExactly(1, 2);
    }
}
