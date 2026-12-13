package com.education.courses.controller;

import com.education.common.config.SecurityConfig;
import com.education.common.security.JwtAuthenticationFilter;
import com.education.common.security.JwtService;
import com.education.courses.entity.*;
import com.education.courses.repository.*;
import com.education.courses.service.*;
import com.education.tasks.controller.TaskController;
import com.education.tasks.practice.*;
import com.education.tasks.entity.Task;
import com.education.tasks.entity.TaskType;
import com.education.tasks.repository.*;
import com.education.tasks.service.TaskService;
import com.education.users.entity.*;
import com.education.users.controller.AuthController;
import com.education.users.service.UserService;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {LessonController.class, TaskController.class, PracticeController.class, AuthController.class},
        properties = "app.jwt.secret=test-key-for-the-lesson-editor-api-only")
@Import({PracticeChecks.class, PracticeService.class, SecurityConfig.class, JwtAuthenticationFilter.class, JwtService.class,
        TaskService.class, LessonBlockService.class, CourseAccessService.class, BlockContentValidator.class})
class LessonEditorApiTest {
    @Autowired MockMvc mvc;
    @MockitoBean PracticeRunner runner;
    @MockitoBean LessonService lessonService;
    @MockitoBean com.education.files.repository.StoredFileRepository files;
    @MockitoBean CourseRepository courses;
    @MockitoBean CourseEnrollmentRepository enrollments;
    @MockitoBean LessonRepository lessons;
    @MockitoBean LessonBlockRepository blocks;
    @MockitoBean TaskRepository tasks;
    @MockitoBean TaskAttemptRepository attempts;
    @MockitoBean UserRepository users;
    @Autowired JwtService jwtService;
    @MockitoBean UserDetailsService userDetailsService;
    @MockitoBean UserService userService;

    private Lesson lesson;
    private LessonBlock block;
    private Task task;

    @BeforeEach
    void setup() {
        Course course = Course.builder().id(10L).title("Курс").author(account(1L, Role.TEACHER))
                .visibility(CourseVisibility.PUBLIC).status(CourseStatus.PUBLISHED).build();
        lesson = Lesson.builder().id(100L).course(course).isPublished(true).build();
        block = LessonBlock.builder().id(200L).lesson(lesson).blockType(BlockType.TEST)
                .orderIndex(1).content(Map.of("question", "Язык JVM?")).build();
        task = Task.builder().id(300L).lesson(lesson).lessonBlock(block).taskType(TaskType.SINGLE_CHOICE_TEST)
                .conditionText("Язык JVM?").options(List.of("Java", "Python")).correctAnswer("Java").build();
        when(courses.findById(10L)).thenReturn(Optional.of(course));
        when(lessons.findById(100L)).thenReturn(Optional.of(lesson));
        when(blocks.findById(200L)).thenReturn(Optional.of(block));
        when(tasks.findByLessonBlockId(200L)).thenReturn(Optional.of(task));
        when(tasks.findForUpdateByLessonBlockId(200L)).thenReturn(Optional.of(task));
        when(tasks.findByLessonIdOrderByCreatedAtAsc(100L)).thenReturn(List.of(task));
        when(blocks.findByLessonIdOrderByOrderIndexAsc(100L)).thenReturn(List.of(block));
        when(tasks.save(any())).thenAnswer(call -> call.getArgument(0));
        when(blocks.save(any())).thenAnswer(call -> { LessonBlock saved = call.getArgument(0); saved.setId(201L); return saved; });
    }

    @Test
    void answerIsAvailableOnlyToCourseEditorsAndIsNotCached() throws Exception {
        for (var principal : List.of(principal(1L, Role.TEACHER), principal(4L, Role.ADMIN))) {
            mvc.perform(get("/api/v1/lessons/blocks/200/task-editor").with(user(principal)))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.correctAnswer").value("Java"));
        }
        for (var principal : List.of(principal(2L, Role.STUDENT), principal(3L, Role.TEACHER))) {
            mvc.perform(get("/api/v1/lessons/blocks/200/task-editor").with(user(principal)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.correctAnswer").doesNotExist());
        }
        mvc.perform(get("/api/v1/lessons/blocks/200/task-editor")).andExpect(status().isUnauthorized());
    }

    @Test
    void publicTaskResponseNeverContainsAnswer() throws Exception {
        mvc.perform(get("/api/v1/lessons/100/tasks").with(user(principal(2L, Role.STUDENT))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].correctAnswer").doesNotExist())
                .andExpect(jsonPath("$[0].options[0]").value("Java"));
    }

    @Test
    void createsBlockAndTaskInOneRequestWithoutEmbeddingAnswer() throws Exception {
        mvc.perform(post("/api/v1/lessons/100/blocks").with(user(principal(1L, Role.TEACHER)))
                        .contentType(MediaType.APPLICATION_JSON).content(payload("Java")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.question").value("Язык JVM?"))
                .andExpect(jsonPath("$.content.correctAnswer").doesNotExist());
        verify(tasks).save(argThat(saved -> saved.getLessonBlock().getId().equals(201L)
                && saved.getCorrectAnswer().equals("Java")));
    }

    @Test
    void invalidTaskDefinitionReturnsValidationError() throws Exception {
        mvc.perform(post("/api/v1/lessons/100/blocks").with(user(principal(1L, Role.TEACHER)))
                        .contentType(MediaType.APPLICATION_JSON).content(payload("")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors['task.definitionValid']").exists());
        verify(tasks, never()).save(any());
        verify(blocks, never()).save(any());
    }

    @Test
    void studentAndOtherTeacherCannotWriteBlocks() throws Exception {
        for (var principal : List.of(principal(2L, Role.STUDENT), principal(3L, Role.TEACHER))) {
            mvc.perform(post("/api/v1/lessons/100/blocks").with(user(principal))
                            .contentType(MediaType.APPLICATION_JSON).content(payload("Java")))
                    .andExpect(status().isForbidden());
        }
        verify(tasks, never()).save(any());
        verify(blocks, never()).save(any());
    }

    @Test
    void reorderingPreservesAnswerAndCanonicalQuestion() throws Exception {
        mvc.perform(put("/api/v1/lessons/blocks/200").with(user(principal(1L, Role.TEACHER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"blockType":"TEST","orderIndex":1,"content":{"question":"Подмена","correctAnswer":"утечка"}}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.question").value("Язык JVM?"))
                .andExpect(jsonPath("$.content.correctAnswer").doesNotExist());
        verify(tasks, never()).save(any());
    }

    @Test
    void attemptsPreventChangingOrDeletingTaskButAllowReordering() throws Exception {
        when(attempts.existsByTask_LessonBlock_Id(200L)).thenReturn(true);
        mvc.perform(put("/api/v1/lessons/blocks/200").with(user(principal(1L, Role.TEACHER)))
                        .contentType(MediaType.APPLICATION_JSON).content(payload("Python")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TASK_HAS_HISTORY"));
        mvc.perform(delete("/api/v1/lessons/blocks/200").with(user(principal(1L, Role.TEACHER))))
                .andExpect(status().isConflict());
        mvc.perform(put("/api/v1/lessons/blocks/200").with(user(principal(1L, Role.TEACHER)))
                        .contentType(MediaType.APPLICATION_JSON).content(payload("Java")))
                .andExpect(status().isOk());
    }

    @Test
    void archivedAndPrivateCourseTasksAreUnavailableToUninvitedStudents() throws Exception {
        lesson.getCourse().setStatus(CourseStatus.ARCHIVED);
        mvc.perform(get("/api/v1/lessons/100/tasks").with(user(principal(2L, Role.STUDENT))))
                .andExpect(status().isForbidden());
        lesson.getCourse().setStatus(CourseStatus.PUBLISHED);
        lesson.getCourse().setVisibility(CourseVisibility.PRIVATE);
        mvc.perform(get("/api/v1/lessons/100/tasks").with(user(principal(2L, Role.STUDENT))))
                .andExpect(status().isForbidden());
    }

    @Test
    void authorDemotedToStudentCannotUseEditor() throws Exception {
        mvc.perform(get("/api/v1/lessons/blocks/200/task-editor").with(user(principal(1L, Role.STUDENT))))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/lessons/100/blocks").with(user(principal(1L, Role.STUDENT)))
                        .contentType(MediaType.APPLICATION_JSON).content(payload("Java")))
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownBlockTypeReturnsBadRequest() throws Exception {
        mvc.perform(post("/api/v1/lessons/100/blocks").with(user(principal(1L, Role.TEACHER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"blockType\":\"UNSUPPORTED\",\"content\":{},\"orderIndex\":1}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void methodEditorValidatesTestCasesAndKeepsBlockPublic() throws Exception {
        String body = """
                {"blockType":"TEST","orderIndex":1,"content":{"hidden":"private"},
                 "task":{"taskType":"METHOD","conditionText":"Сумма",
                         "practice":{"language":"JAVA","starter":"solve","required":true,
                            "examples":[{"a":1,"b":2,"expected":3}],
                            "hidden":[{"a":-1,"b":2,"expected":1}]}}}
                """;
        var author = user(principal(1L, Role.TEACHER));
        mvc.perform(post("/api/v1/lessons/100/blocks").with(author)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.taskType").value("METHOD"))
                .andExpect(jsonPath("$.content.hidden").doesNotExist());
        mvc.perform(post("/api/v1/lessons/100/blocks").with(author)
                        .contentType(MediaType.APPLICATION_JSON).content(body.replace("-1", "1")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DUPLICATE_INPUT"));
        mvc.perform(post("/api/v1/lessons/100/blocks").with(author)
                        .contentType(MediaType.APPLICATION_JSON).content(body.replace("-1", "null")))
                .andExpect(status().isBadRequest());
    }

    private void methodTask() {
        task.setTaskType(TaskType.METHOD);
        task.setCorrectAnswer(null);
        task.setOptions(List.of());
        task.setPractice(new Practice(Practice.Language.JAVA, "static int solve(int a,int b){return 0;}",
                List.of(new Practice.Example(2, 3, 5)), List.of(new Practice.Example(45, 50, 95)), true));
        when(tasks.findById(300L)).thenReturn(Optional.of(task));
        when(tasks.findForUpdateById(300L)).thenReturn(Optional.of(task));
        when(users.findById(2L)).thenReturn(Optional.of(account(2L, Role.STUDENT)));
        when(users.findById(1L)).thenReturn(Optional.of(account(1L, Role.TEACHER)));
    }

    @Test
    void onlyEditorGetsHiddenTestsAndRegularAttemptCannotBypassCheck() throws Exception {
        methodTask();
        mvc.perform(get("/api/v1/lessons/100/tasks").with(user(principal(2L, Role.STUDENT))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].practice.examples[0].expected").value(5))
                .andExpect(jsonPath("$[0].practice.hidden").doesNotExist());
        mvc.perform(get("/api/v1/lessons/blocks/200/task-editor").with(user(principal(1L, Role.TEACHER))))
                .andExpect(jsonPath("$.practice.hidden[0].expected").value(95));
        mvc.perform(post("/api/v1/tasks/300/attempts").with(user(principal(2L, Role.STUDENT)))
                .contentType(MediaType.APPLICATION_JSON).content("{\"studentAnswer\":\"ACCEPTED\"}"))
                .andExpect(status().isBadRequest());
        verify(attempts, never()).save(any());
    }

    private org.springframework.test.web.servlet.ResultActions runSolution(CustomUserDetails actor, boolean full) throws Exception {
        var pending = mvc.perform(post("/api/v1/tasks/300/practice").with(user(actor))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"source\":\"sample\",\"full\":" + full + "}"))
                .andExpect(request().asyncStarted()).andReturn();
        return mvc.perform(asyncDispatch(pending));
    }

    @Test
    void bearerAuthenticationSurvivesAsyncPracticeResponse() throws Exception {
        methodTask();
        var student = principal(2L, Role.STUDENT);
        when(userDetailsService.loadUserByUsername(student.getEmail())).thenReturn(student);
        var jwt = jwtService.generateToken(student.getEmail(), student.getRole());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(2));
        when(runner.run(any(), anyString(), anyBoolean())).thenReturn(
                new PracticeRunner.Result("ACCEPTED", List.of(), false));
        var pending = mvc.perform(post("/api/v1/tasks/300/practice")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"sample\",\"full\":true}"))
                .andExpect(request().asyncStarted()).andReturn();
        mvc.perform(asyncDispatch(pending)).andExpect(status().isOk())
                .andExpect(jsonPath("$.submitted").value(true));
        verify(attempts).save(any());
        mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidBearerCannotStartPracticeOrLoadAccount() throws Exception {
        mvc.perform(post("/api/v1/tasks/300/practice").header("Authorization", "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"source\":\"sample\",\"full\":true}"))
                .andExpect(status().isUnauthorized()).andExpect(request().asyncNotStarted());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(runner, attempts);
    }

    @Test
    void trialUsesOnlyTheProvidedPairAndNeverCreatesAnAttempt() throws Exception {
        methodTask();
        when(runner.trial(Practice.Language.JAVA, "sample", -10, 0))
                .thenReturn(new PracticeRunner.Outcome("OK", 0, null, "hello"));
        for (var actor : List.of(principal(1L, Role.TEACHER), principal(2L, Role.STUDENT))) {
            var pending = mvc.perform(post("/api/v1/tasks/300/practice/run").with(user(actor))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"source\":\"sample\",\"a\":-10,\"b\":0}"))
                    .andExpect(request().asyncStarted()).andReturn();
            mvc.perform(asyncDispatch(pending)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.value").value(0)).andExpect(jsonPath("$.console").value("hello"))
                    .andExpect(jsonPath("$.expected").doesNotExist()).andExpect(jsonPath("$.hidden").doesNotExist());
        }
        verify(runner, times(2)).trial(Practice.Language.JAVA, "sample", -10, 0);
        verifyNoMoreInteractions(runner);
        verifyNoInteractions(attempts);
    }

    @Test
    void trialRequiresAccessAndValidInputs() throws Exception {
        methodTask();
        String path = "/api/v1/tasks/300/practice/run";
        var student = user(principal(2L, Role.STUDENT));
        mvc.perform(post(path)).andExpect(status().isUnauthorized());
        for (String invalid : List.of("{\"source\":\"a\",\"a\":0}", "{\"source\":\"  \",\"a\":1,\"b\":2}",
                "{\"source\":\"x\",\"a\":1.5,\"b\":2}", "{\"source\":\"x\",\"a\":1,\"b\":2147483648}")) {
            mvc.perform(post(path).with(student).contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }
        lesson.setIsPublished(false);
        var pending = mvc.perform(post(path).with(student).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"sample\",\"a\":2,\"b\":3}"))
                .andExpect(request().asyncStarted()).andReturn();
        mvc.perform(asyncDispatch(pending)).andExpect(status().isForbidden());
        verifyNoInteractions(runner, attempts);
    }

    @Test
    void onlyFullStudentChecksCreateAttempts() throws Exception {
        methodTask();
        when(runner.run(any(), anyString(), anyBoolean())).thenReturn(
                new PracticeRunner.Result("ACCEPTED", List.of(), false));
        runSolution(principal(2L, Role.STUDENT), false).andExpect(status().isOk()).andExpect(jsonPath("$.submitted").value(false));
        runSolution(principal(1L, Role.TEACHER), true).andExpect(status().isOk()).andExpect(jsonPath("$.submitted").value(false));
        verify(attempts, never()).save(any());
        runSolution(principal(2L, Role.STUDENT), true).andExpect(status().isOk()).andExpect(jsonPath("$.submitted").value(true));
        verify(attempts).save(argThat(a -> a.getUser().getId().equals(2L) && "sample".equals(a.getStudentAnswer())
                && a.getStatus() == com.education.tasks.entity.AttemptStatus.CORRECT));
    }

    @Test
    void failedOrStaleChecksNeverCountAsAttempts() throws Exception {
        methodTask();
        when(runner.run(any(), anyString(), anyBoolean())).thenThrow(
                new com.education.common.exception.BusinessException("RUNNER_UNAVAILABLE", "offline"))
                .thenAnswer(call -> {
                    task.setConditionText("Изменено");
                    return new PracticeRunner.Result("ACCEPTED", List.of(), false);
                });
        runSolution(principal(2L, Role.STUDENT), true).andExpect(status().isServiceUnavailable());
        runSolution(principal(2L, Role.STUDENT), true).andExpect(status().isConflict());
        verify(attempts, never()).save(any());
    }

    @Test
    void studentHistoryIsScopedAndDraftDoesNotReachRunner() throws Exception {
        methodTask();
        mvc.perform(get("/api/v1/tasks/300/practice/history").with(user(principal(2L, Role.STUDENT))))
                .andExpect(status().isOk());
        verify(attempts).findTop10ByTask_IdAndUser_IdOrderByIdDesc(300L, 2L);
        verify(attempts, never()).findTop30ByTask_IdOrderByIdDesc(any());
        lesson.setIsPublished(false);
        runSolution(principal(2L, Role.STUDENT), true).andExpect(status().isForbidden());
        verifyNoInteractions(runner);
    }

    private String payload(String answer) {
        return """
                {"blockType":"TEST","orderIndex":1,"content":{"correctAnswer":"must-not-be-stored"},
                 "task":{"taskType":"SINGLE_CHOICE_TEST","conditionText":"Язык JVM?",
                         "correctAnswer":"%s","options":["Java","Python"]}}
                """.formatted(answer);
    }

    private User account(Long id, Role role) {
        return User.builder().id(id).role(role).email("user" + id + "@test.example").password("encoded").build();
    }

    private CustomUserDetails principal(Long id, Role role) { return new CustomUserDetails(account(id, role)); }
}
