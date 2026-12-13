package com.education.courses.service;

import com.education.common.exception.BusinessException;
import com.education.courses.entity.BlockType;
import com.education.courses.entity.Course;
import com.education.courses.entity.CourseStatus;
import com.education.courses.entity.CourseVisibility;
import com.education.courses.entity.CourseInvitation;
import com.education.courses.entity.InvitationStatus;
import com.education.courses.entity.Lesson;
import com.education.courses.entity.LessonBlock;
import com.education.courses.repository.CourseRepository;
import com.education.courses.repository.CourseInvitationRepository;
import com.education.courses.repository.LessonBlockRepository;
import com.education.courses.repository.LessonRepository;
import com.education.progress.entity.LessonProgress;
import com.education.progress.repository.LessonProgressRepository;
import com.education.tasks.entity.Task;
import com.education.tasks.entity.TaskType;
import com.education.tasks.repository.TaskRepository;
import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;

import java.util.List;
import java.util.Map;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

@SpringBootTest(properties = "app.jwt.secret=integration-test-secret-that-is-long-enough-for-hs256")
@AutoConfigureMockMvc
@Transactional
class CourseFixesIntegrationTest {
    @Autowired
    private UserRepository users;
    @Autowired
    private CourseRepository courses;
    @Autowired
    private LessonRepository lessons;
    @Autowired
    private LessonBlockRepository blocks;
    @Autowired
    private TaskRepository tasks;
    @Autowired
    private LessonProgressRepository progress;
    @Autowired
    private CourseService courseService;
    @Autowired
    private InvitationService invitationService;
    @Autowired
    private CourseInvitationRepository invitations;
    @Autowired
    private LessonService lessonService;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private MockMvc mvc;

    @Test
    void copiesLessonsAndTasksIntoIndependentDraft() {
        User author = user("copy-author@example.com", Role.TEACHER);
        Course original = course(author, CourseVisibility.PUBLIC, CourseStatus.PUBLISHED);
        Lesson sourceLesson = lessons.save(Lesson.builder().course(original).title("Исходный урок")
                .orderIndex(1).isPublished(true).build());
        LessonBlock sourceBlock = blocks.save(LessonBlock.builder().lesson(sourceLesson).blockType(BlockType.TEST)
                .orderIndex(1).content(Map.of("question", "Вопрос")).build());
        tasks.save(Task.builder().lesson(sourceLesson).lessonBlock(sourceBlock).taskType(TaskType.SHORT_TEXT)
                .conditionText("Вопрос").correctAnswer("ответ").options(List.of()).build());
        entityManager.flush();

        Long copyId = courseService.copyCourse(original.getId(), new CustomUserDetails(author)).id();
        entityManager.flush();
        entityManager.clear();

        Course copy = courses.findById(copyId).orElseThrow();
        Lesson copiedLesson = lessons.findByCourseIdOrderByOrderIndexAsc(copyId).getFirst();
        LessonBlock copiedBlock = blocks.findByLessonIdOrderByOrderIndexAsc(copiedLesson.getId()).getFirst();
        Task copiedTask = tasks.findByLessonBlockId(copiedBlock.getId()).orElseThrow();
        assertThat(copy.getStatus()).isEqualTo(CourseStatus.DRAFT);
        assertThat(copiedLesson.getId()).isNotEqualTo(sourceLesson.getId());
        assertThat(copiedBlock.getId()).isNotEqualTo(sourceBlock.getId());
        assertThat(copiedTask.getCorrectAnswer()).isEqualTo("ответ");
        Lesson persistedOriginal = lessons.findById(sourceLesson.getId()).orElseThrow();
        persistedOriginal.setTitle("Изменённый исходник");
        entityManager.flush();
        entityManager.clear();
        assertThat(lessons.findById(copiedLesson.getId()).orElseThrow().getTitle()).isEqualTo("Исходный урок");
    }

    @Test
    void preventsDeletionOfLessonWithProgress() {
        User author = user("history-author@example.com", Role.TEACHER);
        User student = user("history-student@example.com", Role.STUDENT);
        Course course = course(author, CourseVisibility.PUBLIC, CourseStatus.PUBLISHED);
        Lesson lesson = lessons.save(Lesson.builder().course(course).title("Урок")
                .orderIndex(1).isPublished(true).build());
        progress.save(LessonProgress.builder().lesson(lesson).user(student).isCompleted(true).build());
        entityManager.flush();

        assertThatThrownBy(() -> lessonService.deleteLesson(lesson.getId(), new CustomUserDetails(author)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("историей обучения");
        assertThat(progress.existsByLessonId(lesson.getId())).isTrue();
    }

    @Test
    void expiredInvitationStatusIsPersistedAndCanBeReissued() {
        User author = user("invite-author@example.com", Role.TEACHER);
        User student = user("invite-student@example.com", Role.STUDENT);
        Course course = course(author, CourseVisibility.PRIVATE, CourseStatus.PUBLISHED);
        CourseInvitation invitation = invitations.save(CourseInvitation.builder().course(course).invitedBy(author)
                .email(student.getEmail()).token("expired-token-test").status(InvitationStatus.PENDING)
                .expiresAt(LocalDateTime.now().minusDays(1)).build());
        entityManager.flush();
        assertThatThrownBy(() -> invitationService.acceptInvitation("expired-token-test", new CustomUserDetails(student)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("истёк");
        entityManager.flush();
        entityManager.clear();
        assertThat(invitations.findById(invitation.getId()).orElseThrow().getStatus()).isEqualTo(InvitationStatus.EXPIRED);
        invitationService.createInvitation(course.getId(), new com.education.courses.dto.InvitationRequest(student.getEmail()),
                new CustomUserDetails(author));
        assertThat(invitations.findByCourseId(course.getId())).hasSize(2);
    }

    @Test
    void copiesLegacyTaskWithoutBlock() {
        User author = user("legacy-author@example.com", Role.TEACHER);
        Course original = course(author, CourseVisibility.PUBLIC, CourseStatus.PUBLISHED);
        Lesson source = lessons.save(Lesson.builder().course(original).title("Старый урок")
                .orderIndex(1).isPublished(true).build());
        entityManager.createNativeQuery("INSERT INTO tasks (lesson_id, task_type, condition_text, correct_answer, options) "
                        + "VALUES (:lessonId, 'SHORT_TEXT', 'Старый вопрос', 'ответ', CAST('[]' AS jsonb))")
                .setParameter("lessonId", source.getId()).executeUpdate();
        entityManager.clear();
        Long copyId = courseService.copyCourse(original.getId(), new CustomUserDetails(author)).id();
        Lesson copiedLesson = lessons.findByCourseIdOrderByOrderIndexAsc(copyId).getFirst();
        LessonBlock block = blocks.findByLessonIdOrderByOrderIndexAsc(copiedLesson.getId()).getFirst();
        assertThat(tasks.findByLessonBlockId(block.getId()).orElseThrow().getCorrectAnswer()).isEqualTo("ответ");
    }

    @Test
    void anonymousCanViewOnlyPublishedPublicCourse() throws Exception {
        User author = user("catalog-author@example.com", Role.TEACHER);
        Course published = course(author, CourseVisibility.PUBLIC, CourseStatus.PUBLISHED);
        Course privateCourse = course(author, CourseVisibility.PRIVATE, CourseStatus.PUBLISHED);
        Course draft = course(author, CourseVisibility.PUBLIC, CourseStatus.DRAFT);
        mvc.perform(get("/api/v1/courses/{id}", published.getId())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/courses/{id}", privateCourse.getId())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/courses/{id}", draft.getId())).andExpect(status().isForbidden());
    }

    @Test
    void invitationLinkIsPrivateAndEnrolsTheInvitedStudent() throws Exception {
        User author = user("link-author@example.com", Role.TEACHER);
        User student = user("link-student@example.com", Role.STUDENT);
        User other = user("link-other@example.com", Role.STUDENT);
        Course course = course(author, CourseVisibility.PRIVATE, CourseStatus.PUBLISHED);
        CustomUserDetails authorPrincipal = new CustomUserDetails(author);
        CustomUserDetails studentPrincipal = new CustomUserDetails(student);
        CustomUserDetails otherPrincipal = new CustomUserDetails(other);

        mvc.perform(post("/api/v1/courses/{id}/invitations", course.getId()).with(SecurityMockMvcRequestPostProcessors.user(authorPrincipal))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"link-student@example.com\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(header().string("Cache-Control", "no-store"));
        String invitationToken = invitations.findByCourseId(course.getId()).getFirst().getToken();
        mvc.perform(get("/api/v1/courses/{id}/invitations", course.getId()).with(SecurityMockMvcRequestPostProcessors.user(otherPrincipal)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/invitations/accept").with(SecurityMockMvcRequestPostProcessors.user(otherPrincipal))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + invitationToken + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/invitations/accept").with(SecurityMockMvcRequestPostProcessors.user(studentPrincipal))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + invitationToken + "\"}"))
                .andExpect(status().isOk());
        entityManager.flush();
        mvc.perform(get("/api/v1/courses/{id}", course.getId()).with(SecurityMockMvcRequestPostProcessors.user(studentPrincipal)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/courses/{id}/invitations", course.getId()).with(SecurityMockMvcRequestPostProcessors.user(authorPrincipal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].token").doesNotExist());
    }

    @Autowired private LessonBlockService blockService;
    @Autowired private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Test
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void failedTaskSaveRollsBackBlockAndItsReordering() {
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        String email = "atomic-" + java.util.UUID.randomUUID() + "@example.com";
        Long[] ids = tx.execute(status -> {
            User author = user(email, Role.TEACHER);
            Course course = course(author, CourseVisibility.PUBLIC, CourseStatus.DRAFT);
            Lesson lesson = lessons.save(Lesson.builder().course(course).title("Урок").orderIndex(1).build());
            blocks.save(LessonBlock.builder().lesson(lesson).blockType(BlockType.TEXT)
                    .orderIndex(1).content(Map.of("text", "Исходный блок")).build());
            return new Long[]{author.getId(), course.getId(), lesson.getId()};
        });
        try {
            var principal = new CustomUserDetails(users.findById(ids[0]).orElseThrow());
            var request = com.education.courses.dto.LessonBlockCreateRequest.builder()
                    .blockType(BlockType.TEST).content(Map.of()).orderIndex(1)
                    .task(new com.education.tasks.dto.TaskDefinitionRequest(TaskType.SINGLE_CHOICE_TEST,
                            "Вопрос", "Нет среди вариантов", List.of("Один", "Два"))).build();
            assertThatThrownBy(() -> blockService.addBlock(ids[2], request, principal))
                    .isInstanceOf(BusinessException.class);
            tx.executeWithoutResult(status -> {
                var savedBlocks = blocks.findByLessonIdOrderByOrderIndexAsc(ids[2]);
                assertThat(savedBlocks).hasSize(1);
                assertThat(savedBlocks.getFirst().getOrderIndex()).isEqualTo(1);
                assertThat(tasks.countByLessonId(ids[2])).isZero();
            });
        } finally {
            tx.executeWithoutResult(status -> { courses.deleteById(ids[1]); courses.flush(); users.deleteById(ids[0]); });
        }
    }

    @Test
    void lessonInsertionAndReorderingDoNotCollideWithUniqueOrder() {
        User author = user("lesson-reorder@example.com", Role.TEACHER);
        Course course = course(author, CourseVisibility.PUBLIC, CourseStatus.DRAFT);
        var principal = new CustomUserDetails(author);
        Long first = lessonService.createLesson(course.getId(), com.education.courses.dto.LessonCreateRequest.builder()
                .title("Первый").orderIndex(1).build(), principal).getId();
        Long second = lessonService.createLesson(course.getId(), com.education.courses.dto.LessonCreateRequest.builder()
                .title("Вставлен в начало").orderIndex(1).build(), principal).getId();
        lessonService.updateLesson(first, com.education.courses.dto.LessonUpdateRequest.builder()
                .title("Первый").orderIndex(1).build(), principal);
        entityManager.flush();
        entityManager.clear();
        assertThat(lessons.findByCourseIdOrderByOrderIndexAsc(course.getId()))
                .extracting(Lesson::getId).containsExactly(first, second);
        lessonService.deleteLesson(first, principal);
        entityManager.flush();
        entityManager.clear();
        assertThat(lessons.findByCourseIdOrderByOrderIndexAsc(course.getId()))
                .extracting(Lesson::getOrderIndex).containsExactly(1);
    }

    @Test
    void methodDefinitionSurvivesReloadAndIndependentCourseCopy() {
        var author = user("method-owner@example.com", Role.TEACHER);
        var original = course(author, CourseVisibility.PUBLIC, CourseStatus.DRAFT);
        var lesson = lessons.save(Lesson.builder().course(original).title("Сумма").orderIndex(1).build());
        var practice = new com.education.tasks.practice.Practice(
                com.education.tasks.practice.Practice.Language.JAVA, "static int solve(int a,int b){return 0;}",
                List.of(new com.education.tasks.practice.Practice.Example(1, 2, 3)),
                List.of(new com.education.tasks.practice.Practice.Example(2, 2, 4)), true);
        var principal = new CustomUserDetails(author);
        var response = blockService.addBlock(lesson.getId(), com.education.courses.dto.LessonBlockCreateRequest.builder()
                .orderIndex(1).content(Map.of()).blockType(BlockType.TEST)
                .task(new com.education.tasks.dto.TaskDefinitionRequest(TaskType.METHOD, "Сложите числа",
                        null, List.of(), practice)).build(), principal);
        entityManager.flush();
        entityManager.clear();
        assertThat(tasks.findByLessonBlockId(response.getId()).orElseThrow().getPractice()).isEqualTo(practice);
        assertThat(blocks.findById(response.getId()).orElseThrow().getContent()).doesNotContainKeys("hidden", "practice");
        var copyId = courseService.copyCourse(original.getId(), principal).id();
        entityManager.flush();
        entityManager.clear();
        Long copiedLesson = lessons.findByCourseIdOrderByOrderIndexAsc(copyId).getFirst().getId();
        var copy = tasks.findByLessonIdOrderByCreatedAtAsc(copiedLesson).getFirst();
        assertThat(copy.getPractice()).isEqualTo(practice);
        assertThat(copy.getCorrectAnswer()).isNull();
        assertThat(copy.getLessonBlock().getId()).isNotEqualTo(response.getId());
    }

    private User user(String email, Role role) {
        return users.save(User.builder().email(email).password("encoded").fullName("Тест").role(role).build());
    }

    private Course course(User author, CourseVisibility visibility, CourseStatus status) {
        return courses.save(Course.builder().title("Курс").author(author).visibility(visibility).status(status).build());
    }
}
